package com.example.androidmaiden.domain.model

enum class DisplayOption(val key: String, val default: Boolean = true) {
    CONTEXT("dev_context"),
    TOKENS("dev_tokens"),
    MODEL("dev_model"),
    HARDWARE("dev_hardware"),
    TIMING("dev_timing"),
    ATTACHMENTS("dev_attachments"),
    EXPORT("dev_export"),
    PROTECT("dev_protect", false),
    NAMES("dev_names"),
    PREVIEWS("dev_previews"),
    PATHS("dev_paths"),
    IDENTITIES("dev_identities")
}

data class FilePrivacySettings(
    val enabled: Boolean = false,
    val names: Boolean = true,
    val previews: Boolean = true,
    val paths: Boolean = true,
    val identities: Boolean = true
)

data class DeveloperDisplaySettings(
    val developer: Boolean = false,
    val context: Boolean = true,
    val tokens: Boolean = true,
    val model: Boolean = true,
    val hardware: Boolean = true,
    val timing: Boolean = true,
    val attachments: Boolean = true,
    val export: Boolean = true,
    val privacy: FilePrivacySettings = FilePrivacySettings()
) {
    val hasDetails get() = context || tokens || model || hardware || developer && (timing || attachments)

    operator fun get(option: DisplayOption): Boolean = when (option) {
        DisplayOption.CONTEXT -> context
        DisplayOption.TOKENS -> tokens
        DisplayOption.MODEL -> model
        DisplayOption.HARDWARE -> hardware
        DisplayOption.TIMING -> timing
        DisplayOption.ATTACHMENTS -> attachments
        DisplayOption.EXPORT -> export
        DisplayOption.PROTECT -> privacy.enabled
        DisplayOption.NAMES -> privacy.names
        DisplayOption.PREVIEWS -> privacy.previews
        DisplayOption.PATHS -> privacy.paths
        DisplayOption.IDENTITIES -> privacy.identities
    }
}
