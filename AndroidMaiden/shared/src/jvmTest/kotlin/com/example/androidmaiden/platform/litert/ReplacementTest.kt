package com.example.androidmaiden.platform.litert

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.models.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.*
import java.net.*
import java.security.*
import kotlin.io.path.*
import kotlin.test.*

/** Exercises activation against real staging, isolated settings and fake native handles. */
class ReplacementTest {
    /** Simulates restart, failed probes and a successful selective migration. */
    @Test
    fun confirmationSurvivesRestartAndRollsBackEmptyOutput() = runBlocking {
        val dir = createTempDirectory().toFile().canonicalFile
        val records = mutableMapOf<String, ModelRecord>()
        val dao = object : ModelDao {
            /** Restores the journal. */
            override suspend fun records() = records.values.toList()
            /** Saves the latest transfer state. */
            override suspend fun save(record: ModelRecord) { records[record.id] = record }
        }
        val vault = object : ModelVault {
            /** Uses only public fixture data. */
            override fun read(): String? = null
            /** Requires no credentials. */
            override fun save(value: String?) = Unit
        }
        val revision = "b".repeat(40)
        val data = "LITERTLM-new".encodeToByteArray()
        val name = "test.litertlm"
        val job = ModelManifest("org/model", revision, name, listOf(Artifact(name,
            "https://huggingface.co/org/model/resolve/$revision/$name", data.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(data).toHexString())))
        val storage = ModelStorage(dir.resolve("models"), vault, { DeviceFit(2L shl 30, 4L shl 30, true, "Online") }) { _, _, _ ->
            object : HttpURLConnection(URI.create("https://example.org").toURL()) {
                override fun connect() = Unit
                override fun disconnect() = Unit
                override fun usingProxy() = false
                override fun getResponseCode() = 200
                override fun getInputStream() = data.inputStream()
            }
        }
        val gallery = dir.resolve("gallery").apply { mkdirs() }
        val original = gallery.resolve(name).apply { writeText("LITERTLM-old") }
        try {
            repeat(3) { stage ->
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    val prefs = PreferenceDataStoreFactory.create(scope = scope) { dir.resolve("app.preferences_pb") }
                    val repo = DesktopLocalModelRepository(DesktopModelScanner(gallery.toPath()), SettingsRepository(prefs))
                    val old = repo.discoverLocalModels().first { it.path == original.path }
                    val library = ModelLibrary(scope, dao, storage, prefs, repo) {}
                    if (stage == 0) {
                        prefs.edit {
                            it[ModelBindings.fast] = old.id
                            it[stringPreferencesKey("tier.mode")] = "Fast"
                        }
                        library.change(job, Transfer.Queued, replace = old.id).join()
                        library.drain()
                    }
                    val staged = withTimeout(5000) { library.jobs.first { it.isNotEmpty() }.single() }
                    if (stage == 2) {
                        assertEquals(Transfer.Ready, staged.phase)
                        assertEquals(storage.installedPath(staged), repo.activeModel.first()?.path)
                        assertEquals(old.id, prefs.data.first()[ModelBindings.fast])
                        assertEquals("Fast", prefs.data.first()[stringPreferencesKey("tier.mode")])
                        val roles = withTimeout(5000) {
                            library.rollbackRoles.first { !it[staged.id].isNullOrEmpty() }.getValue(staged.id)
                        }
                        assertEquals(setOf(ModelBindings.selected.name), roles)
                        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }) {
                            DesktopInferenceEngineTest.FakeRuntime(chunks = { emit("OK") })
                        }
                        try {
                            library.rollback(staged, roles, engine).join()
                            assertEquals(AtomicSwapState.RolledBack, library.swaps.value[staged.id]?.phase)
                            assertEquals(staged.installedAt, prefs.data.first()[ModelBindings.selected])
                            library.trust(checkNotNull(library.review.value))
                            withTimeout(5000) { library.catalog.first { !it.busy } }
                            library.rollback(staged, roles, engine).join()
                            assertEquals(AtomicSwapState.Restored, library.swaps.value[staged.id]?.phase)
                            assertEquals(old.id, repo.activeModel.first()?.id)
                            assertEquals(old.id, prefs.data.first()[ModelBindings.fast])
                        } finally { engine.shutdown() }
                        val installed = File(checkNotNull(staged.installedAt))
                        assertContentEquals(data, installed.readBytes())
                        suspend fun recheck(): ModelIntegrity {
                            library.change(library.jobs.value.single(), Transfer.Queued, verify = true).join()
                            library.drain()
                            return library.jobs.value.single().integrity
                        }
                        library.change(staged, Transfer.Queued, verify = true).join()
                        library.change(library.jobs.value.single(), Transfer.Cancelled).join()
                        assertEquals(ModelIntegrity.Interrupted, library.jobs.value.single().integrity)
                        assertContentEquals(data, installed.readBytes())
                        val backup = dir.resolve("offline")
                        assertTrue(installed.renameTo(backup))
                        assertEquals(ModelIntegrity.Unavailable, recheck())
                        installed.writeText("LITERTLM-bad")
                        assertEquals(ModelIntegrity.Corrupted, recheck())
                        installed.writeBytes(backup.readBytes())
                        assertEquals(ModelIntegrity.Verified, recheck())
                        library.change(staged, Transfer.Queued, reset = true).join()
                        library.drain()
                        val repair = library.jobs.value.single { it.phase == Transfer.StagedReady }
                        assertEquals(installed.path, repair.replaces)
                        assertNotEquals(installed.path, repair.installedAt)
                        library.reject(repair).join()
                        assertContentEquals(data, installed.readBytes())
                        assertEquals("LITERTLM-old", original.readText())
                        return@repeat
                    }
                    assertEquals(Transfer.StagedReady, staged.phase)
                    assertEquals(listOf(old), repo.availableModels.first())
                    if (stage == 0) return@repeat
                    var output = " "
                    val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }) {
                        DesktopInferenceEngineTest.FakeRuntime(chunks = { emit(output) })
                    }
                    engine.initialize(old).getOrThrow()
                    val move = SwitchChoice(true, false, false)
                    library.confirm(staged, move, engine, false).join()
                    assertEquals(AtomicSwapState.RolledBack, library.swaps.value[job.id]?.phase)
                    assertEquals(old.id, engine.status.value.modelId)
                    assertEquals(old.id, repo.activeModel.first()?.id)
                    output = "OK"
                    library.confirm(staged, move, engine, false).join()
                    assertEquals(AtomicSwapState.Active, library.swaps.value[job.id]?.phase)
                    assertEquals("LITERTLM-old", original.readText())
                    engine.shutdown()
                } finally { scope.coroutineContext.job.cancelAndJoin() }
            }
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun rollbackRequiresCurrentAssignmentsAndPreservesLaterChoices() {
        val job = ModelManifest("org/model", "a".repeat(40), "file.litertlm", emptyList(),
            installedAt = "new", replaces = "old")
        val bindings = mutablePreferencesOf(ModelBindings.selected to "old", ModelBindings.fast to "old")
        ModelBindings.commit(bindings, job, "new", "old", SwitchChoice(true, true, false))
        bindings[ModelBindings.fast] = "other"
        assertFails {
            ModelBindings.rollback(bindings, job, "old", setOf(ModelBindings.selected.name, ModelBindings.fast.name))
        }
        assertEquals("new", bindings[ModelBindings.selected])
        ModelBindings.rollback(bindings, job, "old", setOf(ModelBindings.selected.name))
        assertEquals("other", bindings[ModelBindings.fast])
        assertEquals("old", bindings[ModelBindings.selected])
        assertNull(bindings[ModelBindings.moved(job.id)])
    }

    /** An active stream owns the engine until its conversation closes. */
    @Test
    fun waitsForStreamBeforeTrial() = runBlocking {
        val file = createTempFile()
        val old = LocalAiModel("old", "Old", file.toString())
        val fresh = old.copy(id = "new")
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) }) { cfg ->
            DesktopInferenceEngineTest.FakeRuntime(chunks = {
                if (cfg.model == old) {
                    started.complete(Unit)
                    resume.await()
                }
                emit("OK")
            }, onTurnClose = { events += cfg.model.id })
        }
        try {
            val stream = launch { engine.generateResponseStream(old, "hello", emptyList()).collect() }
            withTimeout(3000) { started.await() }
            val switch = launch(start = CoroutineStart.UNDISPATCHED) {
                engine.replace(old, fresh, { events += "validate" }, { events += "commit" })
            }
            assertTrue(events.isEmpty())
            resume.complete(Unit)
            joinAll(stream, switch)
            assertEquals(listOf("old", "validate", "new", "commit"), events)
        } finally {
            resume.complete(Unit)
            engine.shutdown()
            file.deleteIfExists()
        }
        Unit
    }

    /** Runs the exact native validation path without editing registrations or the Gallery source. */
    @Test
    fun installedCandidateTrial() = runBlocking {
        val path = System.getenv("ANDROIDMAIDEN_TRIAL_MODEL") ?: return@runBlocking
        val file = DesktopModelScanner().parseModelFromUri(path).getOrThrow()
        val cache = createTempDirectory("trial-cache").toFile()
        val engine = DesktopInferenceEngine(profileFor = { LocalRequestProfile(LocalModelProfile(LocalBackend.CPU)) },
            openRuntime = LiteRtRuntimeFactory(cache)::open)
        try {
            var committed = false
            engine.replace(file, file, {}, { committed = true })
            assertTrue(committed)
            assertEquals(file.id, engine.status.value.modelId)
            println("Native candidate passed the isolated response test")
        } finally {
            engine.shutdown()
            cache.deleteRecursively()
        }
        Unit
    }

    /** Checks metadata reuse, manual refresh, root isolation and revision-only changes. */
    @Test
    fun versionCacheAndRoots() = runBlocking {
        val root = createTempDirectory().toFile().canonicalFile
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("prefs.preferences_pb") }
            val job = ModelManifest("org/model", "a".repeat(40), "one.litertlm", listOf(Artifact(
                "one.litertlm", "https://huggingface.co/org/model/resolve/" + "a".repeat(40) + "/one.litertlm",
                16, "b".repeat(64))))
            val vault = object : ModelVault {
                override fun read(): String? = null
                override fun save(value: String?) = Unit
            }
            var checks = 0
            val disk = ModelStorage(root, vault, { DeviceFit(9L shl 30, 8L shl 30, true, "Online") })
            val files = object : ModelFiles by disk {
                override suspend fun inspect(repo: String): List<ModelManifest> {
                    checks++
                    return listOf(job)
                }
            }
            val versions = ModelVersions(prefs, files, scope)
            versions.link("gallery", job)
            versions.refresh(emptyList(), false)
            ModelVersions(prefs, files, scope).refresh(emptyList(), false)
            assertEquals(1, checks)
            versions.refresh(emptyList(), true)
            assertEquals(2, checks)
            assertFalse(job.copy(revision = "c".repeat(40)).differsFrom(job))
            val latest = job.copy(revision = "c".repeat(40), files = listOf(job.files.single().copy(sha256 = "d".repeat(64))))
            val damaged = job.copy(phase = Transfer.Ready, corrupt = true)
            assertEquals(ModelIntegrity.Corrupted, damaged.integrity)
            assertEquals(ReleaseState.UpdateAvailable, releaseState(damaged, job.modelId, latest, null))
            assertEquals(ReleaseState.NeedsFingerprint, releaseState(null, job.modelId, latest, null))
            assertEquals(ReleaseState.SourceDiffers, releaseState(null, job.modelId, latest, job.hash))
            val sourceDigest = withTimeout(5000) { versions.sourceDigests.first { "gallery" in it } }["gallery"]
            assertEquals(ReleaseState.UpdateAvailable, releaseState(null, job.modelId, latest, job.hash, sourceDigest))
            assertEquals(ReleaseState.SourceDiffers, releaseState(null, job.modelId, latest, "e".repeat(64), sourceDigest))
            assertEquals(ModelIntegrity.Unverified, job.copy(phase = Transfer.Ready).integrity)
            assertEquals(ModelIntegrity.Interrupted, job.copy(phase = Transfer.Paused).integrity)
            val first = root.resolve("first").apply { mkdirs() }
            val second = root.resolve("second").apply { mkdirs() }
            versions.choose(first.path)
            val installed = job.copy(rootId = versions.destination())
            versions.choose(second.path)
            assertNotEquals(files.installedPath(installed), files.installedPath(job.copy(rootId = versions.destination())))
            assertTrue(files.installedPath(installed)!!.startsWith(first.path))
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
    }
}
