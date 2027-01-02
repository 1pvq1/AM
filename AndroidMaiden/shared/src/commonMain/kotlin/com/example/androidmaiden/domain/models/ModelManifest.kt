package com.example.androidmaiden.domain.models

import kotlinx.serialization.*

class IntegrityFailure(message: String) : IllegalStateException(message)

enum class Transfer { Queued, Downloading, Paused, Verifying, StagedReady, Ready, Failed, Cancelled }

@Serializable
data class Artifact(
    val name: String, val url: String, val size: Long, val sha256: String,
    val validator: String? = null, val bytes: Long = 0, val verified: Boolean = false,
    val relativePath: String = name, val role: String = "bundle", val byteRange: LongRangeSpec? = null
)

/** Null means the publisher has not stated a capability for this bundle. */
@Serializable
data class BundleCapabilities(
    val inputs: List<String>? = null, val outputs: List<String>? = null,
    val tools: Boolean? = null, val structured: Boolean? = null,
    val context: Int? = null, val quantization: String? = null, val thinking: Boolean? = null
)

@Serializable
data class ModelManifest(
    val repo: String, val revision: String, val entry: String, val files: List<Artifact>,
    val capabilities: BundleCapabilities = BundleCapabilities(),
    val phase: Transfer = Transfer.Queued, val issue: String? = null, val schema: Int = 2,
    val verifyOnly: Boolean = false,
    val rootId: String = "", val instance: String = "", val replaces: String? = null,
    val corrupt: Boolean = false, val copyRemoved: Boolean = false, val installedAt: String? = null,
    val verificationInterrupted: Boolean = false,
    @Transient val bytesPerSecond: Long = 0,
    @Transient val elapsedSeconds: Long = 0
) {
    val variantPath get() = files.firstOrNull { it.name == entry }?.relativePath ?: entry
    val modelId get() = "$repo/$variantPath"
    val id get() = "$repo/$revision/$variantPath" + if (instance.isEmpty()) "" else "#$instance"
    val hash get() = files.first { it.name == entry }.sha256
    val total get() = files.sumOf { it.size }
    val received get() = files.sumOf { it.bytes }

    /** Rejects ambiguous or unsafe manifests before touching local storage. */
    fun validate() {
        require(instance.matches(Regex("[a-zA-Z0-9-]{0,64}")))
        require(schema in 1..2 && revision.matches(Regex("[0-9a-f]{40,64}")))
        require(repo.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*/[A-Za-z0-9_-][A-Za-z0-9_.-]*")))
        require(entry.endsWith(".litertlm") && files.any { it.name == entry })
        require(files.size in 1..512 && files.distinctBy { it.name.lowercase() }.size == files.size)
        files.forEach {
            require(it.relativePath.split('/').none { segment -> segment in listOf("", ".", "..") } &&
                it.relativePath.substringAfterLast('/') == it.name)
            require(it.byteRange == null) { "Section updates require a newer runtime." }
            require(it.name.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_. -]*")) && !it.name.endsWith(".part"))
            require(it.size in 1..(1L shl 42) && it.sha256.matches(Regex("[0-9a-f]{64}")))
            require(it.url.startsWith("https://huggingface.co/$repo/resolve/$revision/") &&
                it.url.none { c -> c in "?#\r\n" })
        }
    }
}

data class DeviceFit(val free: Long, val ram: Long, val writable: Boolean, val network: String,
    val platform: String = "", val chip: ModelTarget? = null, val host: ModelHost = ModelHost.Unknown
) {
    /** Rechecks headroom before transfer, allowing space for app and OS writes. */
    fun blocker(bytes: Long): String? = when {
        !writable -> "Model storage is not writable. Check permissions."
        network == "Offline" -> "Offline. Reconnect and retry."
        free < bytes + (512L shl 20) -> "Free more storage. A 512 MiB reserve is required."
        else -> null
    }
}

@Serializable
data class LongRangeSpec(val offset: Long, val length: Long)

data class ImportSource(val path: String, val size: Long, val needsCopy: Boolean)

interface ModelFiles {
    /** Returns a directly usable file or the cost of importing a provider document. */
    fun source(value: String) = ImportSource(value, 0L, false)
    /** Limits removal to an app-owned runtime copy. */
    fun removeImport(path: String): Boolean = false

    val suggestedRoot: String get() = ""
    val sharedStorage: Boolean get() = false
    /** Resolves a picker result and retains any necessary grant. */
    fun resolveRoot(value: String): String = value
    /** Human-readable location only. Storage and permission checks always use the original value. */
    fun locationLabel(value: String): String = value
    /** Checks the chosen destination without changing existing installations. */
    fun destination(root: String): DeviceFit = fit()
    /** Removes only a known managed version. */
    fun remove(job: ModelManifest): Boolean = false
    /** Hashes an individual installed file for source matching. */
    suspend fun sha(path: String): String = error("Fingerprint unavailable")

    /** Resolves repository metadata to pinned, verifiable bundles. */
    suspend fun inspect(repo: String): List<ModelManifest>
    /** Finds candidate repositories. */
    suspend fun search(query: String): List<String>
    /** Reads live headroom and connectivity. */
    fun fit(): DeviceFit
    fun installedPath(job: ModelManifest): String? = null
    /** Stages, verifies and publishes one complete version. */
    suspend fun install(job: ModelManifest, checkpoint: suspend (ModelManifest) -> Unit): String
    /** Removes only unpublished bytes. */
    fun discard(job: ModelManifest)
    /** Returns true for a verified managed model, or checks an imported file fingerprint. */
    suspend fun fingerprint(path: String, records: List<ModelManifest>): String?
    /** Stores or removes a credential in platform secure storage. */
    fun token(value: String?)
}
