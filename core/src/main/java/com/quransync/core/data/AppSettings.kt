package com.quransync.core.data

import android.content.Context

/** Settings shared by the TV and phone apps: offline mode and favorite reciters. */
class AppSettings(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("quransync_settings", Context.MODE_PRIVATE)

    /** When on: no network calls; only downloaded audio and cached text/timings are used. */
    var offlineMode: Boolean
        get() = sp.getBoolean("offline", false)
        set(v) = sp.edit().putBoolean("offline", v).apply()

    var favoriteReciters: Set<Int>
        get() {
            val saved = sp.getStringSet("fav_reciters", null)
            if (saved == null) {
                // Pre-seed world-renowned favorites: Mishary Rashid Alafasy (118) and Abdul Basit (1)
                val defaults = setOf(118, 1)
                sp.edit().putStringSet("fav_reciters", defaults.map { it.toString() }.toSet()).apply()
                return defaults
            }
            return saved.mapNotNull { it.toIntOrNull() }.toSet()
        }
        set(v) = sp.edit().putStringSet("fav_reciters", v.map { it.toString() }.toSet()).apply()

    fun isFavorite(reciterId: Int): Boolean = reciterId in favoriteReciters

    /** Returns true when the reciter is a favorite after the call. */
    fun toggleFavorite(reciterId: Int): Boolean {
        val s = favoriteReciters.toMutableSet()
        val added = if (s.contains(reciterId)) {
            s.remove(reciterId)
            false
        } else {
            s.add(reciterId)
            true
        }
        favoriteReciters = s
        return added
    }

    /** Arabic font size in SP (e.g. 36, 44, 54, 64) */
    var arabicFontSize: Int
        get() = sp.getInt("arabic_font_size", 44)
        set(v) = sp.edit().putInt("arabic_font_size", v).apply()

    /** Whether to show English/Urdu translation below Arabic verses */
    var showTranslation: Boolean
        get() = sp.getBoolean("show_translation", true)
        set(v) = sp.edit().putBoolean("show_translation", v).apply()

    /** Translation resource ID on Quran.com v4: "20" (Saheeh Intl), "54" (Maulana Muhammad Junagarhi - Salafi Urdu), "203" (Al-Hilali & Khan) */
    var translationId: String
        get() = sp.getString("translation_id", "20") ?: "20"
        set(v) = sp.edit().putString("translation_id", v).apply()

    /** Tafsir resource ID on Quran.com v4: "169" (Ibn Kathir EN), "160" (Ibn Kathir UR), "16" (Muyassar AR), "91" (Al-Sa'di AR) */
    var tafsirId: String
        get() = sp.getString("tafsir_id", "169") ?: "169"
        set(v) = sp.edit().putString("tafsir_id", v).apply()

    /** Last viewed Madinah Mushaf 1441H page (1..604) */
    var lastMushafPage: Int
        get() = sp.getInt("last_mushaf_page", 1).coerceIn(1, 604)
        set(v) = sp.edit().putInt("last_mushaf_page", v.coerceIn(1, 604)).apply()

    /** Reading View (Mushaf-only Arabic without translation) vs Translation View (Quran.com Next.js style) */
    var readingModeMushafOnly: Boolean
        get() = sp.getBoolean("reading_mode_mushaf", false)
        set(v) = sp.edit().putBoolean("reading_mode_mushaf", v).apply()

    /** Whether to show English translation on fullscreen ayah overlay (default false for pure Arabic Mushaf) */
    var showTranslationInFullscreen: Boolean
        get() = sp.getBoolean("show_translation_fullscreen", false)
        set(v) = sp.edit().putBoolean("show_translation_fullscreen", v).apply()

    /** Translation font size in SP */
    var translationFontSize: Int
        get() = sp.getInt("translation_font_size", 20)
        set(v) = sp.edit().putInt("translation_font_size", v).apply()

    /** Whether to open player directly in full screen mode */
    var fullScreenDefault: Boolean
        get() = sp.getBoolean("fullscreen_default", false)
        set(v) = sp.edit().putBoolean("fullscreen_default", v).apply()

    /** Auto-scroll to active ayah */
    var autoScroll: Boolean
        get() = sp.getBoolean("auto_scroll", true)
        set(v) = sp.edit().putBoolean("auto_scroll", v).apply()

    /** Auto-play next surah when current one finishes */
    var autoPlayNextSurah: Boolean
        get() = sp.getBoolean("auto_play_next", true)
        set(v) = sp.edit().putBoolean("auto_play_next", v).apply()

    /** Default repeat mode: "OFF", "AYAH", "SURAH" */
    var defaultRepeatMode: String
        get() = sp.getString("default_repeat", "OFF") ?: "OFF"
        set(v) = sp.edit().putString("default_repeat", v).apply()

    /** Background Theme: SOLID_COLOR, KAABA_NIGHT, MADINAH_DOME, MUSHAF_MANUSCRIPT, etc. */
    var backgroundTheme: String
        get() = sp.getString("bg_theme", "SOLID_COLOR") ?: "SOLID_COLOR"
        set(v) = sp.edit().putString("bg_theme", v).apply()

    /** App-wide UI Color Theme: EMERALD_GOLD, ROYAL_SAPPHIRE, DESERT_AMBER, CELESTIAL_INDIGO, OTTOMAN_TURQUOISE, CLASSIC_PARCHMENT */
    var appTheme: String
        get() = sp.getString("app_theme", "EMERALD_GOLD") ?: "EMERALD_GOLD"
        set(v) = sp.edit().putString("app_theme", v).apply()

    /** Dark mode preference: LIGHT (default clean look), DARK, AMOLED, SYSTEM */
    var darkMode: String
        get() = sp.getString("dark_mode", "LIGHT") ?: "LIGHT"
        set(v) = sp.edit().putString("dark_mode", v).apply()

    /** Custom background image path or URL */
    var customBackgroundImage: String?
        get() = sp.getString("custom_bg_image", null)
        set(v) = sp.edit().putString("custom_bg_image", v).apply()

    /** Scrim overlay percentage: 20, 40, 60 */
    var backgroundScrimPercent: Int
        get() = sp.getInt("bg_scrim_pct", 40)
        set(v) = sp.edit().putInt("bg_scrim_pct", v).apply()

    /** Whether to show Word-by-Word translation breakdown (powered by Quran Foundation API) */
    var showWordByWord: Boolean
        get() = sp.getBoolean("show_word_by_word", false)
        set(v) = sp.edit().putBoolean("show_word_by_word", v).apply()

    /** Whether to render Colored Tajweed rules (Ghunnah, Qalqalah, Ikhfa, Idgham, Madd) */
    var showTajweed: Boolean
        get() = sp.getBoolean("show_tajweed", true)
        set(v) = sp.edit().putBoolean("show_tajweed", v).apply()

    /** Whether to highlight the active word in real time (Karaoke-style word sync) */
    var wordByWordSync: Boolean
        get() = sp.getBoolean("word_by_word_sync", true)
        set(v) = sp.edit().putBoolean("word_by_word_sync", v).apply()

    // ---------------------------------------------------- Car Stereo Settings

    /** Whether to show English/Urdu translation in Car Stereo Mode */
    var carShowTranslation: Boolean
        get() = sp.getBoolean("car_show_translation", true)
        set(v) = sp.edit().putBoolean("car_show_translation", v).apply()

    /** Whether to show ONLY translation in Car Stereo Mode (hide Arabic text) */
    var carOnlyTranslation: Boolean
        get() = sp.getBoolean("car_only_translation", false)
        set(v) = sp.edit().putBoolean("car_only_translation", v).apply()

    /** Optional Car Stereo translation language override ("" = use app default) */
    var carTranslationId: String
        get() = sp.getString("car_translation_id", "") ?: ""
        set(v) = sp.edit().putString("car_translation_id", v).apply()

    /** Whether to render Colored Tajweed in Car Stereo Mode */
    var carShowTajweed: Boolean
        get() = sp.getBoolean("car_show_tajweed", true)
        set(v) = sp.edit().putBoolean("car_show_tajweed", v).apply()

    /** Whether to highlight the active word in Car Stereo Mode (when timestamps exist) */
    var carWordByWordSync: Boolean
        get() = sp.getBoolean("car_word_by_word_sync", true)
        set(v) = sp.edit().putBoolean("car_word_by_word_sync", v).apply()

    /** Arabic text size in sp for Car Stereo Mode (28..64) */
    var carArabicFontSize: Int
        get() = sp.getInt("car_arabic_font_size", 44).coerceIn(28, 64)
        set(v) = sp.edit().putInt("car_arabic_font_size", v.coerceIn(28, 64)).apply()

    /** Keep Car Stereo screen awake while driving */
    var carKeepScreenOn: Boolean
        get() = sp.getBoolean("car_keep_screen_on", true)
        set(v) = sp.edit().putBoolean("car_keep_screen_on", v).apply()

    /** Quran script & typography: MADINAH_1441, MUSHAF_UTHMANI, INDO_PAK, AMIRI_NASKH, SYSTEM_SERIF, SYSTEM_CLEAN */
    var quranScriptFont: String
        get() = sp.getString("quran_script_font", "MADINAH_1441") ?: "MADINAH_1441"
        set(v) = sp.edit().putString("quran_script_font", v).apply()

    // ---------------------------------------------------- API Source Management

    /** Enable Quran Foundation official API (OAuth2) */
    var apiQuranFoundationEnabled: Boolean
        get() = sp.getBoolean("api_qf_enabled", true)
        set(v) = sp.edit().putBoolean("api_qf_enabled", v).apply()

    /** Enable Quran.com Public API v4 fallback */
    var apiQuranComEnabled: Boolean
        get() = sp.getBoolean("api_quran_com_enabled", true)
        set(v) = sp.edit().putBoolean("api_quran_com_enabled", v).apply()

    /** Enable MP3Quran.net Audio API */
    var apiMp3QuranEnabled: Boolean
        get() = sp.getBoolean("api_mp3quran_enabled", true)
        set(v) = sp.edit().putBoolean("api_mp3quran_enabled", v).apply()

    /** Enable Zekr Online Timings Fallback API */
    var apiZekrEnabled: Boolean
        get() = sp.getBoolean("api_zekr_enabled", true)
        set(v) = sp.edit().putBoolean("api_zekr_enabled", v).apply()

    /** Enable Way2Quran Public API v1 (1,300+ reciters) */
    var apiWay2QuranEnabled: Boolean
        get() = sp.getBoolean("api_way2quran_enabled", true)
        set(v) = sp.edit().putBoolean("api_way2quran_enabled", v).apply()

    /** Background play only voice (Audio-Only Battery Saver mode) */
    var batterySaverAudioOnly: Boolean
        get() = sp.getBoolean("battery_saver_audio_only", false)
        set(v) = sp.edit().putBoolean("battery_saver_audio_only", v).apply()

    // ---------------------------------------------------- Playback & Device State

    /** Active selected Moshaf ID (default: 123 - Mishary Alafasy Hafs) */
    var activeMoshafId: Int
        get() = sp.getInt("active_moshaf_id", 123)
        set(v) = sp.edit().putInt("active_moshaf_id", v).apply()

    /** Active selected Reciter ID */
    var activeReciterId: Int
        get() = sp.getInt("active_reciter_id", 118)
        set(v) = sp.edit().putInt("active_reciter_id", v).apply()

    /** Last played Surah number (1-114) */
    var activeSurah: Int
        get() = sp.getInt("active_surah", 1)
        set(v) = sp.edit().putInt("active_surah", v).apply()

    /** Last played Ayah number */
    var activeAyah: Int
        get() = sp.getInt("active_ayah", 1)
        set(v) = sp.edit().putInt("active_ayah", v).apply()

    /** Playback speed (0.75x, 1.0x, 1.25x, 1.5x) */
    var playbackSpeed: Float
        get() = sp.getFloat("playback_speed", 1.0f)
        set(v) = sp.edit().putFloat("playback_speed", v).apply()

    /** Car stereo mode manual override / preference */
    var carModeManual: Boolean
        get() = sp.getBoolean("car_mode_manual", false)
        set(v) = sp.edit().putBoolean("car_mode_manual", v).apply()

    /** Tablet split/two-pane view preference */
    var tabletSplitView: Boolean
        get() = sp.getBoolean("tablet_split_view", true)
        set(v) = sp.edit().putBoolean("tablet_split_view", v).apply()
}
