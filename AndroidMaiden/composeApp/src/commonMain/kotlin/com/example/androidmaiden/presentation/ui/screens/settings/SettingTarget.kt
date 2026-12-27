package com.example.androidmaiden.presentation.ui.screens.settings

import com.example.androidmaiden.presentation.ui.screens.music.LocalMusic
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.example.androidmaiden.platform.stringResource
import com.example.androidmaiden.presentation.ui.components.LocalAppIconSelection
import com.example.androidmaiden.presentation.ui.screens.settings.SettingsSection.*
import com.example.androidmaiden.presentation.ui.screens.settings.general.nativeName
import com.example.androidmaiden.presentation.ui.screens.settings.appearance.LocalImmersiveDisplay
import com.example.androidmaiden.presentation.ui.theme.core.AppSpacing

/** One destination per control. Only static, localized strings participate in search. */
internal enum class SettingTarget(val section: SettingsSection, val label: String, vararg val aliases: String) {
    THEME(APPEARANCE, "settings_appearance_theme", "settings_appearance_theme_light",
        "settings_appearance_theme_dark", "settings_appearance_theme_system"),
    PALETTE(APPEARANCE, "settings_palette", "settings_palette_default"),
    DYNAMIC_COLOR(APPEARANCE, "settings_appearance_dynamic_color", "settings_appearance_dynamic_color_desc"),
    BUTTONS(APPEARANCE, "settings_appearance_button_style", "settings_appearance_button_style_both",
        "settings_appearance_button_style_icon_only", "settings_appearance_button_style_text_only"),
    MUSIC_PANEL(DEVELOPER, "music_panel", "music_overlay", "music_split", "music_title"),
    MUSIC_BACKGROUND(DEVELOPER, "settings_music_background", "settings_music_background_summary", "music_title"),
    MINI_PLAYER(DEVELOPER, "settings_mini_player", "settings_mini_player_summary"),
    IMMERSIVE(APPEARANCE, "settings_immersive_display", "settings_immersive_display_summary"),
    APP_ICON(APPEARANCE, "settings_app_icon"),
    CONTROLS(APPEARANCE, "settings_controls", "settings_controls_summary", "settings_file_header_position"),
    APP_LANGUAGE(LANGUAGE, "settings_language_title", *Language.entries.map { it.stringResId }.toTypedArray()),
    CHAT_VIEW(CHAT, "chat_view_setting", "chat_display_settings", "chat_regular_view", "chat_virtual_view"),
    READING(CHAT, "chat_reading_style", "chat_bubbles", "chat_anchored_paragraphs"),
    BACKGROUND(CHAT, "settings_chat_personalization_background", "chat_background_muted",
        "chat_background_companion", "chat_background_accent"),
    MARKDOWN(CHAT, "chat_rich_markdown", "chat_rich_markdown_description"),
    MARKDOWN_SAMPLE(CHAT, "chat_preview_markdown"),
    DICTATION(CHAT, "voice_engine", "voice_language", "voice_translate_to", "voice_visualizer"),
    SPEECH(CHAT, "chat_speech_engine", "chat_speech_system"),
    TEST_ALL(NETWORK, "probe_all", "probe_services"),
    GOOGLE(NETWORK, "probe_google"),
    HUGGING_FACE(NETWORK, "probe_hugging_face"),
    CIVITAI(NETWORK, "probe_civitai"),
    GITHUB(NETWORK, "probe_github"),
    URL(NETWORK, "settings_network_website_url_label", "settings_network_description"),
    ONLINE_CHECK(NETWORK, "settings_network_check_connectivity_button"),
    LOCAL_CHECK(NETWORK, "settings_check_local_model"),
    MODEL(LLM, "settings_llm_default_model", "settings_llm_model_version"),
    API_KEY(LLM, "settings_llm_api_key"),
    ADDRESS(LLM, "settings_advanced_llm_local_address_label"),
    PRESETS(LLM, "llm_prompt_presets"),
    ADVANCED(LLM, "settings_advanced_title", "settings_advanced_llm_title"),
    DOWNLOAD_AGE(FILES, "settings_download_age", "settings_download_help"),
    REMINDERS(NOTIFICATIONS, "settings_reminders", "settings_notifications_description"),
    DIAGNOSTICS(DEVELOPER, "chat_developer_mode", "chat_diagnostics_title", "chat_developer_description"),
    DEV_CONTEXT(DEVELOPER, "dev_context", "chat_diagnostics_title"),
    DEV_TOKENS(DEVELOPER, "dev_tokens", "chat_diagnostics_title"),
    DEV_MODEL(DEVELOPER, "dev_model", "chat_diagnostics_title"),
    DEV_HARDWARE(DEVELOPER, "dev_hardware", "chat_diagnostics_title"),
    DEV_TIMING(DEVELOPER, "dev_timing", "chat_diagnostics_title"),
    DEV_ATTACHMENTS(DEVELOPER, "dev_attachments", "chat_diagnostics_title"),
    DEV_EXPORT(DEVELOPER, "dev_export", "chat_diagnostics_title"),
    DEV_PROTECT(DEVELOPER, "dev_protect", "dev_privacy"),
    DEV_NAMES(DEVELOPER, "dev_names", "dev_privacy"),
    DEV_PREVIEWS(DEVELOPER, "dev_previews", "dev_privacy"),
    DEV_PATHS(DEVELOPER, "dev_paths", "dev_privacy"),
    DEV_IDENTITIES(DEVELOPER, "dev_identities", "dev_privacy"),
    VERSION(ABOUT, "settings_about_app_version")
}

@Composable
internal fun searchSettings(words: List<String>): List<SettingsEntry> {
    val playback = LocalMusic.current != null
    val immersive = LocalImmersiveDisplay.current != null
    val icons = LocalAppIconSelection.current != null
    return SettingTarget.entries.filter {
        when (it) {
            SettingTarget.MINI_PLAYER, SettingTarget.MUSIC_BACKGROUND, SettingTarget.MUSIC_PANEL -> playback
            SettingTarget.IMMERSIVE -> immersive
            SettingTarget.APP_ICON -> icons
            else -> true
        }
    }.map { target ->
        val nativeNames = if (target == SettingTarget.APP_LANGUAGE) Language.entries.mapNotNull { it.nativeName } else emptyList()
        val labels = listOf(stringResource(target.label)) + target.aliases.map { stringResource(it) } + nativeNames
        SettingsEntry(target.section, stringResource(target.section.titleResId), labels, target)
    }.filter { it.matches(words) }
        .sortedByDescending { entry ->
            words.count { entry.labels.first().contains(it, ignoreCase = true) }
        }
}

/** A new request can target the same row again. Scrolling it out and back must not replay the highlight. */
internal class SettingReveal(val target: SettingTarget) {
    var ready by mutableStateOf(false)
    var consumed = false
}

internal val LocalSettingReveal = compositionLocalOf<SettingReveal?> { null }

@Composable
internal fun SettingRow(target: SettingTarget, content: @Composable () -> Unit) {
    val request = LocalSettingReveal.current?.takeIf { it.target == target && it.ready }
    val requester = remember { BringIntoViewRequester() }
    val focus = remember { FocusRequester() }
    val strength = remember(request) { Animatable(0f) }
    LaunchedEffect(request) {
        if (request == null || request.consumed) return@LaunchedEffect
        withFrameNanos { }
        requester.bringIntoView()
        // Focus the non-editing wrapper so text fields do not reopen the keyboard.
        focus.requestFocus()
        request.consumed = true
        strength.snapTo(1f)
        strength.animateTo(0f, keyframes {
            durationMillis = 1500
            1f at 1100
        })
    }
    val accent = MaterialTheme.colorScheme.primary
    val shape = MaterialTheme.shapes.medium
    val emphasis = if (strength.value > 0f) {
        Modifier.background(accent.copy(alpha = 0.12f * strength.value), shape)
            .border(AppSpacing.ringStroke, accent.copy(alpha = strength.value), shape)
    } else Modifier
    Box(
        Modifier.fillMaxWidth().bringIntoViewRequester(requester)
            .focusRequester(focus).focusable(enabled = request != null).then(emphasis)
    ) { content() }
}
