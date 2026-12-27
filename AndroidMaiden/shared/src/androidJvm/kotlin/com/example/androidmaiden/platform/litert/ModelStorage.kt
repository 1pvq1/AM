package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.models.*
import java.io.*
import java.net.*
import java.security.*
import kotlinx.coroutines.*
import kotlin.time.*

/** Uses sibling staging directories and one rename for whole-version visibility. */
internal class ModelStorage(
    private val root: File, private val vault: ModelVault, private val device: (File) -> DeviceFit,
    override val suggestedRoot: String = "",
    private val connect: (String, Long, String?) -> HttpURLConnection = HubClient(vault)::open
) : ModelFiles {
    private val hub = HubClient(vault)
    /** Resolves remote metadata without saving temporary signed URLs. */
    override suspend fun inspect(repo: String) = hub.inspect(repo)
    /** Searches public and authorized repositories. */
    override suspend fun search(query: String) = hub.search(query)
    /** Reads current storage and network constraints. */
    override fun installedPath(job: ModelManifest) = directory(job).resolve(job.entry).canonicalPath

    override fun fit() = destination("")

    /** Keeps legacy installs under the original root and reserves an isolated managed subtree. */
    private fun base(id: String): File = if (id.isBlank() || id.startsWith("content:")) root
        else File(id).canonicalFile.resolve(".androidmaiden-models")

    /** Checks free space on the actual destination volume. */
    override fun destination(root: String): DeviceFit {
        val dir = base(root)
        if (root.isNotBlank() && !root.startsWith("content:")) {
            require(File(root).isAbsolute && (File(root).isDirectory || root == suggestedRoot)) {
                "Reconnect or select the model folder."
            }
        }
        dir.mkdirs()
        check(dir.canonicalFile == dir.absoluteFile || root.isEmpty() || root.startsWith("content:")) {
            "Choose a folder without a linked managed directory."
        }
        return device(dir)
    }

    /** Removes only manifest-owned files, preserving any unrelated files. */
    override fun remove(job: ModelManifest): Boolean {
        val target = directory(job)
        return job.files.all { part ->
            val file = target.resolve(part.name)
            !file.exists() || file.delete()
        }.also { if (it) target.delete() }
    }

    /** Computes a displayable fingerprint without implying trust. */
    override suspend fun sha(path: String) = digest(File(path))
    /** Keeps tokens out of manifests and restricts them to Hub token syntax. */
    override fun token(value: String?) {
        require(value == null || value.matches(Regex("hf_[A-Za-z0-9]{8,200}"))) { "Use a Hugging Face read token." }
        vault.save(value)
    }

    /** Separates variants in a repository even at the same commit. */
    private fun directory(job: ModelManifest): File {
        job.validate()
        val key = MessageDigest.getInstance("SHA-256").digest((job.modelId + job.instance).encodeToByteArray()).toHexString()
        val folder = base(job.rootId)
        if (job.rootId.startsWith("/")) check(folder.canonicalFile == folder.absoluteFile) { "Managed root changed." }
        val base = folder.canonicalFile
        val target = base.resolve(key).resolve(job.revision)
        check(target.canonicalFile == target.absoluteFile) { "Unsafe model directory." }
        return target
    }

    /** Derives an isolated sibling inaccessible to managed model selection. */
    private fun staging(job: ModelManifest) = directory(job).parentFile!!.resolve(job.revision + ".part").also {
        check(it.canonicalFile == it) { "Unsafe staging directory." }
    }

    /** Cancelling never deletes published models. */
    override fun discard(job: ModelManifest) {
        val dir = staging(job)
        for (part in job.files) {
            dir.resolve(part.name + ".part").delete()
            dir.resolve(part.name).delete()
        }
        dir.delete()
    }

    /** Streams the entire file and observes cancellation between chunks. */
    private suspend fun digest(file: File): String {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val bytes = ByteArray(1024 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(bytes)
                if (count < 0) break
                sha.update(bytes, 0, count)
            }
        }
        return sha.digest().toHexString()
    }

    /** Distinguishes externally trusted imports from managed models by canonical path. */
    override suspend fun fingerprint(path: String, records: List<ModelManifest>): String? {
        val file = File(path).canonicalFile
        check(file.isFile && file.canRead()) { "File unavailable. Reconnect storage and check again." }
        require(file.extension.equals("litertlm", true)) { "Select a LiteRT-LM file." }
        if (!file.inputStream().use {
            val header = ByteArray(8)
            it.read(header) == 8 && header.decodeToString() == "LITERTLM"
        }) throw IntegrityFailure("Invalid LiteRT-LM file header. Restore a known good copy.")
        if (!file.path.startsWith(root.canonicalPath + File.separator) &&
            "/.androidmaiden-models/" !in file.path) return digest(file)
        val job = records.find { it.phase == Transfer.Ready && !it.corrupt && !it.copyRemoved &&
            (it.installedAt ?: installedPath(it)) == file.path }
            ?: error("Managed model is not ready. Resume or verify it in Downloads.")
        for (part in job.files) verify(directory(job).resolve(part.name), part)
        return null
    }

    /** Enforces size and cryptographic integrity for every constituent. */
    private suspend fun verify(file: File, part: Artifact) {
        check(file.isFile && file.canRead()) { "Cannot read ${part.name}. Reconnect storage and retry verification." }
        if (file.length() != part.size || digest(file) != part.sha256)
            throw IntegrityFailure("Size or SHA-256 mismatch for " + part.name + ". Re-download the model.")
    }

    /** Reconciles the journal with actual staged lengths after interruption. */
    override suspend fun install(job: ModelManifest, checkpoint: suspend (ModelManifest) -> Unit): String {
        if (!job.verifyOnly) destination(job.rootId)
        val target = directory(job)
        val stage = staging(job)
        val parts = job.files.toMutableList()
        val backup = target.resolveSibling(target.name + ".old")
        if (!target.exists() && backup.exists()) check(backup.renameTo(target)) { "Unable to recover previous version." }
        val checking = job.verifyOnly || !stage.exists() && target.exists() && parts.all { it.verified }
        if (!checking) {
            check(stage.isDirectory || stage.mkdirs()) { "Cannot create model storage." }
            val needed = parts.sumOf {
                val staged = stage.resolve(it.name)
                val stored = if (staged.isFile) staged.length() else stage.resolve(it.name + ".part").length()
                (it.size - stored).coerceAtLeast(0)
            }
            destination(job.rootId).blocker(needed)?.let { error(it) }
        }
        for ((index, part) in parts.withIndex()) {
            val temp = stage.resolve(part.name + ".part")
            val file = if (checking) target.resolve(part.name) else stage.resolve(part.name)
            check(temp.canonicalFile == temp && file.canonicalFile == file) { "Unexpected linked artifact." }
            if (!checking && !file.exists()) {
                download(temp, part, job.rootId) { progress ->
                    parts[index] = progress
                    checkpoint(job.copy(files = parts.toList(), phase = Transfer.Downloading))
                }
            }
            val source = if (checking || file.exists()) file else temp
            checkpoint(job.copy(files = parts.toList(), phase = Transfer.Verifying))
            verify(source, part)
            if (part.name == job.entry) {
                val header = ByteArray(8)
                if (source.inputStream().use { it.read(header) } != 8 || header.decodeToString() != "LITERTLM")
                    throw IntegrityFailure("Unsupported LiteRT-LM header. Choose another bundle.")
            }
            if (source == temp) check(temp.renameTo(file)) { "Cannot finalize staged file." }
            parts[index] = parts[index].copy(bytes = part.size, verified = true)
            checkpoint(job.copy(files = parts.toList(), phase = Transfer.Verifying))
        }
        currentCoroutineContext().ensureActive()
        if (!checking) {
            check(!target.exists() && stage.renameTo(target)) { "Version already exists. Use Re-download for a separate copy." }
        }
        return target.resolve(job.entry).absolutePath
    }

    /** Resumes only validated byte ranges. A stale validator forces a clean restart. */
    private suspend fun download(file: File, part: Artifact, rootId: String, report: suspend (Artifact) -> Unit) {
        var offset = file.length()
        if (offset == part.size) return
        if (offset > part.size || part.validator == null) offset = 0
        repeat(2) {
            currentCoroutineContext().ensureActive()
            val connection = connect(part.url, offset, part.validator)
            try {
                val validator = connection.getHeaderField("ETag")?.takeUnless { it.startsWith("W/") }
                    ?: connection.getHeaderField("Last-Modified")
                val code = connection.responseCode
                if (code == 416 || code == 206 && (offset == 0L || validator != part.validator ||
                    connection.getHeaderField("Content-Range") != "bytes $offset-" + (part.size - 1) + "/" + part.size)) {
                    if (file.exists()) check(file.delete()) { "Cannot clear the stale transfer." }
                    offset = 0
                    return@repeat
                }
                check(code == 200 || code == 206) { "Transfer failed. Retry." }
                if (code == 200) offset = 0
                destination(rootId).blocker((part.size - file.length()).coerceAtLeast(0))?.let { error(it) }
                file.outputStreamFor(offset).use { out ->
                    var clock = TimeSource.Monotonic.markNow()
                    report(part.copy(bytes = offset, validator = validator, verified = false))
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            check(offset + count <= part.size) { "Unexpected file size. Re-download." }
                            out.write(buffer, 0, count)
                            offset += count
                            if (clock.elapsedNow().inWholeMilliseconds >= 500 || offset == part.size) {
                                report(part.copy(bytes = offset, validator = validator, verified = false))
                                clock = TimeSource.Monotonic.markNow()
                            }
                        }
                    }
                    out.fd.sync()
                }
                check(offset == part.size) { "Transfer interrupted. Retry to resume." }
                return
            } catch (_: IOException) {
                error("Transfer interrupted. Check network and storage, then retry.")
            } finally {
                connection.disconnect()
            }
        }
        error("Server rejected the byte range. Re-download.")
    }

    /** Opening in overwrite mode truncates the stale prefix before checkpointing. */
    private fun File.outputStreamFor(offset: Long) = FileOutputStream(this, offset > 0)
}
