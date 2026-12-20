package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.models.*
import java.io.*
import java.net.*
import kotlinx.serialization.json.*

internal interface ModelVault {
    /** Reads a token only when a Hub request needs it. */
    fun read(): String?
    /** Replaces or removes the saved token. */
    fun save(value: String?)
}

/** Explicit redirect handling keeps credentials on the original Hub origin. */
internal class HubClient(private val vault: ModelVault) {
    /** Opens a fresh signed URL for every request and never stores redirect targets. */
    fun open(source: String, offset: Long = 0, validator: String? = null): HttpURLConnection {
        var url = URL(source)
        val secret = vault.read()
        var original = true
        repeat(8) {
            require(url.protocol == "https" && url.userInfo == null)
            original = original && url.host == "huggingface.co" && url.port in listOf(-1, 443)
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (original && secret != null) conn.setRequestProperty("Authorization", "Bearer $secret")
                if (offset > 0 && validator != null) {
                    conn.setRequestProperty("Range", "bytes=$offset-")
                    conn.setRequestProperty("If-Range", validator)
                }
                when (val code = conn.responseCode) {
                    301, 302, 303, 307, 308 -> url = URL(url, conn.getHeaderField("Location"))
                    401, 403 -> throw CatalogException(SourceIssue.Access)
                    404 -> throw CatalogException(SourceIssue.Missing)
                    200, 206, 416 -> return conn
                    else -> error("Hub returned HTTP $code. Retry later.")
                }
            } catch (e: Exception) {
                conn.disconnect()
                if (e is IOException) error("Hub unavailable. Check your connection and retry.")
                throw e
            }
            conn.disconnect()
        }
        error("Too many redirects.")
    }

    /** Caps metadata reads independently of model transfers. */
    private fun metadata(path: String): JsonElement {
        val conn = open("https://huggingface.co/api/models$path")
        try {
            val buffer = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val bytes = ByteArray(16384)
                while (true) {
                    val n = input.read(bytes)
                    if (n < 0) break
                    check(buffer.size() + n <= 8388608) { "Repository metadata too large." }
                    buffer.write(bytes, 0, n)
                }
            }
            return Json.parseToJsonElement(buffer.toString("UTF-8"))
        } catch (_: Exception) {
            error("Cannot read Hub metadata. Retry or choose another repository.")
        } finally {
            conn.disconnect()
        }
    }

    /** Limits results to LiteRT-LM repositories. */
    fun search(query: String) = metadata("?filter=litert-lm&limit=12&search=" + URLEncoder.encode(query, "UTF-8"))
        .jsonArray.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }

    /** Pins file URLs to the commit carrying their LFS digests. */
    fun inspect(repo: String): List<ModelManifest> {
        require(repo.matches(Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]*/[A-Za-z0-9_-][A-Za-z0-9_.-]*"))) { "Enter owner/repository." }
        return parse(repo, metadata("/$repo?blobs=true").jsonObject)
    }

    /** Only exposes immutable artifacts with complete published integrity metadata. */
    internal fun parse(repo: String, info: JsonObject): List<ModelManifest> {
        val revision = info.getValue("sha").jsonPrimitive.content
        val artifacts = info.getValue("siblings").jsonArray.mapNotNull { node ->
            val item = node.jsonObject
            val name = item.getValue("rfilename").jsonPrimitive.content
            if (name.split('/').any { it in listOf("", ".", "..") }) return@mapNotNull null
            val lfs = item["lfs"] as? JsonObject ?: return@mapNotNull null
            val hash = lfs["sha256"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val size = lfs["size"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val encoded = name.split('/').joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
            name to Artifact(name.substringAfterLast('/'), "https://huggingface.co/$repo/resolve/$revision/$encoded", size, hash, relativePath = name,
                role = when {
                    name.endsWith(".litertlm") -> "bundle"
                    "tokenizer" in name -> "tokenizer"
                    name.endsWith(".json") -> "config"
                    else -> "weights"
                })
        }
        return artifacts.filter {
            val name = it.first.lowercase()
            name.endsWith(".litertlm") && !name.endsWith("-web.litertlm") && "webgpu" !in name
        }.mapNotNull { (path, entry) ->
            val folder = path.substringBeforeLast('/', "")
            val extras = artifacts.filter { it.first.substringBeforeLast('/', "") == folder &&
                it.second.name in setOf("config.json", "tokenizer.json", "tokenizer.model", "weights.bin") }.map { it.second }
            val details = if (repo in Catalog().repos) BundleCapabilities(
                inputs = listOf("text", "image", "audio"), outputs = listOf("text"),
                tools = true, context = 131072
            ) else BundleCapabilities()
            val model = ModelManifest(repo, revision, entry.name, listOf(entry) + extras, details)
            model.takeIf { runCatching { it.validate() }.isSuccess }
        }.groupBy { it.id }.values.mapNotNull { it.singleOrNull() }
    }
}
