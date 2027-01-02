package com.example.androidmaiden.platform.litert

import com.example.androidmaiden.domain.models.ModelManifest
import java.security.MessageDigest

/** Names shared by the download writer and recovery scanner. */
internal object ModelFolder {
    const val MANAGED = ".androidmaiden-models"
    private val key = Regex("[0-9a-f]{64}")
    private val revision = Regex("[0-9a-f]{40,64}")

    fun hash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()).toHexString()
    fun directKey(job: ModelManifest) = hash(job.modelId + job.instance)
    fun sharedKey(job: ModelManifest) = "AndroidMaiden-" + hash(job.id)

    /** Classify each directory before entering it. Staging and backup trees are never imports. */
    enum class Kind { Ordinary, Managed, Versions, Published, Skip }

    fun child(parent: Kind, name: String): Kind = when {
        name.isBlank() || '/' in name || name == "." || name == ".." ||
            name.endsWith(".part") || name.endsWith(".old") -> Kind.Skip
        parent == Kind.Managed -> if (key.matches(name)) Kind.Versions else Kind.Skip
        parent == Kind.Versions -> if (revision.matches(name)) Kind.Published else Kind.Skip
        parent != Kind.Ordinary -> Kind.Skip
        name == MANAGED -> Kind.Managed
        name.startsWith("AndroidMaiden-") ->
            if (key.matches(name.removePrefix("AndroidMaiden-"))) Kind.Published else Kind.Skip
        else -> Kind.Ordinary
    }

    /** A display path never confers permission to open the corresponding file. */
    fun localLabel(id: String, volume: String?): String? {
        val relative = id.substringAfter(':', "").trimEnd('/')
        if (volume == null || ':' !in id || relative.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
        return "$volume/$relative"
    }
}
