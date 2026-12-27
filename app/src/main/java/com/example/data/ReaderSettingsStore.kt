package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.luminaPrefs by preferencesDataStore(name = "lumina_settings")

enum class ReadingMode(val id: String, val label: String) {
    CONTINUOUS_SCROLL("scroll", "Scroll"),
    PAGINATED_SLIDE("slide", "Slide"),
    PAGINATED_FADE("fade", "Fade"),
    PAGINATED_CURL("curl", "Curl"),
    PAGINATED_INSTANT("instant", "Instant");

    companion object {
        fun fromId(id: String): ReadingMode = entries.firstOrNull { it.id == id } ?: CONTINUOUS_SCROLL
    }
}

enum class ReadingProfile(val id: String, val label: String) {
    DAY("day", "Day"),
    COMMUTE("commute", "Commute"),
    BEDTIME("bedtime", "Bedtime"),
    CUSTOM("custom", "Custom");

    companion object {
        fun fromId(id: String): ReadingProfile = entries.firstOrNull { it.id == id } ?: CUSTOM
    }
}

enum class AmbientSoundType(val id: String, val label: String) {
    NONE("none", "Off"),
    RAIN("rain", "Rain"),
    FIREPLACE("fireplace", "Fireplace"),
    CAFE("cafe", "Café");

    companion object {
        fun fromId(id: String): AmbientSoundType = entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class ReaderSettings(
    val appAppearance: String = "dark", // "dark", "grey", "light"
    val themeId: String = "obsidian",
    val fontId: String = "literata",
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.55f,
    val horizontalMarginDp: Int = 22,
    val readingMode: ReadingMode = ReadingMode.CONTINUOUS_SCROLL,
    val profile: ReadingProfile = ReadingProfile.CUSTOM,
    val bionicReading: Boolean = false,
    val colorCodeDialogue: Boolean = true,
    val justifyText: Boolean = false,
    val webNovelSpacing: Boolean = true,
    val dualPageLandscape: Boolean = true,
    val warmDimFilter: Float = 0f, // 0f..0.65f extra dimming + amber tint
    val ttsSpeed: Float = 1.0f,
    val ttsPitch: Float = 1.0f,
    val ttsDialogueVoiceShift: Boolean = true,
    val ttsAutoSkipClutter: Boolean = true,
    val ttsAutoRewindSeconds: Int = 4,
    val ttsDensitySpeedAdjust: Boolean = true,
    val ttsGlowEnabled: Boolean = true,
    val ttsDimScreenLock: Boolean = false,
    val volumeKeysAction: String = "page", // "page" or "sentence" or "off"
    val ambientSound: AmbientSoundType = AmbientSoundType.NONE,
    val ambientVolume: Float = 0.25f,
    val autoScrollSpeed: Float = 0f, // 0 = off, 1..5
    val dailyGoalMinutes: Int = 30,
    val personalWpm: Int = 240,
    val targetTranslationLang: String = "Spanish",
    val showDualTranslationInline: Boolean = true,
    val shelfPin: String = "1234",
    val webDavUrl: String = "",
    val webDavUser: String = "",
    val webDavPass: String = "",
    val browserAdBlock: Boolean = true,
    val browserBlockImages: Boolean = false,
    val browserDesktopUa: Boolean = false,
    val browserUserscripts: Boolean = true,
    val aiProvider: String = "openai",
    val aiApiKey: String = "",
    val aiModel: String = "gpt-4o-mini",
    val aiBaseUrl: String = "https://api.openai.com/v1/chat/completions",
    val appLockEnabled: Boolean = false,
    val appLockBiometricsEnabled: Boolean = true,
    val appLockPasswordHash: String = "",
    val appLockSalt: String = "",
    val hasSeenOnboarding: Boolean = false,
    val gesturesEnabled: Boolean = true,
    val infiniteChapterScroll: Boolean = true,
    val ttsAutoNextChapter: Boolean = true,
    val scrapeNoDelay: Boolean = false,
    val scrapeRandomDelay: Boolean = true,
    val scrapeMinDelayMs: Int = 400,
    val scrapeMaxDelayMs: Int = 1400,
    val scrapeInBackground: Boolean = true,
    val libraryScanFolders: String = "", // newline-separated SAF tree URIs
    val recentSearches: String = "", // newline-separated recent search queries
    val flagSecureEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val rtlReading: Boolean = false,
    val rsvpWpm: Int = 320,
    val bookMetaJson: String = "", // lightweight JSON map: bookId -> {status,rating,note}
    val resourceMode: String = "auto", // "auto", "eco", "boost"
)

class ReaderSettingsStore(private val context: Context) {
    private object Keys {
        val APP_APPEARANCE = stringPreferencesKey("app_appearance")
        val THEME_ID = stringPreferencesKey("theme_id")
        val FONT_ID = stringPreferencesKey("font_id")
        val FONT_SIZE = floatPreferencesKey("font_size")
        val LINE_HEIGHT = floatPreferencesKey("line_height")
        val MARGIN_DP = intPreferencesKey("margin_dp")
        val READING_MODE = stringPreferencesKey("reading_mode")
        val PROFILE = stringPreferencesKey("profile")
        val BIONIC = booleanPreferencesKey("bionic")
        val DIALOGUE_COLOR = booleanPreferencesKey("dialogue_color")
        val JUSTIFY = booleanPreferencesKey("justify")
        val WEB_NOVEL_SPACING = booleanPreferencesKey("web_novel_spacing")
        val DUAL_LANDSCAPE = booleanPreferencesKey("dual_landscape")
        val WARM_DIM = floatPreferencesKey("warm_dim")
        val TTS_SPEED = floatPreferencesKey("tts_speed")
        val TTS_PITCH = floatPreferencesKey("tts_pitch")
        val TTS_DIALOGUE_SHIFT = booleanPreferencesKey("tts_dialogue_shift")
        val TTS_SKIP_CLUTTER = booleanPreferencesKey("tts_skip_clutter")
        val TTS_REWIND = intPreferencesKey("tts_rewind")
        val TTS_DENSITY = booleanPreferencesKey("tts_density")
        val TTS_GLOW = booleanPreferencesKey("tts_glow")
        val TTS_DIM_LOCK = booleanPreferencesKey("tts_dim_lock")
        val VOLUME_ACTION = stringPreferencesKey("volume_action")
        val AMBIENT_SOUND = stringPreferencesKey("ambient_sound")
        val AMBIENT_VOLUME = floatPreferencesKey("ambient_volume")
        val AUTO_SCROLL = floatPreferencesKey("auto_scroll")
        val DAILY_GOAL = intPreferencesKey("daily_goal")
        val WPM = intPreferencesKey("personal_wpm")
        val TRANS_LANG = stringPreferencesKey("trans_lang")
        val INLINE_TRANS = booleanPreferencesKey("inline_trans")
        val SHELF_PIN = stringPreferencesKey("shelf_pin")
        val WEBDAV_URL = stringPreferencesKey("webdav_url")
        val WEBDAV_USER = stringPreferencesKey("webdav_user")
        val WEBDAV_PASS = stringPreferencesKey("webdav_pass")
        val BROWSER_ADBLOCK = booleanPreferencesKey("browser_adblock")
        val BROWSER_BLOCK_IMG = booleanPreferencesKey("browser_block_img")
        val BROWSER_DESKTOP_UA = booleanPreferencesKey("browser_desktop_ua")
        val BROWSER_USERSCRIPTS = booleanPreferencesKey("browser_userscripts")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_BIOMETRICS = booleanPreferencesKey("app_lock_biometrics")
        val APP_LOCK_HASH = stringPreferencesKey("app_lock_hash")
        val APP_LOCK_SALT = stringPreferencesKey("app_lock_salt")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val INFINITE_CHAPTER_SCROLL = booleanPreferencesKey("infinite_chapter_scroll")
        val TTS_AUTO_NEXT_CHAPTER = booleanPreferencesKey("tts_auto_next_chapter")
        val SCRAPE_NO_DELAY = booleanPreferencesKey("scrape_no_delay")
        val SCRAPE_RANDOM_DELAY = booleanPreferencesKey("scrape_random_delay")
        val SCRAPE_MIN_DELAY_MS = intPreferencesKey("scrape_min_delay_ms")
        val SCRAPE_MAX_DELAY_MS = intPreferencesKey("scrape_max_delay_ms")
        val SCRAPE_IN_BACKGROUND = booleanPreferencesKey("scrape_in_background")
        val LIBRARY_SCAN_FOLDERS = stringPreferencesKey("library_scan_folders")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        val FLAG_SECURE = booleanPreferencesKey("flag_secure")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val RTL_READING = booleanPreferencesKey("rtl_reading")
        val RSVP_WPM = intPreferencesKey("rsvp_wpm")
        val BOOK_META_JSON = stringPreferencesKey("book_meta_json")
        val RESOURCE_MODE = stringPreferencesKey("resource_mode")
    }

    val settingsFlow: Flow<ReaderSettings> = context.luminaPrefs.data.map { p ->
            val rawWebDavPass = p[Keys.WEBDAV_PASS].orEmpty()
            val rawAiApiKey = p[Keys.AI_API_KEY].orEmpty()
            ReaderSettings(
            appAppearance = p[Keys.APP_APPEARANCE] ?: "dark",
            themeId = p[Keys.THEME_ID] ?: "obsidian",
            fontId = p[Keys.FONT_ID] ?: "literata",
            fontSizeSp = p[Keys.FONT_SIZE] ?: 18f,
            lineHeightMultiplier = p[Keys.LINE_HEIGHT] ?: 1.55f,
            horizontalMarginDp = p[Keys.MARGIN_DP] ?: 22,
            readingMode = ReadingMode.fromId(p[Keys.READING_MODE] ?: "scroll"),
            profile = ReadingProfile.fromId(p[Keys.PROFILE] ?: "custom"),
            bionicReading = p[Keys.BIONIC] ?: false,
            colorCodeDialogue = p[Keys.DIALOGUE_COLOR] ?: true,
            justifyText = p[Keys.JUSTIFY] ?: false,
            webNovelSpacing = p[Keys.WEB_NOVEL_SPACING] ?: true,
            dualPageLandscape = p[Keys.DUAL_LANDSCAPE] ?: true,
            warmDimFilter = p[Keys.WARM_DIM] ?: 0f,
            ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
            ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
            ttsDialogueVoiceShift = p[Keys.TTS_DIALOGUE_SHIFT] ?: true,
            ttsAutoSkipClutter = p[Keys.TTS_SKIP_CLUTTER] ?: true,
            ttsAutoRewindSeconds = p[Keys.TTS_REWIND] ?: 4,
            ttsDensitySpeedAdjust = p[Keys.TTS_DENSITY] ?: true,
            ttsGlowEnabled = p[Keys.TTS_GLOW] ?: true,
            ttsDimScreenLock = p[Keys.TTS_DIM_LOCK] ?: false,
            volumeKeysAction = p[Keys.VOLUME_ACTION] ?: "page",
            ambientSound = AmbientSoundType.fromId(p[Keys.AMBIENT_SOUND] ?: "none"),
            ambientVolume = p[Keys.AMBIENT_VOLUME] ?: 0.25f,
            autoScrollSpeed = p[Keys.AUTO_SCROLL] ?: 0f,
            dailyGoalMinutes = p[Keys.DAILY_GOAL] ?: 30,
            personalWpm = p[Keys.WPM] ?: 240,
            targetTranslationLang = p[Keys.TRANS_LANG] ?: "Spanish",
            showDualTranslationInline = p[Keys.INLINE_TRANS] ?: true,
            shelfPin = p[Keys.SHELF_PIN] ?: "1234",
            webDavUrl = p[Keys.WEBDAV_URL] ?: "",
            webDavUser = p[Keys.WEBDAV_USER] ?: "",
            webDavPass = if (rawWebDavPass.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.decrypt(rawWebDavPass),
            browserAdBlock = p[Keys.BROWSER_ADBLOCK] ?: true,
            browserBlockImages = p[Keys.BROWSER_BLOCK_IMG] ?: false,
            browserDesktopUa = p[Keys.BROWSER_DESKTOP_UA] ?: false,
            browserUserscripts = p[Keys.BROWSER_USERSCRIPTS] ?: true,
            aiProvider = p[Keys.AI_PROVIDER] ?: "gemini",
            aiApiKey = if (rawAiApiKey.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.decrypt(rawAiApiKey),
            aiModel = p[Keys.AI_MODEL] ?: "gemini-2.0-flash",
            aiBaseUrl = p[Keys.AI_BASE_URL] ?: "",
            appLockEnabled = p[Keys.APP_LOCK_ENABLED] ?: false,
            appLockBiometricsEnabled = p[Keys.APP_LOCK_BIOMETRICS] ?: true,
            appLockPasswordHash = p[Keys.APP_LOCK_HASH] ?: "",
            appLockSalt = p[Keys.APP_LOCK_SALT] ?: "",
            hasSeenOnboarding = p[Keys.HAS_SEEN_ONBOARDING] ?: false,
            gesturesEnabled = p[Keys.GESTURES_ENABLED] ?: true,
            infiniteChapterScroll = p[Keys.INFINITE_CHAPTER_SCROLL] ?: true,
            ttsAutoNextChapter = p[Keys.TTS_AUTO_NEXT_CHAPTER] ?: true,
            scrapeNoDelay = p[Keys.SCRAPE_NO_DELAY] ?: false,
            scrapeRandomDelay = p[Keys.SCRAPE_RANDOM_DELAY] ?: true,
            scrapeMinDelayMs = p[Keys.SCRAPE_MIN_DELAY_MS] ?: 400,
            scrapeMaxDelayMs = p[Keys.SCRAPE_MAX_DELAY_MS] ?: 1400,
            scrapeInBackground = p[Keys.SCRAPE_IN_BACKGROUND] ?: true,
            libraryScanFolders = p[Keys.LIBRARY_SCAN_FOLDERS] ?: "",
            recentSearches = p[Keys.RECENT_SEARCHES] ?: "",
            flagSecureEnabled = p[Keys.FLAG_SECURE] ?: false,
            hapticsEnabled = p[Keys.HAPTICS_ENABLED] ?: true,
            rtlReading = p[Keys.RTL_READING] ?: false,
            rsvpWpm = p[Keys.RSVP_WPM] ?: 320,
            bookMetaJson = p[Keys.BOOK_META_JSON] ?: "",
            resourceMode = p[Keys.RESOURCE_MODE] ?: "auto",
        )
    }

    suspend fun update(transform: (ReaderSettings) -> ReaderSettings) {
        context.luminaPrefs.edit { p ->
            val rawWebDavPass = p[Keys.WEBDAV_PASS] ?: ""
            val rawAiApiKey = p[Keys.AI_API_KEY] ?: ""
            val decryptedWebDavPass = if (rawWebDavPass.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.decrypt(rawWebDavPass)
            val decryptedAiApiKey = if (rawAiApiKey.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.decrypt(rawAiApiKey)
            val current = ReaderSettings(
                appAppearance = p[Keys.APP_APPEARANCE] ?: "dark",
                themeId = p[Keys.THEME_ID] ?: "obsidian",
                fontId = p[Keys.FONT_ID] ?: "literata",
                fontSizeSp = p[Keys.FONT_SIZE] ?: 18f,
                lineHeightMultiplier = p[Keys.LINE_HEIGHT] ?: 1.55f,
                horizontalMarginDp = p[Keys.MARGIN_DP] ?: 22,
                readingMode = ReadingMode.fromId(p[Keys.READING_MODE] ?: "scroll"),
                profile = ReadingProfile.fromId(p[Keys.PROFILE] ?: "custom"),
                bionicReading = p[Keys.BIONIC] ?: false,
                colorCodeDialogue = p[Keys.DIALOGUE_COLOR] ?: true,
                justifyText = p[Keys.JUSTIFY] ?: false,
                webNovelSpacing = p[Keys.WEB_NOVEL_SPACING] ?: true,
                dualPageLandscape = p[Keys.DUAL_LANDSCAPE] ?: true,
                warmDimFilter = p[Keys.WARM_DIM] ?: 0f,
                ttsSpeed = p[Keys.TTS_SPEED] ?: 1.0f,
                ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
                ttsDialogueVoiceShift = p[Keys.TTS_DIALOGUE_SHIFT] ?: true,
                ttsAutoSkipClutter = p[Keys.TTS_SKIP_CLUTTER] ?: true,
                ttsAutoRewindSeconds = p[Keys.TTS_REWIND] ?: 4,
                ttsDensitySpeedAdjust = p[Keys.TTS_DENSITY] ?: true,
                ttsGlowEnabled = p[Keys.TTS_GLOW] ?: true,
                ttsDimScreenLock = p[Keys.TTS_DIM_LOCK] ?: false,
                volumeKeysAction = p[Keys.VOLUME_ACTION] ?: "page",
                ambientSound = AmbientSoundType.fromId(p[Keys.AMBIENT_SOUND] ?: "none"),
                ambientVolume = p[Keys.AMBIENT_VOLUME] ?: 0.25f,
                autoScrollSpeed = p[Keys.AUTO_SCROLL] ?: 0f,
                dailyGoalMinutes = p[Keys.DAILY_GOAL] ?: 30,
                personalWpm = p[Keys.WPM] ?: 240,
                targetTranslationLang = p[Keys.TRANS_LANG] ?: "Spanish",
                showDualTranslationInline = p[Keys.INLINE_TRANS] ?: true,
                shelfPin = p[Keys.SHELF_PIN] ?: "1234",
                webDavUrl = p[Keys.WEBDAV_URL] ?: "",
                webDavUser = p[Keys.WEBDAV_USER] ?: "",
                webDavPass = decryptedWebDavPass,
                browserAdBlock = p[Keys.BROWSER_ADBLOCK] ?: true,
                browserBlockImages = p[Keys.BROWSER_BLOCK_IMG] ?: false,
                browserDesktopUa = p[Keys.BROWSER_DESKTOP_UA] ?: false,
                browserUserscripts = p[Keys.BROWSER_USERSCRIPTS] ?: true,
                aiProvider = p[Keys.AI_PROVIDER] ?: "gemini",
                aiApiKey = decryptedAiApiKey,
                aiModel = p[Keys.AI_MODEL] ?: "gemini-2.0-flash",
                aiBaseUrl = p[Keys.AI_BASE_URL] ?: "",
                appLockEnabled = p[Keys.APP_LOCK_ENABLED] ?: false,
                appLockBiometricsEnabled = p[Keys.APP_LOCK_BIOMETRICS] ?: true,
                appLockPasswordHash = p[Keys.APP_LOCK_HASH] ?: "",
                appLockSalt = p[Keys.APP_LOCK_SALT] ?: "",
                hasSeenOnboarding = p[Keys.HAS_SEEN_ONBOARDING] ?: false,
                gesturesEnabled = p[Keys.GESTURES_ENABLED] ?: true,
                infiniteChapterScroll = p[Keys.INFINITE_CHAPTER_SCROLL] ?: true,
                ttsAutoNextChapter = p[Keys.TTS_AUTO_NEXT_CHAPTER] ?: true,
                scrapeNoDelay = p[Keys.SCRAPE_NO_DELAY] ?: false,
                scrapeRandomDelay = p[Keys.SCRAPE_RANDOM_DELAY] ?: true,
                scrapeMinDelayMs = p[Keys.SCRAPE_MIN_DELAY_MS] ?: 400,
                scrapeMaxDelayMs = p[Keys.SCRAPE_MAX_DELAY_MS] ?: 1400,
                scrapeInBackground = p[Keys.SCRAPE_IN_BACKGROUND] ?: true,
                libraryScanFolders = p[Keys.LIBRARY_SCAN_FOLDERS] ?: "",
                recentSearches = p[Keys.RECENT_SEARCHES] ?: "",
                flagSecureEnabled = p[Keys.FLAG_SECURE] ?: false,
                hapticsEnabled = p[Keys.HAPTICS_ENABLED] ?: true,
                rtlReading = p[Keys.RTL_READING] ?: false,
                rsvpWpm = p[Keys.RSVP_WPM] ?: 320,
                bookMetaJson = p[Keys.BOOK_META_JSON] ?: "",
                resourceMode = p[Keys.RESOURCE_MODE] ?: "auto",
            )
            val next = transform(current)
            p[Keys.APP_APPEARANCE] = next.appAppearance
            p[Keys.THEME_ID] = next.themeId
            p[Keys.FONT_ID] = next.fontId
            p[Keys.FONT_SIZE] = next.fontSizeSp
            p[Keys.LINE_HEIGHT] = next.lineHeightMultiplier
            p[Keys.MARGIN_DP] = next.horizontalMarginDp
            p[Keys.READING_MODE] = next.readingMode.id
            p[Keys.PROFILE] = next.profile.id
            p[Keys.BIONIC] = next.bionicReading
            p[Keys.DIALOGUE_COLOR] = next.colorCodeDialogue
            p[Keys.JUSTIFY] = next.justifyText
            p[Keys.WEB_NOVEL_SPACING] = next.webNovelSpacing
            p[Keys.DUAL_LANDSCAPE] = next.dualPageLandscape
            p[Keys.WARM_DIM] = next.warmDimFilter
            p[Keys.TTS_SPEED] = next.ttsSpeed
            p[Keys.TTS_PITCH] = next.ttsPitch
            p[Keys.TTS_DIALOGUE_SHIFT] = next.ttsDialogueVoiceShift
            p[Keys.TTS_SKIP_CLUTTER] = next.ttsAutoSkipClutter
            p[Keys.TTS_REWIND] = next.ttsAutoRewindSeconds
            p[Keys.TTS_DENSITY] = next.ttsDensitySpeedAdjust
            p[Keys.TTS_GLOW] = next.ttsGlowEnabled
            p[Keys.TTS_DIM_LOCK] = next.ttsDimScreenLock
            p[Keys.VOLUME_ACTION] = next.volumeKeysAction
            p[Keys.AMBIENT_SOUND] = next.ambientSound.id
            p[Keys.AMBIENT_VOLUME] = next.ambientVolume
            p[Keys.AUTO_SCROLL] = next.autoScrollSpeed
            p[Keys.DAILY_GOAL] = next.dailyGoalMinutes
            p[Keys.WPM] = next.personalWpm
            p[Keys.TRANS_LANG] = next.targetTranslationLang
            p[Keys.INLINE_TRANS] = next.showDualTranslationInline
            p[Keys.SHELF_PIN] = next.shelfPin
            p[Keys.WEBDAV_URL] = next.webDavUrl
            p[Keys.WEBDAV_USER] = next.webDavUser
            if (next.webDavPass != decryptedWebDavPass) {
                p[Keys.WEBDAV_PASS] = if (next.webDavPass.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.encrypt(next.webDavPass)
            }
            p[Keys.BROWSER_ADBLOCK] = next.browserAdBlock
            p[Keys.BROWSER_BLOCK_IMG] = next.browserBlockImages
            p[Keys.BROWSER_DESKTOP_UA] = next.browserDesktopUa
            p[Keys.BROWSER_USERSCRIPTS] = next.browserUserscripts
            p[Keys.AI_PROVIDER] = next.aiProvider
            if (next.aiApiKey != decryptedAiApiKey) {
                p[Keys.AI_API_KEY] = if (next.aiApiKey.isEmpty()) "" else com.example.ui.security.SecureCredentialStore.encrypt(next.aiApiKey)
            }
            p[Keys.AI_MODEL] = next.aiModel
            p[Keys.AI_BASE_URL] = next.aiBaseUrl
            p[Keys.APP_LOCK_ENABLED] = next.appLockEnabled
            p[Keys.APP_LOCK_BIOMETRICS] = next.appLockBiometricsEnabled
            p[Keys.APP_LOCK_HASH] = next.appLockPasswordHash
            p[Keys.APP_LOCK_SALT] = next.appLockSalt
            p[Keys.HAS_SEEN_ONBOARDING] = next.hasSeenOnboarding
            p[Keys.GESTURES_ENABLED] = next.gesturesEnabled
            p[Keys.INFINITE_CHAPTER_SCROLL] = next.infiniteChapterScroll
            p[Keys.TTS_AUTO_NEXT_CHAPTER] = next.ttsAutoNextChapter
            p[Keys.SCRAPE_NO_DELAY] = next.scrapeNoDelay
            p[Keys.SCRAPE_RANDOM_DELAY] = next.scrapeRandomDelay
            p[Keys.SCRAPE_MIN_DELAY_MS] = next.scrapeMinDelayMs.coerceIn(0, 5000)
            p[Keys.SCRAPE_MAX_DELAY_MS] = next.scrapeMaxDelayMs.coerceIn(next.scrapeMinDelayMs.coerceIn(0, 5000), 10000)
            p[Keys.SCRAPE_IN_BACKGROUND] = next.scrapeInBackground
            p[Keys.LIBRARY_SCAN_FOLDERS] = next.libraryScanFolders
            p[Keys.RECENT_SEARCHES] = next.recentSearches
            p[Keys.FLAG_SECURE] = next.flagSecureEnabled
            p[Keys.HAPTICS_ENABLED] = next.hapticsEnabled
            p[Keys.RTL_READING] = next.rtlReading
            p[Keys.RSVP_WPM] = next.rsvpWpm.coerceIn(120, 900)
            p[Keys.BOOK_META_JSON] = next.bookMetaJson
            p[Keys.RESOURCE_MODE] = next.resourceMode
        }
    }

    fun applyProfile(settings: ReaderSettings, profile: ReadingProfile): ReaderSettings =
        when (profile) {
            ReadingProfile.DAY -> settings.copy(
                profile = ReadingProfile.DAY,
                themeId = "daylight",
                fontId = "literata",
                fontSizeSp = 17f,
                warmDimFilter = 0f,
                readingMode = ReadingMode.PAGINATED_SLIDE,
                ambientSound = AmbientSoundType.NONE
            )
            ReadingProfile.COMMUTE -> settings.copy(
                profile = ReadingProfile.COMMUTE,
                themeId = "eink",
                fontId = "atkinson",
                fontSizeSp = 20f,
                warmDimFilter = 0.05f,
                ttsSpeed = 1.25f,
                ttsDialogueVoiceShift = true,
                readingMode = ReadingMode.CONTINUOUS_SCROLL,
                volumeKeysAction = "sentence"
            )
            ReadingProfile.BEDTIME -> settings.copy(
                profile = ReadingProfile.BEDTIME,
                themeId = "oled",
                fontId = "merriweather",
                fontSizeSp = 18.5f,
                warmDimFilter = 0.35f,
                ttsSpeed = 0.92f,
                ttsDimScreenLock = true,
                ambientSound = AmbientSoundType.RAIN,
                ambientVolume = 0.2f
            )
            ReadingProfile.CUSTOM -> settings.copy(profile = ReadingProfile.CUSTOM)
        }
}
