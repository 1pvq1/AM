package com.example.androidmaiden.platform.litert

import androidx.datastore.preferences.core.*
import com.example.androidmaiden.data.local.*
import com.example.androidmaiden.data.repository.*
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.domain.service.LlmTurnRequest
import com.example.androidmaiden.domain.model.*
import java.io.*
import java.net.*
import java.security.*
import kotlin.io.path.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*

/** Exercises HTTP and storage policies without network access or model downloads. */
class ModelStorageTest {
    private val revision = "a".repeat(40)
    private val bytes = "LITERTLM-example".encodeToByteArray()
    private val fit = DeviceFit(4L shl 30, 8L shl 30, true, "Unmetered")
    private val vault = object : ModelVault {
        override fun read(): String? = null
        override fun save(value: String?) = Unit
    }

    /** Creates a pinned manifest with independent expected hashes. */
    private fun entry(name: String, content: ByteArray = bytes) = Artifact(name,
        "https://huggingface.co/example/model/resolve/$revision/$name", content.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(content).toHexString())

    private val bundle = ModelManifest("example/model", revision, "test.litertlm", listOf(entry("test.litertlm")))

    @Test
    fun choosingAndroidDestinationScansTheGrantAndPreservesItAcrossRestart() = runBlocking {
        val root = createTempDirectory().toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
            val tree = "content://provider/tree/models"
            val scans = mutableListOf<String>()
            var revoked = false
            val scanner = object : com.example.androidmaiden.domain.service.ModelScanner by DesktopModelScanner(root.toPath()) {
                override suspend fun scanFolderTree(treeUriString: String): List<LocalAiModel> {
                    if (revoked) throw SecurityException()
                    scans += treeUriString
                    return listOf(LocalAiModel("item", "Model", "$tree/document/item"))
                }
            }
            val repository = DesktopLocalModelRepository(scanner, SettingsRepository(prefs))
            val dao = object : ModelDao {
                override suspend fun records() = emptyList<ModelRecord>()
                override suspend fun save(record: ModelRecord) = error("Unexpected download")
            }
            val storage = object : ModelFiles by ModelStorage(root, vault, { fit }) {
                override fun resolveRoot(value: String) = root.path
            }
            val library = ModelLibrary(scope, dao, storage, prefs, repository)
            repeat(2) {
                library.chooseRoot(tree)
                withTimeout(5000) { library.catalog.first { !it.busy } }
                assertEquals(root.path, library.versions.destination())
                assertEquals("item", repository.availableModels.first().single().id)
            }
            assertEquals(listOf(tree, tree), scans)
            val restarted = DesktopLocalModelRepository(scanner, SettingsRepository(prefs))
            assertEquals("item", restarted.discoverLocalModels().single().id)
            revoked = true
            restarted.discoverLocalModels()
            assertContains(assertNotNull(restarted.discoveryIssue.first()), "Choose the folder again")
            revoked = false
            assertEquals("item", restarted.discoverLocalModels().single().id)
            assertNull(restarted.discoveryIssue.first())
            prefs.edit { it.remove(ModelBindings.downloadTree); it[ModelBindings.destination] = tree }
            assertEquals(setOf(tree), restarted.grantedFolderUris.first())
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
        Unit
    }

    @Test
    fun unregisteredDownloadRequiresConsentAndFingerprintWithoutChangingSelection() = runBlocking {
        val root = createTempDirectory().toFile().canonicalFile
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
            val source = "content://provider/tree/models/document/gemma"
            val original = root.resolve("original.litertlm").apply { writeBytes(bytes) }
            val copy = root.resolve("files/imports/" + ModelFolder.hash(source) + "/digest/gemma.litertlm")
            val desktop = DesktopModelScanner(root.resolve("empty").toPath())
            val scanner = object : com.example.androidmaiden.domain.service.ModelScanner by desktop {
                override suspend fun scanFolderTree(treeUriString: String) =
                    listOf(LocalAiModel("item", "Gemma", source))

                override suspend fun parseModelFromUri(uriString: String, sourceTag: String): Result<LocalAiModel> {
                    if (uriString != source) return desktop.parseModelFromUri(uriString, sourceTag)
                    copy.parentFile.mkdirs()
                    original.copyTo(copy)
                    return desktop.parseModelFromUri(copy.path, sourceTag)
                }
            }
            val repository = DesktopLocalModelRepository(scanner, SettingsRepository(prefs))
            val dao = object : ModelDao {
                override suspend fun records() = emptyList<ModelRecord>()
                override suspend fun save(record: ModelRecord) = error("Imports cannot become managed downloads")
            }
            val storage = object : ModelFiles by ModelStorage(root.resolve("managed"), vault, { fit }) {
                override fun source(value: String) = ImportSource(value, original.length(), true)
            }
            val library = ModelLibrary(scope, dao, storage, prefs, repository)
            val active = repository.registerModelUri(original.path).getOrThrow()
            repository.addGrantedFolderUri("content://provider/tree/models")
            suspend fun awaitIdle() {
                withTimeout(5000) { library.catalog.first { !it.busy } }
            }
            library.importSource(source)
            awaitIdle()
            assertTrue(assertNotNull(library.importPrompt.value).needsCopy)
            library.allowImport(false)
            assertFalse(copy.exists())
            library.importSource(source)
            awaitIdle()
            library.allowImport(true)
            awaitIdle()
            val review = assertNotNull(library.review.value)
            assertEquals(copy.path, review.model.path)
            assertEquals(ModelIntegrity.AwaitingTrust, library.integrity.value[review.model.id])
            assertEquals(active.id, repository.activeModel.first()?.id)
            assertEquals(2, repository.availableModels.first().size)
            library.trust(review)
            awaitIdle()
            library.authorize(review.model)
            assertContentEquals(bytes, original.readBytes())
            assertEquals(ModelIntegrity.Verified, library.integrity.value[review.model.id])
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
        Unit
    }

    @Test
    fun missingRegistrationIsRestoredOnlyAfterCheckingEveryArtifact() = runBlocking {
        val root = createTempDirectory().toFile().canonicalFile
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
            val download = root.resolve("downloads").apply { mkdirs() }
            val files = object : ModelFiles by ModelStorage(root.resolve("internal"), vault, { fit }) {
                override val sharedStorage = true
                override fun resolveRoot(value: String) = download.path
            }
            val repository = DesktopLocalModelRepository(DesktopModelScanner(root.resolve("empty").toPath()), SettingsRepository(prefs))
            val job = bundle.copy(phase = Transfer.Ready, rootId = download.path, files = bundle.files + entry("config.json"))
            val target = File(checkNotNull(files.installedPath(job)))
            target.parentFile.mkdirs()
            target.writeBytes(bytes)
            val dao = object : ModelDao {
                override suspend fun records() = listOf(ModelRecord(job.id, Json.encodeToString(job)))
                override suspend fun save(record: ModelRecord) = Unit
            }
            val library = ModelLibrary(scope, dao, files, prefs, repository) {}
            library.chooseRoot("content://provider/tree/models")
            withTimeout(5000) { library.catalog.first { !it.busy } }
            library.drain()
            assertTrue(prefs.data.first()[ModelBindings.paths].isNullOrEmpty())
            assertEquals(ModelIntegrity.Unavailable, library.jobs.value.single().integrity)
            target.resolveSibling("config.json").writeBytes(bytes)
            library.change(library.jobs.value.single(), Transfer.Queued, verify = true).join()
            library.drain()
            assertEquals(setOf(target.path), prefs.data.first()[ModelBindings.paths])
            assertEquals(ModelIntegrity.Verified, library.jobs.value.single().integrity)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
        Unit
    }

    /** Metadata may include several variants and unverified files that must never be queued. */
    @Test
    fun catalogPinsTheRevisionAndRejectsMissingHashes() {
        val repo = Catalog().repos.first()
        val metadata = Json.parseToJsonElement("""
            {"sha":"$revision","siblings":[
                {"rfilename":"test model.litertlm","lfs":{"size":16,"sha256":"${"b".repeat(64)}"}},
                {"rfilename":"config.json","lfs":{"size":8,"sha256":"${"c".repeat(64)}"}},
                {"rfilename":"missing.litertlm","size":12},
                {"rfilename":"test-web.litertlm","lfs":{"size":16,"sha256":"${"d".repeat(64)}"}},
                {"rfilename":"../bad.litertlm","lfs":{"size":16,"sha256":"${"e".repeat(64)}"}}
            ]}
        """).jsonObject
        val hub = HubClient(vault)
        val pinned = hub.parse(repo, metadata).single()
        assertEquals(2, pinned.files.size)
        val nested = hub.parse(repo, Json.parseToJsonElement(metadata.toString().replace("test model", "sub dir/test model")).jsonObject).single()
        assertEquals("https://huggingface.co/$repo/blob/$revision/sub%20dir/test%20model.litertlm", nested.filePage())
        val duplicate = metadata.toString().replace("test-web.litertlm", "sub/test model.litertlm")
        assertEquals(2, hub.parse(repo, Json.parseToJsonElement(duplicate).jsonObject).distinctBy { it.id }.size)
        assertTrue(pinned.files.first().url.endsWith("/$revision/test%20model.litertlm"))
        assertTrue("audio" in pinned.capabilities.inputs.orEmpty())
        assertNull(hub.parse("other/repository", metadata).single().capabilities.inputs)
    }

    @Test
    fun curatedSourcesLoadOnlyOnRequestAndRetryIndependently() = runBlocking {
        val root = createTempDirectory().toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
            val repository = DesktopLocalModelRepository(DesktopModelScanner(root.toPath()), SettingsRepository(prefs))
            val dao = object : ModelDao {
                override suspend fun records() = emptyList<ModelRecord>()
                override suspend fun save(record: ModelRecord) = error("Unexpected transfer")
            }
            val calls = java.util.concurrent.ConcurrentLinkedQueue<String>()
            val repos = Catalog().repos
            val storage = object : ModelFiles by ModelStorage(root, vault, { fit }) {
                override suspend fun inspect(repo: String): List<ModelManifest> {
                    calls.add(repo)
                    if (repo == repos.last() && calls.count { it == repo } == 1) throw CatalogException(SourceIssue.Access)
                    return listOf(bundle.copy(repo = repo))
                }
            }
            val library = ModelLibrary(scope, dao, storage, prefs, repository)
            library.refreshFit().join()
            assertTrue(calls.isEmpty())
            library.search("")
            val partial = withTimeout(5000) { library.catalog.first { !it.busy && it.issues.isNotEmpty() } }
            assertEquals(repos.first(), partial.bundles.single().repo)
            assertEquals(SourceIssue.Access, partial.issues[repos.last()])
            library.inspect(repos.last())
            val complete = withTimeout(5000) { library.catalog.first { !it.busy && it.bundles.size == 2 } }
            assertTrue(complete.issues.isEmpty())
            assertEquals(1, calls.count { it == repos.first() })
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
    }

    @Test
    fun pauseResumeAndCancelUseTheLastCheckpoint() = runBlocking {
        val root = createTempDirectory().toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("queue.preferences_pb") }
            val repository = DesktopLocalModelRepository(DesktopModelScanner(root.toPath()), SettingsRepository(prefs))
            val dao = object : ModelDao {
                override suspend fun records() = emptyList<ModelRecord>()
                override suspend fun save(record: ModelRecord) = Unit
            }
            var discarded = false
            val storage = object : ModelFiles by ModelStorage(root, vault, { fit }) {
                override suspend fun install(job: ModelManifest, checkpoint: suspend (ModelManifest) -> Unit): String {
                    checkpoint(job.copy(phase = Transfer.Downloading,
                        files = job.files.map { it.copy(bytes = it.bytes + 1) }))
                    awaitCancellation()
                }

                override fun discard(job: ModelManifest) { discarded = true }
            }
            val library = ModelLibrary(scope, dao, storage, prefs, repository) {}
            withTimeout(5000) {
                for (step in 1L..2L) {
                    library.change(bundle, Transfer.Queued).join()
                    val drain = scope.launch { library.drain() }
                    val active = library.jobs.first { it.single().phase == Transfer.Downloading }.single()
                    assertEquals(step, active.received)
                    val next = if (step == 1L) Transfer.Paused else Transfer.Cancelled
                    library.change(active, next).join()
                    drain.join()
                    assertEquals(next, library.jobs.value.single().phase)
                    assertEquals(step == 2L, discarded)
                }
                assertEquals(0L, library.jobs.value.single().received)
            }
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            root.deleteRecursively()
        }
    }

    /** Simulates an immutable range server or a changed validator. */
    private fun response(code: Int, payload: ByteArray, tag: String = "v1", range: String? = null) =
        object : HttpURLConnection(URL("https://example.org")) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = code
            override fun getInputStream() = payload.inputStream()
            override fun getHeaderField(name: String) = if (name == "ETag") tag else range
        }

    /** Verifies Range, ignored Range, 416 and invalid Content-Range recovery. */
    @Test
    fun resumesOnlyMatchingRanges() = runBlocking {
        for (mode in listOf("resume", "ignored", "stale", "invalid", "416")) {
            val root = createTempDirectory().toFile()
            try {
                val offsets = mutableListOf<Long>()
                val storage = ModelStorage(root, vault, { fit }) { _, offset, _ ->
                    offsets.add(offset)
                    when {
                        offsets.size == 1 -> response(200, bytes.take(8).toByteArray())
                        offset == 0L || mode == "ignored" -> response(200, bytes)
                        mode == "416" -> response(416, byteArrayOf())
                        else -> response(206, bytes.drop(8).toByteArray(), if (mode == "stale") "v2" else "v1",
                            if (mode == "invalid") "bytes 7-15/16" else "bytes 8-15/16")
                    }
                }
                var current = bundle
                assertFailsWith<IllegalStateException> { storage.install(bundle) { current = it } }
                assertTrue(root.walk().none { it.extension == "litertlm" })
                val path = storage.install(current) { current = it }
                assertContentEquals(bytes, File(path).readBytes())
                assertEquals(if (mode in listOf("ignored", "resume")) listOf(0L, 8L) else listOf(0L, 8L, 0L), offsets)
                assertFails { storage.fingerprint(path, listOf(current)) }
                assertNull(storage.fingerprint(path, listOf(current.copy(phase = Transfer.Ready))))
            } finally {
                root.deleteRecursively()
            }
        }
    }

    /** A corrupt sidecar prevents even the valid entry point from being published. */
    @Test
    fun atomicBundleAndReverification() = runBlocking {
        val root = createTempDirectory().toFile()
        try {
            val job = bundle.copy(files = bundle.files + entry("config.json"))
            var corrupt = true
            val storage = ModelStorage(root, vault, { fit }) { url, _, _ ->
                response(200, if (corrupt && url.endsWith("json")) ByteArray(bytes.size) else bytes)
            }
            assertFails { storage.install(job) {} }
            assertTrue(root.walk().none { it.name == revision })
            storage.discard(job)
            corrupt = false
            var ready = job
            val path = storage.install(job) { ready = it }
            File(path).resolveSibling("config.json").writeText("broken")
            assertFails { storage.fingerprint(path, listOf(ready.copy(phase = Transfer.Ready))) }
            assertFails { storage.install(ready.copy(verifyOnly = true)) {} }
            assertFails { job.copy(files = job.files + entry("../bad")).validate() }
            assertNotNull(fit.blocker(fit.free))
        } finally {
            root.deleteRecursively()
        }
        Unit
    }

    /** Exercises Room-style checkpoints, persisted assignments, TOFU changes and memory fallback. */
    @Test
    fun restartAndRoute() = runBlocking {
        val root = createTempDirectory().toFile()
        val rows = mutableMapOf<String, ModelRecord>()
        val dao = object : ModelDao {
            override suspend fun records() = rows.values.toList()
            override suspend fun save(record: ModelRecord) { rows[record.id] = record }
        }
        val gallery = root.resolve("gallery").apply { mkdirs() }
        val imported = gallery.resolve("fast.litertlm").apply { writeBytes(bytes) }
        var memory = 5L shl 30
        try {
            repeat(2) { attempt ->
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                try {
                    val prefs = PreferenceDataStoreFactory.create(scope = scope) { root.resolve("test.preferences_pb") }
                    val repository = DesktopLocalModelRepository(DesktopModelScanner(gallery.toPath()), SettingsRepository(prefs))
                    val storage = ModelStorage(root.resolve("models"), vault, { fit }) { _, _, _ -> response(200, bytes) }
                    val library = ModelLibrary(scope, dao, storage, prefs, repository) {}
                    val router = TierRouter(scope, prefs, library, 1, { memory }) { error("No native runtime") }
                    val fast = repository.discoverLocalModels().first()
                    if (attempt == 0) {
                        assertFails { library.authorize(fast) }
                        imported.appendText("changed")
                        library.trust(checkNotNull(library.review.value))
                        withTimeout(5000) { library.review.first { it == null } }
                        assertNull(prefs.data.first()[stringPreferencesKey("trusted." + fast.id)])
                        imported.writeBytes(bytes)
                        assertFails { library.authorize(fast) }
                        library.trust(checkNotNull(library.review.value))
                        withTimeout(5000) { library.review.first { it == null } }
                        library.change(bundle, Transfer.Queued).join()
                        library.drain()
                        val quality = repository.availableModels.first().last()
                        router.assign(DispatchMode.Fast, fast.id).join()
                        router.assign(DispatchMode.Quality, quality.id).join()
                    }
                    library.authorize(fast)
                    val ready = library.jobs.value.single()
                    assertEquals(Transfer.Ready, ready.phase)
                    val installed = assertNotNull(library.installed(ready, repository.availableModels.first()))
                    assertNotEquals(fast.id, installed.id)
                    assertNull(library.installed(ready.copy(phase = Transfer.Verifying), listOf(installed)))
                    assertEquals(fast, router.route(fast, false) { true }.primary)
                    assertEquals(fast, router.route(fast, true) { true }.fallback)
                    memory = 1
                    assertNotNull(router.route(fast, true) { true }.reason)
                    memory = 5L shl 30
                    if (attempt == 1) {
                        checkFallback(router, fast)
                        imported.appendText("changed")
                        assertFails { library.authorize(fast) }
                        assertTrue(checkNotNull(library.review.value).changed)
                    }
                } finally {
                    scope.coroutineContext.job.cancelAndJoin()
                }
            }
        } finally {
            root.deleteRecursively()
        }
    }

    /** Quality may fall back only on load failure, never on cancellation or after emitting output. */
    private suspend fun checkFallback(router: TierRouter, fast: LocalAiModel) {
        val opened = mutableListOf<String>()
        var fault = "load"
        // The IO flow crosses a dispatcher boundary. Fail only after a token reaches the caller.
        val firstToken = CompletableDeferred<Unit>()
        val engine = DesktopInferenceEngine(
            profileFor = { model ->
                LocalRequestProfile(LocalModelProfile(LocalBackend.CPU, replyTokens = if (model.id == fast.id) 128 else 640))
            }, router = router
        ) { config ->
            val name = config.model.id
            opened += name
            if (name != fast.id) {
                if (fault == "load") error("Quality unavailable")
                if (fault == "cancel") throw CancellationException("stopped")
            }
            DesktopInferenceEngineTest.FakeRuntime(chunks = {
                emit(name)
                if (fault == "stream") {
                    withTimeout(5000) { firstToken.await() }
                    error("network")
                }
            })
        }
        try {
            engine.initialize(fast).getOrThrow()
            val request = LlmTurnRequest("Explain this", emptyList())
            assertEquals(640, engine.preflight(fast, request).replyTokens)
            assertEquals(128, engine.preflight(fast, request.copy(confirmedModelId = fast.id)).replyTokens)
            assertFailsWith<IllegalStateException> {
                engine.preflight(fast, request.copy(confirmedModelId = "obsolete"))
            }
            val complex = engine.generateResponseStream(fast, "Explain this", emptyList())
            assertEquals(fast.id, complex.single())
            assertEquals(Residency.FallbackActive, router.snapshot.value.state)
            assertEquals(1, opened.count { it == fast.id })
            fault = "cancel"
            assertFailsWith<CancellationException> { complex.collect() }
            fault = "stream"
            val output = mutableListOf<String>()
            assertFailsWith<IllegalStateException> {
                complex.collect { token ->
                    output += token
                    firstToken.complete(Unit)
                }
            }
            assertNotEquals(fast.id, output.single())
            fault = ""
            router.select(DispatchMode.Fast).join()
            assertEquals(fast.id, complex.single())
            router.select(DispatchMode.Quality).join()
            assertNotEquals(fast.id, complex.single())
            router.select(DispatchMode.Auto).join()
            val count = opened.size
            assertEquals(fast.id, engine.generateResponseStream(fast, "Hi", emptyList()).single())
            assertEquals(count, opened.size)
        } finally {
            engine.shutdown()
        }
    }
}
