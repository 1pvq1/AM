package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.*
import java.io.*
import java.net.*
import java.nio.file.*
import java.nio.file.attribute.*
import kotlin.io.path.*
import kotlinx.coroutines.*

/** Finds readable LiteRT-LM models without writing into their source folders. */
internal class DesktopModelScanner(
    private val gallery: Path = Path(
        System.getProperty("user.home"),
        "Library/Application Support/com.google.AIEdgeGallery/Documents"
    )
) : ModelScanner {

    /** Returns Gallery models in deterministic order with Gemma E4B v2 first. */
    override suspend fun scanForModels(): List<LocalAiModel> = withContext(Dispatchers.IO) {
        if (Files.notExists(gallery)) emptyList() else scan(gallery, "AI Edge Gallery")
    }

    /** Scans a user-chosen folder without following directory symlinks. */
    override suspend fun scanFolderTree(treeUriString: String): List<LocalAiModel> =
        withContext(Dispatchers.IO) { scan(toPath(treeUriString), "Model folder") }

    /** Validates an explicitly selected path and returns its canonical registration. */
    override suspend fun parseModelFromUri(uriString: String, sourceTag: String): Result<LocalAiModel> =
        withContext(Dispatchers.IO) { runCatching { parse(toPath(uriString), sourceTag) } }

    /** Walks the selected root and checks cancellation between files. */
    private suspend fun scan(root: Path, sourceTag: String): List<LocalAiModel> {
        val canonicalRoot = root.toRealPath()
        require(canonicalRoot.isDirectory()) { "Model folder is unavailable: $root" }
        val context = currentCoroutineContext()
        val models = mutableListOf<LocalAiModel>()
        Files.walkFileTree(canonicalRoot, object : SimpleFileVisitor<Path>() {
            /** Records candidates with a readable LiteRT-LM header. */
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                context.ensureActive()
                if ("/.androidmaiden-models/" !in file.toString() && file.none { it.toString().endsWith(".part") } && file.extension.equals("litertlm", ignoreCase = true)) {
                    runCatching { parse(file, sourceTag) }.getOrNull()?.let(models::add)
                }
                return FileVisitResult.CONTINUE
            }

            /** Skips an unreadable child and still reports an unreadable scan root. */
            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                context.ensureActive()
                if (file == canonicalRoot) throw exc
                return FileVisitResult.CONTINUE
            }
        })
        return models.distinctBy { it.id }
            .sortedWith(compareByDescending<LocalAiModel> { it.supportsSpeculativeDecoding }.thenBy { it.path })
    }

    /** Checks the container header and creates metadata without copying model data. */
    private fun parse(path: Path, sourceTag: String): LocalAiModel {
        val file = path.toRealPath()
        require(file.extension.equals("litertlm", ignoreCase = true) && file.isRegularFile() && file.isReadable()) {
            "Select a readable .litertlm model file."
        }
        require(Files.newInputStream(file).use { it.readNBytes(8).decodeToString() } == "LITERTLM") {
            "Invalid LiteRT-LM model: ${file.name}"
        }
        val gemmaV2 = file.name.equals("gemma-4-E4B-it.litertlm", ignoreCase = true) &&
            file.parent.name == "v2" && file.parent.parent?.name == "Gemma_4_E4B_it"
        return LocalAiModel(
            id = file.toString(),
            name = file.nameWithoutExtension,
            path = file.toString(),
            format = ModelFileFormat.LITERT_LM,
            sizeBytes = file.fileSize(),
            sourceTag = sourceTag,
            supportsSpeculativeDecoding = gemmaV2 ||
                (file.name.equals("gemma-4-12B-it.litertlm", true) && LiteRtHeader.read(file.toFile()).integrated)
        )
    }

    /** Accepts desktop filesystem paths and file URIs from persisted registrations. */
    private fun toPath(value: String): Path =
        if (value.startsWith("file:")) Paths.get(URI(value)) else Paths.get(value)
}
