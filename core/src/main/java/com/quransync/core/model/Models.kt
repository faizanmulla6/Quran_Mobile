package com.quransync.core.model

data class Surah(
    val number: Int,
    val nameArabic: String,
    val nameEnglish: String,
    val translatedName: String,
    val ayahCount: Int,
    val revelationPlace: String
)

/** One recording of the Quran by a reciter (a "mushaf" on mp3quran.net). */
data class Moshaf(
    val id: Int,
    val name: String,
    val server: String,
    val surahList: Set<Int>
)

data class Reciter(
    val id: Int,
    val name: String,
    val moshafs: List<Moshaf>,
    val way2QuranSlug: String? = null,
    val source: String = "MP3Quran"
)

data class Ayah(
    val surah: Int,
    val number: Int,
    val arabic: String,
    val translation: String
)

data class AyahTiming(
    val ayah: Int,
    val startMs: Long,
    val endMs: Long
)

data class Bookmark(val surah: Int, val ayah: Int)

data class History(
    val surah: Int,
    val ayah: Int,
    val positionMs: Long,
    val moshafId: Int
)

data class AyahWord(
    val arabic: String,
    val translation: String,
    val transliteration: String = ""
)

data class SurahChapterInfo(
    val surah: Int,
    val summary: String,
    val text: String,
    val source: String? = null
)

enum class RepeatMode { OFF, AYAH, SURAH }
