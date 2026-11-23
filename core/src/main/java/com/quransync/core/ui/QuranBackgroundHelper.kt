package com.quransync.core.ui

import androidx.annotation.DrawableRes
import com.quransync.core.R

enum class QuranBackgroundTheme(
    val key: String,
    val displayName: String,
    val subtitle: String,
    @DrawableRes val drawableRes: Int?,
    val isLight: Boolean,
    val textColorPrimary: Int,
    val textColorSecondary: Int,
    val accentColor: Int
) {
    KAABA_NIGHT(
        key = "KAABA_NIGHT",
        displayName = "🕋 Holy Kaaba Night (Makkah)",
        subtitle = "Deep midnight atmosphere, golden Kiswah belt and twinkling stars",
        drawableRes = R.drawable.bg_img_kaaba_night,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0D0D0.toInt(),
        accentColor = 0xFFFFD700.toInt()
    ),
    MADINAH_DOME(
        key = "MADINAH_DOME",
        displayName = "🕌 Serene Madinah Green Dome",
        subtitle = "Deep emerald dusk, iconic Green Dome with crescent spire",
        drawableRes = R.drawable.bg_img_madinah_dome,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0D0D0.toInt(),
        accentColor = 0xFFFFD700.toInt()
    ),
    MUSHAF_MANUSCRIPT(
        key = "MUSHAF_MANUSCRIPT",
        displayName = "📜 Antique Illuminated Mushaf",
        subtitle = "Warm antique ivory parchment with Mamluk & Ottoman gilded borders",
        drawableRes = R.drawable.bg_img_mushaf_manuscript,
        isLight = true,
        textColorPrimary = 0xFF1A1A1A.toInt(),
        textColorSecondary = 0xFF2D3E35.toInt(),
        accentColor = 0xFF1B4D44.toInt()
    ),
    ALQUDS_TWILIGHT(
        key = "ALQUDS_TWILIGHT",
        displayName = "🌙 Al-Quds Twilight Dome",
        subtitle = "Twilight sapphire blue, Golden Octagonal Dome and arched colonnades",
        drawableRes = R.drawable.bg_img_alquds_twilight,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0D8E8.toInt(),
        accentColor = 0xFFFFD700.toInt()
    ),
    ISLAMIC_GEOMETRIC(
        key = "ISLAMIC_GEOMETRIC",
        displayName = "💠 Celestial Arabesque Geometry",
        subtitle = "Midnight teal/navy, 8-pointed Islamic stars and geometric lattice",
        drawableRes = R.drawable.bg_img_islamic_geometric,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0E0DC.toInt(),
        accentColor = 0xFFFFD700.toInt()
    ),
    CELESTIAL_DUSK(
        key = "CELESTIAL_DUSK",
        displayName = "🌌 Celestial Night Sky & Stars",
        subtitle = "Cosmic midnight sky, constellation linework and crescent moon",
        drawableRes = R.drawable.bg_img_celestial_dusk,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0D4E0.toInt(),
        accentColor = 0xFFFFD700.toInt()
    ),
    AMOLED_DARK(
        key = "DARK_EMERALD",
        displayName = "🌑 AMOLED Minimal Dark",
        subtitle = "High-contrast pure black background for car head units",
        drawableRes = null,
        isLight = false,
        textColorPrimary = 0xFFFFFFFF.toInt(),
        textColorSecondary = 0xFFD0D0D0.toInt(),
        accentColor = 0xFFFFD700.toInt()
    );

    companion object {
        fun fromKey(key: String): QuranBackgroundTheme {
            val upper = key.uppercase()
            return when {
                upper.contains("MUSHAF") || upper.contains("PARCHMENT") || upper.contains("MANUSCRIPT") -> MUSHAF_MANUSCRIPT
                upper.contains("MADINAH") || upper.contains("DOME_GREEN") -> MADINAH_DOME
                upper.contains("ALQUDS") || upper.contains("JERUSALEM") || upper.contains("TWILIGHT") -> ALQUDS_TWILIGHT
                upper.contains("GEOMETRIC") || upper.contains("ARABESQUE") || upper.contains("GIRIH") -> ISLAMIC_GEOMETRIC
                upper.contains("CELESTIAL") || upper.contains("DUSK") || upper.contains("STARS") -> CELESTIAL_DUSK
                upper.contains("KAABA") || upper.contains("MAKKAH") -> KAABA_NIGHT
                upper.contains("AMOLED") || upper.contains("DARK_EMERALD") -> AMOLED_DARK
                else -> values().firstOrNull { it.key.equals(key, ignoreCase = true) } ?: KAABA_NIGHT
            }
        }
    }
}

object QuranBackgroundHelper {
    val allThemes: List<QuranBackgroundTheme> = listOf(
        QuranBackgroundTheme.KAABA_NIGHT,
        QuranBackgroundTheme.MADINAH_DOME,
        QuranBackgroundTheme.MUSHAF_MANUSCRIPT,
        QuranBackgroundTheme.ALQUDS_TWILIGHT,
        QuranBackgroundTheme.ISLAMIC_GEOMETRIC,
        QuranBackgroundTheme.CELESTIAL_DUSK,
        QuranBackgroundTheme.AMOLED_DARK
    )

    fun getTheme(key: String): QuranBackgroundTheme = QuranBackgroundTheme.fromKey(key)

    fun getNextTheme(currentKey: String): QuranBackgroundTheme {
        val current = getTheme(currentKey)
        val idx = allThemes.indexOf(current)
        val nextIdx = if (idx >= 0) (idx + 1) % allThemes.size else 0
        return allThemes[nextIdx]
    }
}
