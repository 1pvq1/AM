package com.example.androidmaiden.data.repository

import androidx.datastore.core.DataStore
import com.example.androidmaiden.domain.service.VoicePreferences
import androidx.datastore.preferences.core.*
import com.example.androidmaiden.domain.model.*
import com.example.androidmaiden.domain.service.SYSTEM_SPEECH_ENGINE
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Repository for managing application settings using DataStore Preferences.
 * Ensures settings persist across application restarts.
 */
class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val IMMERSIVE_DISPLAY = booleanPreferencesKey("immersive_display")
        val LAST_CHAT_SESSION = stringPreferencesKey("last_chat_session")
        val STT = stringPreferencesKey("stt_engine")
        val LANGUAGE_HINT = stringPreferencesKey("stt_locale")
        val VISUALIZER = stringPreferencesKey("voice_visualization")
        val TRANSLATION = stringPreferencesKey("voice_translation")
        val CHAT_SPEECH_ENGINE = stringPreferencesKey("chat_speech_engine")
        val CHAT_DEVELOPER_MODE = booleanPreferencesKey("chat_developer_mode")
        val ANCHORED_CHAT = booleanPreferencesKey("anchored_chat")
        val CHAT_VIEW_MODE = stringPreferencesKey("chat_view_mode")
        val CHAT_BACKGROUND = stringPreferencesKey("chat_background")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val OPENAI_API_KEY = stringPreferencesKey("openai_api_key")
        val CUSTOM_PROVIDER_URL = stringPreferencesKey("custom_provider_url")
        val CUSTOM_PROVIDER_API_KEY = stringPreferencesKey("custom_provider_api_key")
        val LOCAL_API_KEY = stringPreferencesKey("local_api_key")
        
        val SELECTED_MODEL = stringPreferencesKey("selected_model")
        val LOCAL_LLM_ADDRESS = stringPreferencesKey("local_llm_address")
        val SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
        val GRANTED_MODEL_FOLDER_URIS = stringSetPreferencesKey("granted_model_folder_uris")
        
        val DESKTOP_MODEL_FILES = stringSetPreferencesKey("desktop_model_files")
        val DESKTOP_MODEL_ID = stringPreferencesKey("desktop_model_id")
        val LOCAL_BACKEND = stringPreferencesKey("local_inference_backend")
        val LOCAL_SPECULATIVE_DECODING = booleanPreferencesKey("local_speculative_decoding")

        // Appearance
        val APP_ICON = stringPreferencesKey("app_icon")
        val MODEL_DRIVEN_ACTIONS = booleanPreferencesKey("model_driven_avatar_actions")
        val AVATAR_ART_STYLE = stringPreferencesKey("avatar_art_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_TYPE = stringPreferencesKey("theme_type")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val BUTTON_DISPLAY_STYLE = stringPreferencesKey("button_display_style")
        val USE_MATURE_MARKDOWN = booleanPreferencesKey("use_mature_markdown")
        val MODEL_CONFIGS_JSON = stringPreferencesKey("model_configs_json")

        // UI Control Appearance Customization
        val BREADCRUMB_SEPARATOR = stringPreferencesKey("breadcrumb_separator")
        val BREADCRUMB_MAX_SEGMENTS = stringPreferencesKey("breadcrumb_max_segments")
        val BREADCRUMB_ROOT_LABEL = stringPreferencesKey("breadcrumb_root_label")
        val FILE_ITEM_DESCRIPTION_MODE = stringPreferencesKey("file_item_description_mode")
        val FILE_ITEM_ICON_STYLE = stringPreferencesKey("file_item_icon_style")
        val FILE_ITEM_SHOW_DETAILS = booleanPreferencesKey("file_item_show_details")
        val HIDDEN_FILTER_MODE = stringPreferencesKey("hidden_filter_mode")
    }

    val immersiveDisplay = dataStore.data.map { it[Keys.IMMERSIVE_DISPLAY] ?: false }.distinctUntilChanged()

    suspend fun saveImmersiveDisplay(enabled: Boolean) = dataStore.edit { it[Keys.IMMERSIVE_DISPLAY] = enabled }

    val lastChatSession = dataStore.data.map { it[Keys.LAST_CHAT_SESSION] }
    val voicePreferences = dataStore.data.map {
        VoicePreferences(it[Keys.STT] ?: "system", it[Keys.LANGUAGE_HINT].orEmpty(),
            it[Keys.VISUALIZER] ?: "bars", it[Keys.TRANSLATION] ?: "zh-CN")
    }.distinctUntilChanged()

    suspend fun saveVoicePreferences(value: VoicePreferences) = dataStore.edit {
        it[Keys.STT] = value.engine
        it[Keys.LANGUAGE_HINT] = value.language
        it[Keys.VISUALIZER] = value.visualization
        it[Keys.TRANSLATION] = value.translation
    }

    val chatSpeechEngine = dataStore.data.map { it[Keys.CHAT_SPEECH_ENGINE] ?: SYSTEM_SPEECH_ENGINE }.distinctUntilChanged()
    val chatDeveloperMode = dataStore.data.map { it[Keys.CHAT_DEVELOPER_MODE] ?: false }
    val chatDisplaySettings: Flow<ChatDisplaySettings> = dataStore.data.map { preferences ->
        ChatDisplaySettings(
            viewMode = ChatViewMode.entries.firstOrNull { it.name == preferences[Keys.CHAT_VIEW_MODE] }
                ?: ChatViewMode.REGULAR,
            anchoredParagraphs = preferences[Keys.ANCHORED_CHAT] ?: false,
            richMarkdown = preferences[Keys.USE_MATURE_MARKDOWN] ?: false,
            background = ChatBackground.entries.firstOrNull { it.name == preferences[Keys.CHAT_BACKGROUND] }
                ?: ChatBackground.DEFAULT
        )
    }.distinctUntilChanged()

    suspend fun saveLastChatSession(id: String) = dataStore.edit { it[Keys.LAST_CHAT_SESSION] = id }
    suspend fun saveChatSpeechEngine(id: String) = dataStore.edit { it[Keys.CHAT_SPEECH_ENGINE] = id }
    suspend fun saveChatDeveloperMode(enabled: Boolean) = dataStore.edit { it[Keys.CHAT_DEVELOPER_MODE] = enabled }
    suspend fun saveAnchoredChat(enabled: Boolean) = dataStore.edit { it[Keys.ANCHORED_CHAT] = enabled }
    suspend fun saveChatViewMode(mode: ChatViewMode) = dataStore.edit { it[Keys.CHAT_VIEW_MODE] = mode.name }
    suspend fun saveChatBackground(background: ChatBackground) = dataStore.edit { it[Keys.CHAT_BACKGROUND] = background.name }

    // LLM Settings
    val geminiApiKey: Flow<String> = dataStore.data.map { it[Keys.GEMINI_API_KEY] ?: "" }
    val openaiApiKey: Flow<String> = dataStore.data.map { it[Keys.OPENAI_API_KEY] ?: "" }
    val customProviderUrl: Flow<String> = dataStore.data.map { it[Keys.CUSTOM_PROVIDER_URL] ?: "" }
    val customProviderApiKey: Flow<String> = dataStore.data.map { it[Keys.CUSTOM_PROVIDER_API_KEY] ?: "" }
    val localApiKey: Flow<String> = dataStore.data.map { it[Keys.LOCAL_API_KEY] ?: "" }

    val selectedModel: Flow<String?> = dataStore.data.map { it[Keys.SELECTED_MODEL] }
    val localLlmAddress: Flow<String> = dataStore.data.map { it[Keys.LOCAL_LLM_ADDRESS] ?: "http://localhost:1234/v1" }
    val selectedProviderId: Flow<String> = dataStore.data.map { it[Keys.SELECTED_PROVIDER_ID] ?: "gemini" }
    val grantedModelFolderUris: Flow<Set<String>> = dataStore.data.map { it[Keys.GRANTED_MODEL_FOLDER_URIS] ?: emptySet() }

    /** Files explicitly registered on desktop. */
    val desktopModelFiles = dataStore.data.map { it[Keys.DESKTOP_MODEL_FILES].orEmpty() }

    /** Selected on-device model ID, independent of remote provider selections. */
    val desktopModelId = dataStore.data.map { it[Keys.DESKTOP_MODEL_ID] }

    /** Backend preference and speculative decoding setting. */
    val localInferenceOptions = dataStore.data.map { preferences ->
        LocalInferenceOptions(
            backend = LocalBackend.entries.firstOrNull { it.name == preferences[Keys.LOCAL_BACKEND] }
                ?: LocalBackend.AUTO,
            speculativeDecoding = preferences[Keys.LOCAL_SPECULATIVE_DECODING] ?: false
        )
    }

    /** Restores the icon selected in Appearance settings. */
    val appIcon = dataStore.data.map { preferences ->
        AppIcon.entries.firstOrNull { it.name == preferences[Keys.APP_ICON] } ?: AppIcon.ORIGINAL
    }

    val modelDrivenAvatarActions: Flow<Boolean> = dataStore.data.map { it[Keys.MODEL_DRIVEN_ACTIONS] ?: false }

    val avatarArtStyle: Flow<AvatarArtStyle> = dataStore.data.map {
        AvatarArtStyle.fromPreference(it[Keys.AVATAR_ART_STYLE])
    }

    // Appearance Settings
    val themeMode: Flow<ThemeMode> = dataStore.data.map { pref ->
        ThemeMode.entries.find { it.name == pref[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM
    }
    val themeType: Flow<AppThemeType> = dataStore.data.map { pref ->
        AppThemeType.entries.find { it.name == pref[Keys.THEME_TYPE] } ?: AppThemeType.DEFAULT
    }
    val useDynamicColor: Flow<Boolean> = dataStore.data.map { it[Keys.USE_DYNAMIC_COLOR] ?: false }
    val buttonDisplayStyle: Flow<ButtonDisplayStyle> = dataStore.data.map { pref ->
        ButtonDisplayStyle.entries.find { it.name == pref[Keys.BUTTON_DISPLAY_STYLE] } ?: ButtonDisplayStyle.ICON_ONLY
    }
    val useMatureMarkdown: Flow<Boolean> = dataStore.data.map { it[Keys.USE_MATURE_MARKDOWN] ?: false }
    val modelConfigsJson: Flow<String?> = dataStore.data.map { it[Keys.MODEL_CONFIGS_JSON] }

    // UI Control Appearance Settings
    val controlAppearanceConfig: Flow<ControlAppearanceConfig> = dataStore.data.map { pref ->
        ControlAppearanceConfig(
            breadcrumbSeparator = BreadcrumbSeparator.entries.find { it.name == pref[Keys.BREADCRUMB_SEPARATOR] } ?: BreadcrumbSeparator.CHEVRON,
            breadcrumbMaxSegments = BreadcrumbMaxSegments.entries.find { it.name == pref[Keys.BREADCRUMB_MAX_SEGMENTS] } ?: BreadcrumbMaxSegments.UNLIMITED,
            breadcrumbRootLabel = BreadcrumbRootLabel.entries.find { it.name == pref[Keys.BREADCRUMB_ROOT_LABEL] } ?: BreadcrumbRootLabel.ROOT,
            fileItemDescriptionMode = FileItemDescriptionMode.entries.find { it.name == pref[Keys.FILE_ITEM_DESCRIPTION_MODE] } ?: FileItemDescriptionMode.CONCISE,
            fileItemIconStyle = FileItemIconStyle.entries.find { it.name == pref[Keys.FILE_ITEM_ICON_STYLE] } ?: FileItemIconStyle.DEFAULT,
            fileItemShowDetails = pref[Keys.FILE_ITEM_SHOW_DETAILS] ?: true,
            hiddenFilterMode = HiddenFilterMode.entries.find { it.name == pref[Keys.HIDDEN_FILTER_MODE] } ?: HiddenFilterMode.SHOW_ALL
        )
    }

    // Save Methods
    suspend fun saveGeminiApiKey(key: String) = dataStore.edit { it[Keys.GEMINI_API_KEY] = key }
    suspend fun saveOpenAiApiKey(key: String) = dataStore.edit { it[Keys.OPENAI_API_KEY] = key }
    suspend fun saveCustomProviderUrl(url: String) = dataStore.edit { it[Keys.CUSTOM_PROVIDER_URL] = url }
    suspend fun saveCustomProviderApiKey(key: String) = dataStore.edit { it[Keys.CUSTOM_PROVIDER_API_KEY] = key }
    suspend fun saveLocalApiKey(key: String) = dataStore.edit { it[Keys.LOCAL_API_KEY] = key }

    /** Persists the imported file and makes it the selected model in one transaction. */
    suspend fun saveDesktopModelFile(path: String) = dataStore.edit {
        it[Keys.DESKTOP_MODEL_FILES] = it[Keys.DESKTOP_MODEL_FILES].orEmpty() + path
        it[Keys.DESKTOP_MODEL_ID] = path
    }

    /** Updates the desktop on-device model selection. */
    suspend fun saveDesktopModelId(id: String?) = dataStore.edit {
        if (id == null) it.remove(Keys.DESKTOP_MODEL_ID) else it[Keys.DESKTOP_MODEL_ID] = id
    }

    /** Drops the file registration and clears the selection if it referred to the same file. */
    suspend fun removeDesktopModelFile(id: String) = dataStore.edit {
        it[Keys.DESKTOP_MODEL_FILES] = it[Keys.DESKTOP_MODEL_FILES].orEmpty() - id
        if (it[Keys.DESKTOP_MODEL_ID] == id) it.remove(Keys.DESKTOP_MODEL_ID)
    }

    /** Updates the preferred local backend. */
    suspend fun saveLocalBackend(backend: LocalBackend) = dataStore.edit {
        it[Keys.LOCAL_BACKEND] = backend.name
    }

    /** Updates the speculative decoding preference. */
    suspend fun saveLocalSpeculativeDecoding(enabled: Boolean) = dataStore.edit {
        it[Keys.LOCAL_SPECULATIVE_DECODING] = enabled
    }

    suspend fun saveSelectedModel(model: String) = dataStore.edit { it[Keys.SELECTED_MODEL] = model }
    suspend fun saveLocalLlmAddress(address: String) = dataStore.edit { it[Keys.LOCAL_LLM_ADDRESS] = address }
    suspend fun saveSelectedProviderId(id: String) = dataStore.edit { it[Keys.SELECTED_PROVIDER_ID] = id }

    suspend fun addGrantedModelFolderUri(uri: String) = dataStore.edit { pref ->
        val current = pref[Keys.GRANTED_MODEL_FOLDER_URIS] ?: emptySet()
        pref[Keys.GRANTED_MODEL_FOLDER_URIS] = current + uri
    }

    suspend fun removeGrantedModelFolderUri(uri: String) = dataStore.edit { pref ->
        val current = pref[Keys.GRANTED_MODEL_FOLDER_URIS] ?: emptySet()
        pref[Keys.GRANTED_MODEL_FOLDER_URIS] = current - uri
    }

    /** Persists the selected bundled icon. */
    suspend fun saveAppIcon(icon: AppIcon) = dataStore.edit { it[Keys.APP_ICON] = icon.name }
    suspend fun saveModelDrivenAvatarActions(enabled: Boolean) =
        dataStore.edit { it[Keys.MODEL_DRIVEN_ACTIONS] = enabled }

    suspend fun saveAvatarArtStyle(style: AvatarArtStyle) =
        dataStore.edit { it[Keys.AVATAR_ART_STYLE] = style.preferenceId }

    suspend fun saveThemeMode(mode: ThemeMode) = dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun saveThemeType(type: AppThemeType) = dataStore.edit { it[Keys.THEME_TYPE] = type.name }
    suspend fun saveUseDynamicColor(use: Boolean) = dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = use }
    suspend fun saveButtonDisplayStyle(style: ButtonDisplayStyle) = dataStore.edit { it[Keys.BUTTON_DISPLAY_STYLE] = style.name }
    suspend fun saveUseMatureMarkdown(use: Boolean) = dataStore.edit { it[Keys.USE_MATURE_MARKDOWN] = use }
    suspend fun saveModelConfigsJson(json: String) = dataStore.edit { it[Keys.MODEL_CONFIGS_JSON] = json }

    suspend fun saveBreadcrumbSeparator(separator: BreadcrumbSeparator) = dataStore.edit { it[Keys.BREADCRUMB_SEPARATOR] = separator.name }
    suspend fun saveBreadcrumbMaxSegments(maxSegments: BreadcrumbMaxSegments) = dataStore.edit { it[Keys.BREADCRUMB_MAX_SEGMENTS] = maxSegments.name }
    suspend fun saveBreadcrumbRootLabel(label: BreadcrumbRootLabel) = dataStore.edit { it[Keys.BREADCRUMB_ROOT_LABEL] = label.name }
    suspend fun saveFileItemDescriptionMode(mode: FileItemDescriptionMode) = dataStore.edit { it[Keys.FILE_ITEM_DESCRIPTION_MODE] = mode.name }
    suspend fun saveFileItemIconStyle(style: FileItemIconStyle) = dataStore.edit { it[Keys.FILE_ITEM_ICON_STYLE] = style.name }
    suspend fun saveFileItemShowDetails(show: Boolean) = dataStore.edit { it[Keys.FILE_ITEM_SHOW_DETAILS] = show }
    suspend fun saveHiddenFilterMode(mode: HiddenFilterMode) = dataStore.edit { it[Keys.HIDDEN_FILTER_MODE] = mode.name }
}
