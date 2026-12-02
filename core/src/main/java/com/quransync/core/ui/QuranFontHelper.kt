package com.quransync.core.ui

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.quransync.core.R

enum class QuranScriptFont(val key: String, val displayName: String, val scriptDescription: String) {
    MADINAH_1441("MADINAH_1441", "Madinah Mushaf 1441H (KFGQPC v22)", "Official 1441 AH King Fahd Complex Uthmanic Hafs"),
    MUSHAF_UTHMANI("MUSHAF_UTHMANI", "Madinah Mushaf (Uthmani Hafs)", "Classic King Fahd Complex typography"),
    INDO_PAK("INDO_PAK", "Indo-Pak / Nastaliq Script", "South Asian Nastaliq Quranic typography"),
    AMIRI_NASKH("AMIRI_NASKH", "Amiri Naskh Quranic", "Classical Arabic typography with clear diacritics"),
    SYSTEM_SERIF("SYSTEM_SERIF", "Traditional Arabic Serif", "Elegant serif Arabic script"),
    SYSTEM_CLEAN("SYSTEM_CLEAN", "Modern Clean Arabic", "High legibility sans-serif script");

    companion object {
        fun fromKey(key: String): QuranScriptFont =
            values().firstOrNull { it.key.equals(key, ignoreCase = true) } ?: MADINAH_1441
    }
}

object QuranFontHelper {
    fun getTypeface(context: Context, fontKey: String): Typeface {
        val script = QuranScriptFont.fromKey(fontKey)
        return when (script) {
            QuranScriptFont.MADINAH_1441 -> {
                try {
                    ResourcesCompat.getFont(context, R.font.madinah_mushaf_1441)
                        ?: ResourcesCompat.getFont(context, R.font.mushaf_uthmani)
                        ?: Typeface.DEFAULT
                } catch (_: Exception) {
                    Typeface.DEFAULT
                }
            }
            QuranScriptFont.MUSHAF_UTHMANI -> {
                try {
                    ResourcesCompat.getFont(context, R.font.mushaf_uthmani) ?: Typeface.DEFAULT
                } catch (_: Exception) {
                    Typeface.DEFAULT
                }
            }
            QuranScriptFont.INDO_PAK -> {
                Typeface.create("serif-monospace", Typeface.BOLD)
            }
            QuranScriptFont.AMIRI_NASKH -> {
                Typeface.create("serif", Typeface.BOLD)
            }
            QuranScriptFont.SYSTEM_SERIF -> {
                Typeface.SERIF
            }
            QuranScriptFont.SYSTEM_CLEAN -> {
                Typeface.SANS_SERIF
            }
        }
    }
}
