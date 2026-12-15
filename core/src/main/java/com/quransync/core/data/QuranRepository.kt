package com.quransync.core.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quransync.core.api.ApiFactory
import com.quransync.core.api.QuranFoundationAuth
import com.quransync.core.api.ReciterDto
import com.quransync.core.api.TimingReadDto
import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahTafsir
import com.quransync.core.model.AyahTiming
import com.quransync.core.model.AyahWord
import com.quransync.core.model.Bookmark
import com.quransync.core.model.History
import com.quransync.core.model.JuzInfo
import com.quransync.core.model.Moshaf
import com.quransync.core.model.Reciter
import com.quransync.core.model.SearchResult
import com.quransync.core.model.Surah
import com.quransync.core.model.SurahChapterInfo
import com.quransync.core.sync.TimingTools
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request

class QuranRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.get(appContext)
    private val gson = Gson()
    val settings = AppSettings(appContext)
    val quaStore = QuaAudioStore(appContext, settings, gson)

    init {
        syncApiFlags()
    }

    fun syncApiFlags() {
        QuranFoundationAuth.isQuranFoundationEnabled = settings.apiQuranFoundationEnabled
        QuranFoundationAuth.isQuranComFallbackEnabled = settings.apiQuranComEnabled
    }

    private val qfCacheDir = File(appContext.filesDir, "qf_cache").apply { if (!exists()) mkdirs() }

    private fun requireOnline() {
        if (settings.offlineMode) {
            throw IOException("Offline mode is on and this isn't saved on the device yet")
        }
    }

    private var recitersCache: List<Reciter>? = null
    private var timingReadsCache: List<TimingReadDto>? = null

    // ---------------------------------------------------------------- Surahs

    suspend fun surahs(): List<Surah> = withContext(Dispatchers.IO) {
        val cached = db.quranDao().surahs()
        if (cached.size == 114) return@withContext cached.map { it.toModel() }

        // Load from bundled 100% offline asset first
        try {
            val json = appContext.assets.open("surahs_114.json").bufferedReader().use { it.readText() }
            val chapters = gson.fromJson(json, com.quransync.core.api.ChaptersResponse::class.java).chapters
            if (chapters.size == 114) {
                val entities = chapters.map { c ->
                    SurahEntity(
                        number = c.id,
                        nameArabic = c.nameArabic ?: "",
                        nameEnglish = c.nameSimple ?: "Surah ${c.id}",
                        translatedName = c.translatedName?.name ?: "",
                        ayahCount = c.versesCount,
                        revelationPlace = c.revelationPlace ?: ""
                    )
                }
                db.quranDao().insertSurahs(entities)
                return@withContext entities.map { it.toModel() }
            }
        } catch (_: Exception) {}

        requireOnline()
        val remote = ApiFactory.quran.chapters().chapters.map { c ->
            SurahEntity(
                number = c.id,
                nameArabic = c.nameArabic ?: "",
                nameEnglish = c.nameSimple ?: "Surah ${c.id}",
                translatedName = c.translatedName?.name ?: "",
                ayahCount = c.versesCount,
                revelationPlace = c.revelationPlace ?: ""
            )
        }
        db.quranDao().insertSurahs(remote)
        remote.map { it.toModel() }
    }

    // ----------------------------------------------------------------- Ayahs

    suspend fun ayahs(surah: Int, translationIdOverride: String? = null): List<Ayah> = withContext(Dispatchers.IO) {
        val transId = translationIdOverride?.takeIf { it.isNotBlank() } ?: settings.translationId
        val transCacheFile = File(qfCacheDir, "ayahs_t${transId}_$surah.json")
        if (transCacheFile.exists()) {
            try {
                val list = gson.fromJson(transCacheFile.readText(), Array<Ayah>::class.java).toList()
                if (list.isNotEmpty()) return@withContext list
            } catch (_: Exception) {}
        }

        // Only use Room cache when default English translation ("20") is active
        if (transId == "20") {
            val cached = db.quranDao().ayahs(surah)
            if (cached.isNotEmpty()) return@withContext cached.map { it.toModel() }
        }

        requireOnline()
        val out = mutableListOf<AyahEntity>()
        val wordsMap = mutableMapOf<Int, MutableList<AyahWord>>()
        var page = 1
        while (true) {
            val r = ApiFactory.quran.verses(surah, translations = transId, page = page)
            for (v in r.verses) {
                out += AyahEntity(
                    surah = surah,
                    number = v.verseNumber,
                    arabic = v.textUthmani ?: "",
                    translation = cleanTranslation(v.translations?.firstOrNull()?.text)
                )
                val ayahWords = v.words?.mapNotNull { w ->
                    val ar = w.textUthmani?.trim() ?: ""
                    val tr = cleanTranslation(w.translation?.text)
                    val translit = w.transliteration?.text?.trim() ?: ""
                    val wAudio = w.audioUrl?.takeIf { it.isNotBlank() }?.let {
                        if (it.startsWith("http")) it else "https://audio.qurancdn.com/$it"
                    }
                    if (ar.isNotBlank() && tr.isNotBlank() && w.charTypeName != "end") {
                        AyahWord(ar, tr, translit, wAudio)
                    } else null
                }
                if (!ayahWords.isNullOrEmpty()) {
                    wordsMap.getOrPut(v.verseNumber) { mutableListOf() }.addAll(ayahWords)
                }
            }
            page = r.pagination?.nextPage ?: break
        }
        if (transId == "20") {
            db.quranDao().insertAyahs(out)
        }
        val models = out.map { it.toModel() }
        try {
            transCacheFile.writeText(gson.toJson(models))
        } catch (_: Exception) {}
        if (wordsMap.isNotEmpty()) {
            saveWordsCache(surah, wordsMap)
        }
        models
    }

    // -------------------------------------------------- Quran Foundation Features

    /**
     * Retrieves word-by-word data for a given Surah from disk cache or Quran Foundation API.
     * Returns a map of Ayah number to list of words (Arabic + Translation + Transliteration).
     */
    suspend fun words(surah: Int): Map<Int, List<AyahWord>> = withContext(Dispatchers.IO) {
        val cached = loadWordsCache(surah)
        if (cached.isNotEmpty()) return@withContext cached

        if (settings.offlineMode) return@withContext emptyMap()

        val wordsMap = mutableMapOf<Int, MutableList<AyahWord>>()
        var page = 1
        try {
            while (true) {
                val r = ApiFactory.quran.verses(surah, page = page)
                for (v in r.verses) {
                    val ayahWords = v.words?.mapNotNull { w ->
                        val ar = w.textUthmani?.trim() ?: ""
                        val tr = cleanTranslation(w.translation?.text)
                        val translit = w.transliteration?.text?.trim() ?: ""
                        if (ar.isNotBlank() && tr.isNotBlank() && w.charTypeName != "end") {
                            AyahWord(ar, tr, translit)
                        } else null
                    }
                    if (!ayahWords.isNullOrEmpty()) {
                        wordsMap.getOrPut(v.verseNumber) { mutableListOf() }.addAll(ayahWords)
                    }
                }
                page = r.pagination?.nextPage ?: break
            }
            if (wordsMap.isNotEmpty()) {
                saveWordsCache(surah, wordsMap)
            }
        } catch (_: Exception) {
            // gracefully fallback
        }
        wordsMap
    }

    private fun saveWordsCache(surah: Int, map: Map<Int, List<AyahWord>>) {
        try {
            val file = File(qfCacheDir, "words_$surah.json")
            file.writeText(gson.toJson(map))
        } catch (_: Exception) {}
    }

    private fun loadWordsCache(surah: Int): Map<Int, List<AyahWord>> {
        val file = File(qfCacheDir, "words_$surah.json")
        if (!file.exists()) return emptyMap()
        return try {
            val type = object : TypeToken<Map<Int, List<AyahWord>>>() {}.type
            gson.fromJson(file.readText(), type) ?: emptyMap()
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun tajweedAyahs(surah: Int): Map<Int, String> = withContext(Dispatchers.IO) {
        val file = File(qfCacheDir, "tajweed_$surah.json")
        if (file.exists()) {
            try {
                val type = object : TypeToken<Map<Int, String>>() {}.type
                val cached: Map<Int, String>? = gson.fromJson(file.readText(), type)
                if (!cached.isNullOrEmpty()) return@withContext cached
            } catch (_: Exception) {}
        }
        if (settings.offlineMode) return@withContext emptyMap()
        return@withContext try {
            val resp = ApiFactory.alQuranCloud.surahTajweed(surah)
            val map = resp.data?.ayahs.orEmpty()
                .filter { it.numberInSurah > 0 && !it.text.isNullOrBlank() }
                .associate { it.numberInSurah to (it.text ?: "") }
            if (map.isNotEmpty()) {
                try { file.writeText(gson.toJson(map)) } catch (_: Exception) {}
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Normalized word-by-word timing fractions [startFrac, endFrac] per Ayah.
     * Prefers per-reciter exact QUA v5.2.0 word timestamps when available,
     * falling back to Quran.com / QUL segment timestamps.
     */
    suspend fun wordSegments(surah: Int, moshaf: Moshaf? = null): Map<Int, List<FloatArray>> = withContext(Dispatchers.IO) {
        if (moshaf != null) {
            val quaSlug = quaStore.findSlugForMoshaf(moshaf)
            if (quaSlug != null) {
                val quaData = quaStore.loadSurahTimingsAndWords(quaSlug, surah)
                if (quaData != null && quaData.second.isNotEmpty()) {
                    return@withContext quaData.second
                }
            }
        }
        val file = File(qfCacheDir, "word_segments_$surah.json")
        if (file.exists()) {
            try {
                val type = object : TypeToken<Map<Int, List<FloatArray>>>() {}.type
                val cached: Map<Int, List<FloatArray>>? = gson.fromJson(file.readText(), type)
                if (!cached.isNullOrEmpty()) return@withContext cached
            } catch (_: Exception) {}
        }
        if (settings.offlineMode) return@withContext emptyMap()
        return@withContext try {
            val resp = ApiFactory.quran.chapterRecitationSegments(recitationId = 7, chapter = surah)
            val result = mutableMapOf<Int, List<FloatArray>>()
            for (ts in resp.audioFile?.timestamps.orEmpty()) {
                val ayahNum = ts.verseKey?.substringAfter(":")?.toIntOrNull() ?: continue
                val totalDur = (ts.timestampTo - ts.timestampFrom).coerceAtLeast(1L).toFloat()
                val valid = ts.segments.filter { it.size >= 3 }
                if (valid.isEmpty()) continue
                val wordCount = valid.maxOf { it[0].toInt() }.coerceAtLeast(1)
                val ranges = Array(wordCount) { floatArrayOf(-1f, -1f) }
                for (seg in valid) {
                    val idx = seg[0].toInt() - 1
                    if (idx !in 0 until wordCount) continue
                    val sFrac = ((seg[1] - ts.timestampFrom).toFloat() / totalDur).coerceIn(0f, 1f)
                    val eFrac = ((seg[2] - ts.timestampFrom).toFloat() / totalDur).coerceIn(0f, 1f)
                    if (ranges[idx][0] < 0f || sFrac < ranges[idx][0]) ranges[idx][0] = sFrac
                    if (eFrac > ranges[idx][1]) ranges[idx][1] = eFrac
                }
                result[ayahNum] = ranges.toList()
            }
            if (result.isNotEmpty()) {
                try { file.writeText(gson.toJson(result)) } catch (_: Exception) {}
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    suspend fun tafsir(surah: Int, ayah: Int): AyahTafsir? = withContext(Dispatchers.IO) {
        val tafsirId = settings.tafsirId
        val verseKey = "$surah:$ayah"
        val file = File(qfCacheDir, "tafsir_${tafsirId}_${surah}_$ayah.json")
        if (file.exists()) {
            try {
                return@withContext gson.fromJson(file.readText(), AyahTafsir::class.java)
            } catch (_: Exception) {}
        }
        if (settings.offlineMode) return@withContext null
        return@withContext try {
            val dto = ApiFactory.quran.ayahTafsir(tafsirId, verseKey).tafsir ?: return@withContext null
            val clean = cleanHtml(dto.text)
            if (clean.isBlank()) return@withContext null
            val res = AyahTafsir(
                verseKey = verseKey,
                resourceName = dto.resourceName ?: "Tafsir",
                text = clean
            )
            try { file.writeText(gson.toJson(res)) } catch (_: Exception) {}
            res
        } catch (_: Exception) {
            null
        }
    }

    suspend fun searchVerses(query: String): List<SearchResult> = withContext(Dispatchers.IO) {
        if (query.isBlank() || settings.offlineMode) return@withContext emptyList()
        return@withContext try {
            val resp = ApiFactory.quran.search(query.trim())
            resp.search?.results.orEmpty().mapNotNull { r ->
                val key = r.verseKey ?: return@mapNotNull null
                val parts = key.split(":")
                val s = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
                val a = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
                val tr = cleanTranslation(r.translations?.firstOrNull()?.text)
                SearchResult(
                    verseKey = key,
                    surah = s,
                    ayah = a,
                    arabicText = cleanHtml(r.text),
                    translationText = tr
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Loads a single page (1..604) of the Madinah Mushaf 1441H, caching locally for offline reading.
     */
    suspend fun mushafPage(pageNumber: Int): List<Ayah> = withContext(Dispatchers.IO) {
        val page = pageNumber.coerceIn(1, 604)
        val file = File(qfCacheDir, "mushaf1441_page_$page.json")
        if (file.exists()) {
            try {
                val cached = gson.fromJson(file.readText(), Array<Ayah>::class.java).toList()
                if (cached.isNotEmpty()) return@withContext cached
            } catch (_: Exception) {}
        }
        requireOnline()
        val resp = ApiFactory.quran.versesByPage(page)
        val list = resp.verses.mapNotNull { v ->
            val keyParts = (v.verseKey ?: "").split(":")
            val surahNo = keyParts.getOrNull(0)?.toIntOrNull() ?: 1
            val ayahNo = keyParts.getOrNull(1)?.toIntOrNull() ?: v.verseNumber
            val arabic = v.textUthmani ?: ""
            if (arabic.isBlank()) null else Ayah(surahNo, ayahNo, arabic, "")
        }
        if (list.isNotEmpty()) {
            try { file.writeText(gson.toJson(list)) } catch (_: Exception) {}
        }
        list
    }

    fun standardJuzs(): List<JuzInfo> = listOf(
        JuzInfo(1, 1, 1, 148), JuzInfo(2, 2, 142, 111), JuzInfo(3, 2, 253, 126),
        JuzInfo(4, 3, 93, 131), JuzInfo(5, 4, 24, 124), JuzInfo(6, 4, 148, 110),
        JuzInfo(7, 5, 82, 149), JuzInfo(8, 6, 111, 142), JuzInfo(9, 7, 88, 159),
        JuzInfo(10, 8, 41, 127), JuzInfo(11, 9, 93, 151), JuzInfo(12, 11, 6, 170),
        JuzInfo(13, 12, 53, 154), JuzInfo(14, 15, 1, 227), JuzInfo(15, 17, 1, 185),
        JuzInfo(16, 18, 75, 269), JuzInfo(17, 21, 1, 190), JuzInfo(18, 23, 1, 202),
        JuzInfo(19, 25, 21, 339), JuzInfo(20, 27, 56, 171), JuzInfo(21, 29, 46, 178),
        JuzInfo(22, 33, 31, 169), JuzInfo(23, 36, 28, 357), JuzInfo(24, 39, 32, 175),
        JuzInfo(25, 41, 47, 246), JuzInfo(26, 46, 1, 195), JuzInfo(27, 51, 31, 399),
        JuzInfo(28, 58, 1, 137), JuzInfo(29, 67, 1, 431), JuzInfo(30, 78, 1, 564)
    )

    /**
     * Retrieves chapter revelation context, historical background, themes and summary
     * from Quran Foundation API. Caches locally for offline access.
     */
    suspend fun chapterInfo(surah: Int): SurahChapterInfo? = withContext(Dispatchers.IO) {
        val file = File(qfCacheDir, "chapter_info_$surah.json")
        if (file.exists()) {
            try {
                return@withContext gson.fromJson(file.readText(), SurahChapterInfo::class.java)
            } catch (_: Exception) {}
        }

        if (settings.offlineMode) return@withContext null

        return@withContext try {
            val resp = ApiFactory.quran.chapterInfo(surah)
            val info = resp.chapterInfo
            if (info != null) {
                val shortClean = cleanHtml(info.shortText)
                val fullClean = cleanHtml(info.text)
                val result = SurahChapterInfo(
                    surah = surah,
                    summary = if (shortClean.isNotBlank()) shortClean else fullClean.take(300),
                    text = fullClean,
                    source = info.source
                )
                try {
                    file.writeText(gson.toJson(result))
                } catch (_: Exception) {}
                result
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun cleanHtml(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<h[1-6][^>]*>(.*?)</h[1-6]>", RegexOption.IGNORE_CASE), "\n\n$1\n")
            .replace(Regex("<li[^>]*>(.*?)</li>", RegexOption.IGNORE_CASE), "• $1\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun formatWordByWord(words: List<AyahWord>?): String {
        if (words.isNullOrEmpty()) return ""
        return words.filter { it.arabic.isNotBlank() && it.translation.isNotBlank() }
            .joinToString("  •  ") { "${it.arabic} (${it.translation})" }
    }

    private fun cleanTranslation(raw: String?): String {
        if (raw == null) return ""
        return raw
            .replace(Regex("<sup[^>]*>.*?</sup>"), "")
            .replace(Regex("<[^>]+>"), "")
            .trim()
    }

    // -------------------------------------------------------------- Reciters

    data class CustomReciter(
        val id: Int,
        val name: String,
        val moshafName: String,
        val localFolderOrUrl: String? = null,
        val surahs: Set<Int> = emptySet()
    )

    private val customRecitersFile = File(appContext.filesDir, "custom_reciters.json")

    fun getCustomReciters(): List<Reciter> {
        val raw = getCustomReciterRawList()
        return raw.map { cr ->
            val locallyDownloaded = downloadedSurahs(cr.id)
            val totalSurahs = if (locallyDownloaded.isNotEmpty()) locallyDownloaded
                else if (cr.surahs.isNotEmpty()) cr.surahs
                else (1..114).toSet()
            val folderServer = cr.localFolderOrUrl?.takeIf { it.isNotBlank() }
                ?: File(appContext.filesDir, "audio").absolutePath

            val m = Moshaf(
                id = cr.id,
                name = cr.moshafName.ifBlank { "Local Recording" },
                server = folderServer,
                surahList = totalSurahs
            )
            Reciter(id = cr.id, name = cr.name, moshafs = listOf(m))
        }
    }

    private fun getCustomReciterRawList(): List<CustomReciter> {
        if (!customRecitersFile.exists()) return emptyList()
        return try {
            val type = object : com.google.gson.reflect.TypeToken<List<CustomReciter>>() {}.type
            gson.fromJson(customRecitersFile.readText(), type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addCustomReciter(
        name: String,
        moshafName: String,
        localFolderOrUrl: String? = null,
        surahNumbers: Set<Int> = (1..114).toSet()
    ): Reciter {
        val existing = getCustomReciterRawList().toMutableList()
        var newId = 900000 + (1000..99999).random()
        while (existing.any { it.id == newId }) {
            newId = 900000 + (1000..99999).random()
        }
        val entry = CustomReciter(
            id = newId,
            name = name.trim(),
            moshafName = moshafName.trim().ifBlank { "Custom Recitation" },
            localFolderOrUrl = localFolderOrUrl?.trim(),
            surahs = surahNumbers
        )
        existing.add(0, entry)
        customRecitersFile.writeText(gson.toJson(existing))
        recitersCache = null

        val moshaf = Moshaf(
            id = entry.id,
            name = entry.moshafName,
            server = entry.localFolderOrUrl?.takeIf { it.isNotBlank() } ?: File(appContext.filesDir, "audio").absolutePath,
            surahList = entry.surahs
        )
        return Reciter(entry.id, entry.name, listOf(moshaf))
    }

    fun deleteCustomReciter(reciterId: Int): Boolean {
        val existing = getCustomReciterRawList().toMutableList()
        val removed = existing.removeAll { it.id == reciterId }
        if (removed) {
            customRecitersFile.writeText(gson.toJson(existing))
            val audioDir = File(appContext.filesDir, "audio")
            audioDir.listFiles().orEmpty().forEach { f ->
                if (f.name.startsWith("${reciterId}_") && f.name.endsWith(".mp3")) {
                    f.delete()
                }
            }
            recitersCache = null
        }
        return removed
    }

    fun isCustomReciter(reciterId: Int): Boolean =
        getCustomReciterRawList().any { it.id == reciterId }

    fun importAudioFile(moshafId: Int, surahNumber: Int, sourceFile: File): File {
        val dest = localAudioFile(Moshaf(moshafId, "", "", emptySet()), surahNumber)
        dest.parentFile?.mkdirs()
        sourceFile.copyTo(dest, overwrite = true)
        return dest
    }

    private fun getDefaultFallbackReciters(): List<Reciter> {
        val allSurahs = (1..114).toSet()
        return listOf(
            Reciter(
                id = 123,
                name = "Mishary Rashid Alafasy",
                moshafs = listOf(Moshaf(123, "Hafs A'n Assem", "https://cdn.mp3quran.net/audio/mishary-alafasy/r1/", allSurahs))
            ),
            Reciter(
                id = 54,
                name = "Abdul Rahman Al-Sudais",
                moshafs = listOf(Moshaf(54, "Hafs A'n Assem", "https://cdn.mp3quran.net/audio/abdulrahman-sudais/r1/", allSurahs))
            ),
            Reciter(
                id = 51,
                name = "Saud Al-Shuraim",
                moshafs = listOf(Moshaf(51, "Hafs A'n Assem", "https://server7.mp3quran.net/shur/", allSurahs))
            ),
            Reciter(
                id = 118,
                name = "Mahmoud Khalil Al-Husary",
                moshafs = listOf(Moshaf(118, "Hafs A'n Assem", "https://cdn.mp3quran.net/audio/mahmoud-husary/r1/", allSurahs))
            ),
            Reciter(
                id = 1,
                name = "Abdul Basit Abdul Samad",
                moshafs = listOf(Moshaf(51, "Hafs A'n Assem - Murattal", "https://cdn.mp3quran.net/audio/abdulbasit-abdulsamad/r1/", allSurahs))
            ),
            Reciter(
                id = 37,
                name = "Saad Al-Ghamdi",
                moshafs = listOf(Moshaf(37, "Hafs A'n Assem", "https://server7.mp3quran.net/s_gmd/", allSurahs))
            ),
            Reciter(
                id = 92,
                name = "Maher Al-Muaiqly",
                moshafs = listOf(Moshaf(92, "Hafs A'n Assem", "https://server12.mp3quran.net/maher/", allSurahs))
            ),
            Reciter(
                id = 112,
                name = "Muhammad Siddiq Al-Minshawi",
                moshafs = listOf(Moshaf(112, "Hafs A'n Assem - Murattal", "https://server10.mp3quran.net/minsh/", allSurahs))
            ),
            Reciter(
                id = 4,
                name = "Abu Bakr Al-Shatri",
                moshafs = listOf(Moshaf(4, "Hafs A'n Assem", "https://server11.mp3quran.net/shatri/", allSurahs))
            ),
            Reciter(
                id = 64,
                name = "Ali Al-Huthaify",
                moshafs = listOf(Moshaf(64, "Hafs A'n Assem", "https://server9.mp3quran.net/hthfi/", allSurahs))
            )
        )
    }

    suspend fun reciters(): List<Reciter> = withContext(Dispatchers.IO) {
        recitersCache?.let { return@withContext it }
        val custom = getCustomReciters()
        val file = File(appContext.filesDir, "reciters.json")
        val fallback = getDefaultFallbackReciters()
        val apiList: List<Reciter> = if (settings.offlineMode) {
            if (!file.exists()) {
                fallback
            } else {
                try {
                    val fromFile = gson.fromJson(file.readText(), Array<Reciter>::class.java).toList()
                    if (fromFile.isNotEmpty()) fromFile else fallback
                } catch (_: Exception) {
                    fallback
                }
            }
        } else {
            try {
                val r = ApiFactory.mp3Quran.reciters("eng").reciters.mapNotNull { it.toModel() }
                if (r.isNotEmpty()) {
                    file.writeText(gson.toJson(r))
                    r
                } else {
                    fallback
                }
            } catch (e: Exception) {
                if (file.exists()) {
                    try {
                        val fromFile = gson.fromJson(file.readText(), Array<Reciter>::class.java).toList()
                        if (fromFile.isNotEmpty()) fromFile else fallback
                    } catch (_: Exception) {
                        fallback
                    }
                } else {
                    fallback
                }
            }
        }
        val way2QuranList = if (settings.apiWay2QuranEnabled) {
            fetchWay2QuranReciters(apiList)
        } else {
            emptyList()
        }
        val quaCatalog = quaStore.getCatalog()
        val timingIds = loadTimingReadIds()
        val taggedApiList = apiList.map { r ->
            r.copy(moshafs = r.moshafs.map { m ->
                val matchedSlug = quaStore.findSlugForMoshaf(m)
                val isLive = m.id in timingIds.first ||
                    normalizeUrl(m.server) in timingIds.second ||
                    matchedSlug != null
                m.copy(
                    hasLiveSync = isLive,
                    hasWordSync = matchedSlug != null,
                    quaSlug = matchedSlug
                )
            })
        }
        val taggedWay2List = way2QuranList.map { r ->
            r.copy(moshafs = r.moshafs.map { m ->
                val matchedSlug = quaStore.findSlugForMoshaf(m)
                if (matchedSlug != null) {
                    m.copy(hasLiveSync = true, hasWordSync = true, quaSlug = matchedSlug)
                } else m
            })
        }
        val existingReciterKeys = (custom + taggedApiList + taggedWay2List)
            .map { normalizeReciterName(it.name) }
            .toHashSet()
        val quaExtraReciters = quaCatalog
            .filter { q ->
                val name = q.nameEn?.takeIf { it.isNotBlank() } ?: q.nameAr ?: ""
                name.isNotBlank() && !existingReciterKeys.contains(normalizeReciterName(name))
            }
            .groupBy { normalizeReciterName(it.nameEn?.takeIf { n -> n.isNotBlank() } ?: it.nameAr ?: it.slug) }
            .mapNotNull { (_, variants) ->
                val first = variants.firstOrNull() ?: return@mapNotNull null
                val displayName = first.nameEn?.takeIf { it.isNotBlank() } ?: first.nameAr ?: return@mapNotNull null
                val rId = 3_000_000 + kotlin.math.abs(first.slug.hashCode() % 900_000)
                val moshafs = variants.map { v ->
                    val mId = 3_000_000 + kotlin.math.abs(v.slug.hashCode() % 900_000)
                    val riw = (v.riwayah ?: "hafs").replace("_", " ").replaceFirstChar { it.uppercase() }
                    val sty = (v.style ?: "murattal").replaceFirstChar { it.uppercase() }
                    val ch = (v.channel ?: "qua").uppercase()
                    val verifiedTag = if (v.quality.equals("verified", ignoreCase = true)) "✓ " else ""
                    val surahs = v.audio?.chapterUrls?.keys?.mapNotNull { it.toIntOrNull() }?.toSet()
                        ?: (1..114).toSet()
                    Moshaf(
                        id = mId,
                        name = "$verifiedTag$riw • $sty ($ch)",
                        server = "qua://${v.slug}",
                        surahList = surahs,
                        hasLiveSync = true,
                        hasWordSync = true,
                        quaSlug = v.slug
                    )
                }
                Reciter(
                    id = rId,
                    name = displayName,
                    moshafs = moshafs,
                    source = "QUA"
                )
            }
        val combined = custom + taggedApiList + taggedWay2List + quaExtraReciters
        recitersCache = combined
        combined
    }

    private suspend fun loadTimingReadIds(): Pair<Set<Int>, Set<String>> {
        val cacheFile = File(appContext.filesDir, "timing_reads.json")
        val reads: List<TimingReadDto> = if (!settings.offlineMode && settings.apiMp3QuranEnabled) {
            try {
                val r = timingReadsCache ?: ApiFactory.mp3Quran.timingReads().also { timingReadsCache = it }
                if (r.isNotEmpty()) {
                    try { cacheFile.writeText(gson.toJson(r)) } catch (_: Exception) {}
                }
                r
            } catch (_: Exception) {
                if (cacheFile.exists()) {
                    try { gson.fromJson(cacheFile.readText(), Array<TimingReadDto>::class.java).toList() } catch (_: Exception) { emptyList() }
                } else emptyList()
            }
        } else if (cacheFile.exists()) {
            try { gson.fromJson(cacheFile.readText(), Array<TimingReadDto>::class.java).toList() } catch (_: Exception) { emptyList() }
        } else {
            emptyList()
        }
        val ids = reads.map { it.id }.toSet()
        val urls = reads.mapNotNull { it.folderUrl?.let(::normalizeUrl) }.filter { it.isNotBlank() }.toSet()
        return ids to urls
    }

    private fun normalizeReciterName(name: String): String =
        name.lowercase()
            .replace(Regex("^(al-|el-|sheikh |imam )"), "")
            .replace(Regex("[^a-z0-9]"), "")

    private suspend fun fetchWay2QuranReciters(existing: List<Reciter>): List<Reciter> {
        val cacheFile = File(appContext.filesDir, "way2quran_reciters_all.json")
        val existingNames = existing.map { normalizeReciterName(it.name) }.toHashSet()

        fun readCached(): List<Reciter> {
            if (!cacheFile.exists()) return emptyList()
            return try {
                gson.fromJson(cacheFile.readText(), Array<Reciter>::class.java).toList()
            } catch (_: Exception) {
                emptyList()
            }
        }

        if (settings.offlineMode) return readCached()

        val cached = readCached()
        if (cached.isNotEmpty()) {
            return cached.filter { !existingNames.contains(normalizeReciterName(it.name)) }
        }

        val fetched = mutableListOf<Reciter>()
        try {
            fun mapDto(dto: com.quransync.core.api.Way2QuranReciterDto): Reciter? {
                val name = dto.nameEn?.takeIf { it.isNotBlank() } ?: dto.nameAr ?: return null
                if (existingNames.contains(normalizeReciterName(name))) return null
                val id = 2_000_000 + kotlin.math.abs(dto.slug.hashCode() % 900_000)
                val placeholderMoshaf = Moshaf(
                    id = id,
                    name = "Way2Quran • Hafs / Riwayat",
                    server = "way2quran://${dto.slug}",
                    surahList = (1..114).toSet()
                )
                return Reciter(
                    id = id,
                    name = name,
                    moshafs = listOf(placeholderMoshaf),
                    way2QuranSlug = dto.slug,
                    source = "Way2Quran"
                )
            }

            val firstPage = ApiFactory.way2Quran.reciters(page = 1, pageSize = 100)
            firstPage.data.mapNotNullTo(fetched, ::mapDto)

            val totalPages = firstPage.pagination?.totalPages ?: 1
            if (totalPages > 1) {
                val remaining = coroutineScope {
                    (2..totalPages).map { page ->
                        async {
                            try {
                                ApiFactory.way2Quran.reciters(page = page, pageSize = 100).data
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll()
                }
                for (pageData in remaining) {
                    pageData.mapNotNullTo(fetched, ::mapDto)
                }
            }

            if (fetched.isNotEmpty()) {
                try {
                    cacheFile.writeText(gson.toJson(fetched))
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            return cached
        }
        return fetched
    }

    /** Resolves actual recitations/streams for a Way2Quran reciter when selected. */
    suspend fun resolveReciterMoshafs(reciter: Reciter): Reciter = withContext(Dispatchers.IO) {
        val slug = reciter.way2QuranSlug ?: return@withContext reciter
        val needsResolve = reciter.moshafs.any { it.server.startsWith("way2quran://") }
        if (!needsResolve || settings.offlineMode) return@withContext reciter

        try {
            val detail = ApiFactory.way2Quran.reciterDetail(slug).data ?: return@withContext reciter
            val resolvedMoshafs = detail.recitations.mapNotNull { r ->
                if (r.slug.isBlank()) return@mapNotNull null
                val mId = 2_000_000 + kotlin.math.abs((slug + "_" + r.slug).hashCode() % 900_000)
                Moshaf(
                    id = mId,
                    name = (r.nameEn?.takeIf { it.isNotBlank() } ?: r.nameAr ?: r.slug) + " (Way2Quran)",
                    server = "https://media.way2quran.com/$slug/${r.slug}/",
                    surahList = if (r.surahs.isNotEmpty()) r.surahs.toSet() else (1..114).toSet()
                )
            }
            if (resolvedMoshafs.isEmpty()) return@withContext reciter

            val updated = reciter.copy(moshafs = resolvedMoshafs)
            // Update in-memory cache so future selections are instant
            recitersCache = recitersCache?.map { if (it.id == updated.id) updated else it }
            updated
        } catch (_: Exception) {
            reciter
        }
    }

    private fun ReciterDto.toModel(): Reciter? {
        val ms = moshaf.orEmpty().mapNotNull { m ->
            val server = m.server ?: return@mapNotNull null
            Moshaf(
                id = m.id,
                name = m.name ?: "",
                server = server,
                surahList = (m.surahList ?: "")
                    .split(",")
                    .mapNotNull { it.trim().toIntOrNull() }
                    .toSet()
            )
        }
        return if (ms.isEmpty()) null else Reciter(id, name ?: "Reciter $id", ms)
    }

    // ----------------------------------------------------------------- Audio

    /**
     * Resolves the exact streaming audio URL for a Moshaf + Surah.
     * For Way2Quran recordings, queries `/audio/{reciterSlug}/{recitationSlug}/{surah}`
     * because some reciters use `1.mp3` while others use `001.mp3`.
     */
    suspend fun resolveAudioUrl(m: Moshaf, surah: Int): String = withContext(Dispatchers.IO) {
        val local = localAudioFile(m, surah)
        if (local.exists()) return@withContext local.toURI().toString()

        if (!settings.offlineMode) {
            if (m.server.startsWith("qua://")) {
                val qSlug = m.server.removePrefix("qua://").trim('/')
                quaStore.resolveChapterUrl(qSlug, surah)?.let { return@withContext it }
            }
            val way2Pair = extractWay2QuranSlugs(m.server)
            if (way2Pair != null) {
                try {
                    val url = ApiFactory.way2Quran.audio(way2Pair.first, way2Pair.second, surah).data?.url
                    if (!url.isNullOrBlank()) {
                        return@withContext url.replace("http://", "https://")
                    }
                } catch (_: Exception) {
                }
            }
        }
        audioUrl(m, surah)
    }

    private fun extractWay2QuranSlugs(server: String): Pair<String, String>? {
        if (server.startsWith("way2quran://")) {
            val slug = server.removePrefix("way2quran://").trim('/')
            return if (slug.isNotBlank()) slug to "hafs-an-asim" else null
        }
        val marker = "media.way2quran.com/"
        val idx = server.indexOf(marker, ignoreCase = true)
        if (idx >= 0) {
            val parts = server.substring(idx + marker.length).trim('/').split("/")
            if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                return parts[0] to parts[1]
            }
        }
        return null
    }

    fun audioUrl(m: Moshaf, surah: Int): String {
        val serverStr = m.server.removePrefix("file://")
        val dir = File(serverStr)
        if (dir.exists()) {
            if (dir.isDirectory) {
                val c1 = File(dir, "%03d.mp3".format(surah))
                if (c1.exists()) return c1.toURI().toString()
                val c2 = File(dir, "$surah.mp3")
                if (c2.exists()) return c2.toURI().toString()
            } else if (dir.isFile) {
                return dir.toURI().toString()
            }
        }
        if (m.server.startsWith("way2quran://")) {
            val slug = m.server.removePrefix("way2quran://").trim('/')
            return "https://media.way2quran.com/$slug/hafs-an-asim/%03d.mp3".format(surah)
        }
        if (m.server.startsWith("file://") || m.server.startsWith("/")) {
            return File(serverStr).toURI().toString()
        }
        var base = m.server.replace("http://", "https://")
        if (!base.endsWith("/")) base += "/"
        return base + "%03d.mp3".format(surah)
    }

    fun localAudioFile(m: Moshaf, surah: Int): File =
        File(File(appContext.filesDir, "audio"), "${m.id}_${"%03d".format(surah)}.mp3")

    private fun downloadedPairs(): List<Pair<Int, Int>> {
        val dir = File(appContext.filesDir, "audio")
        return dir.listFiles().orEmpty().mapNotNull { f ->
            if (!f.name.endsWith(".mp3")) return@mapNotNull null
            val parts = f.name.removeSuffix(".mp3").split("_")
            val m = parts.getOrNull(0)?.toIntOrNull()
            val sn = parts.getOrNull(1)?.toIntOrNull()
            if (parts.size == 2 && m != null && sn != null) m to sn else null
        }
    }

    /** Surah numbers downloaded for one recording. */
    fun downloadedSurahs(moshafId: Int): Set<Int> =
        downloadedPairs().filter { it.first == moshafId }.map { it.second }.toSet()

    /** Surah numbers downloaded for any recording. */
    fun downloadedSurahsAny(): Set<Int> = downloadedPairs().map { it.second }.toSet()

    /** Recording ids that have at least one downloaded surah. */
    fun downloadedMoshafIds(): Set<Int> = downloadedPairs().map { it.first }.toSet()

    fun deleteDownload(m: Moshaf, surah: Int): Boolean = localAudioFile(m, surah).delete()

    data class ReciterDownloadInfo(
        val moshafId: Int,
        val downloadedCount: Int,
        val totalCount: Int,
        val totalBytes: Long
    ) {
        val isComplete: Boolean get() = totalCount > 0 && downloadedCount >= totalCount
        val percent: Int get() = if (totalCount == 0) 0 else (downloadedCount * 100 / totalCount)
    }

    fun getDownloadInfo(moshaf: Moshaf): ReciterDownloadInfo {
        val downloaded = downloadedSurahs(moshaf.id)
        val total = if (moshaf.surahList.isNotEmpty()) moshaf.surahList else (1..114).toSet()
        var bytes = 0L
        for (sn in downloaded) {
            val f = localAudioFile(moshaf, sn)
            if (f.exists()) bytes += f.length()
        }
        return ReciterDownloadInfo(
            moshafId = moshaf.id,
            downloadedCount = downloaded.size,
            totalCount = total.size,
            totalBytes = bytes
        )
    }

    fun deleteMoshafDownloads(moshaf: Moshaf): Int {
        val downloaded = downloadedSurahs(moshaf.id)
        var count = 0
        for (sn in downloaded) {
            if (deleteDownload(moshaf, sn)) count++
        }
        return count
    }

    fun totalStorageUsedBytes(): Long {
        val dir = File(appContext.filesDir, "audio")
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearAllAudioDownloads(): Int {
        val dir = File(appContext.filesDir, "audio")
        var count = 0
        dir.listFiles().orEmpty().forEach {
            if (it.isFile && it.name.endsWith(".mp3")) {
                if (it.delete()) count++
            }
        }
        return count
    }

    suspend fun downloadFullQuran(
        moshaf: Moshaf,
        onProgress: (currentSurahIndex: Int, totalSurahs: Int, currentSurahPct: Int, overallPct: Int) -> Unit,
        isCancelled: () -> Boolean = { false }
    ) = withContext(Dispatchers.IO) {
        val surahsToDownload = (if (moshaf.surahList.isNotEmpty()) moshaf.surahList else (1..114).toSet())
            .toList().sorted()
        val total = surahsToDownload.size

        try { surahs() } catch (_: Exception) {}

        surahsToDownload.forEachIndexed { index, surahNum ->
            if (isCancelled()) return@withContext
            val out = localAudioFile(moshaf, surahNum)
            if (!out.exists()) {
                downloadAudio(moshaf, surahNum) { surahPct ->
                    val overallPct = (index * 100 + surahPct) / total
                    onProgress(index + 1, total, surahPct, overallPct)
                }
            }
            try {
                ayahs(surahNum)
                apiTimings(surahNum, moshaf)
                tajweedAyahs(surahNum)
                wordSegments(surahNum, moshaf)
            } catch (_: Exception) {}

            val overallPct = ((index + 1) * 100) / total
            onProgress(index + 1, total, 100, overallPct)
        }
    }

    suspend fun downloadAudio(m: Moshaf, surah: Int, onProgress: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val out = localAudioFile(m, surah)
            if (out.exists()) return@withContext out
            out.parentFile?.mkdirs()

            // If server points to a local directory or file, copy locally
            val serverPath = m.server.removePrefix("file://")
            val localSrcDir = File(serverPath)
            if (localSrcDir.exists()) {
                val cand1 = File(localSrcDir, "%03d.mp3".format(surah))
                val cand2 = File(localSrcDir, "$surah.mp3")
                val src = if (cand1.exists()) cand1 else if (cand2.exists()) cand2 else if (localSrcDir.isFile) localSrcDir else null
                if (src != null && src.exists()) {
                    src.copyTo(out, overwrite = true)
                    onProgress(100)
                    try { surahs(); ayahs(surah) } catch (_: Exception) {}
                    return@withContext out
                }
            }

            val tmp = File(out.parentFile, out.name + ".part")
            val req = Request.Builder().url(resolveAudioUrl(m, surah)).build()
            ApiFactory.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("Empty response")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
            }
            if (!tmp.renameTo(out)) throw IOException("Could not save file")
            // Make sure the text, Tajweed, and sync timestamps are available offline too.
            try {
                surahs()
                ayahs(surah)
                apiTimings(surah, m)
                tajweedAyahs(surah)
                wordSegments(surah, m)
            } catch (_: Exception) {
            }
            out
        }

    // ---------------------------------------------------------------- Timing

    /**
     * Ayah timestamps from MP3Quran for this recording, or null when the reciter
     * has none (the player then falls back to estimated timings).
     */
    suspend fun apiTimings(surah: Int, moshaf: Moshaf): List<AyahTiming>? =
        withContext(Dispatchers.IO) {
            val cacheFile = File(
                File(appContext.filesDir, "timings"),
                "${moshaf.id}_${"%03d".format(surah)}.json"
            )
            fun readCache(): List<AyahTiming>? =
                if (cacheFile.exists()) {
                    try {
                        gson.fromJson(cacheFile.readText(), Array<AyahTiming>::class.java).toList()
                    } catch (e: Exception) {
                        null
                    }
                } else {
                    null
                }

            if (settings.offlineMode || !settings.apiMp3QuranEnabled) return@withContext readCache()
            readCache()?.let { if (it.isNotEmpty()) return@withContext it }

            try {
                // 0. Check QUA v5.2.0 exact per-recitation timestamps first
                val quaSlug = quaStore.findSlugForMoshaf(moshaf)
                if (quaSlug != null) {
                    val quaTimings = quaStore.loadSurahTimingsAndWords(quaSlug, surah)?.first
                    if (!quaTimings.isNullOrEmpty()) {
                        try {
                            cacheFile.parentFile?.mkdirs()
                            cacheFile.writeText(gson.toJson(quaTimings))
                        } catch (_: Exception) {}
                        return@withContext quaTimings
                    }
                }

                // 1. Check Way2Quran timingsUrl if this is a Way2Quran recording
                val way2Pair = extractWay2QuranSlugs(moshaf.server)
                if (way2Pair != null) {
                    val w2Audio = ApiFactory.way2Quran.audio(way2Pair.first, way2Pair.second, surah).data
                    val tUrl = w2Audio?.timingsUrl
                    if (!tUrl.isNullOrBlank()) {
                        val req = Request.Builder().url(tUrl).build()
                        val bodyStr = ApiFactory.http.newCall(req).execute().use { r ->
                            if (r.isSuccessful) r.body?.string() else null
                        }
                        if (!bodyStr.isNullOrBlank()) {
                            val rows = gson.fromJson(bodyStr, Array<com.quransync.core.api.AyatTimingDto>::class.java).toList()
                            val w2Timings = rows
                                .filter { it.ayah >= 1 && it.startTime != null && it.endTime != null }
                                .map { AyahTiming(it.ayah, it.startTime ?: 0L, it.endTime ?: 0L) }
                                .sortedBy { it.startMs }
                            if (w2Timings.isNotEmpty()) {
                                val res = listOf(w2Timings.first().copy(startMs = 0L)) + w2Timings.drop(1)
                                cacheFile.parentFile?.mkdirs()
                                cacheFile.writeText(gson.toJson(res))
                                return@withContext res
                            }
                        }
                    }
                }

                // 2. MP3Quran ayat_timing (match by folderUrl OR moshaf.id)
                val reads = timingReadsCache
                    ?: ApiFactory.mp3Quran.timingReads().also { timingReadsCache = it }
                val key = normalizeUrl(moshaf.server)
                val read = reads.firstOrNull { key.isNotBlank() && normalizeUrl(it.folderUrl) == key }
                    ?: reads.firstOrNull { it.id == moshaf.id }
                    ?: return@withContext null
                val rows = ApiFactory.mp3Quran.ayatTiming(surah, read.id)
                val timings = rows
                    .filter { it.ayah >= 1 && it.startTime != null && it.endTime != null }
                    .map { AyahTiming(it.ayah, it.startTime ?: 0L, it.endTime ?: 0L) }
                    .sortedBy { it.startMs }
                if (timings.isEmpty()) return@withContext null
                // Recitation starts at 0 (may include basmala / isti'adha before ayah 1).
                val result = listOf(timings.first().copy(startMs = 0L)) + timings.drop(1)
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(gson.toJson(result))
                result
            } catch (e: Exception) {
                readCache()
            }
        }

    private fun normalizeUrl(url: String?): String =
        (url ?: "").lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')

    fun estimateTimings(ayahs: List<Ayah>, durationMs: Long, hasBasmalaIntro: Boolean = false): List<AyahTiming> =
        TimingTools.estimate(ayahs, durationMs, hasBasmalaIntro)

    // ------------------------------------------------- Bookmarks and history

    suspend fun bookmarks(): List<Bookmark> = withContext(Dispatchers.IO) {
        db.bookmarkDao().all().map { Bookmark(it.surah, it.ayah) }
    }

    suspend fun bookmarkedAyahs(surah: Int): Set<Int> = withContext(Dispatchers.IO) {
        db.bookmarkDao().forSurah(surah).map { it.ayah }.toSet()
    }

    /** Returns true when the ayah is bookmarked after the call. */
    suspend fun toggleBookmark(surah: Int, ayah: Int): Boolean = withContext(Dispatchers.IO) {
        val exists = db.bookmarkDao().forSurah(surah).any { it.ayah == ayah }
        if (exists) {
            db.bookmarkDao().delete(surah, ayah)
            false
        } else {
            db.bookmarkDao().insert(BookmarkEntity(surah, ayah, System.currentTimeMillis()))
            true
        }
    }

    suspend fun saveHistory(h: History) = withContext(Dispatchers.IO) {
        db.historyDao().save(
            HistoryEntity(1, h.surah, h.ayah, h.positionMs, h.moshafId, System.currentTimeMillis())
        )
    }

    suspend fun lastHistory(): History? = withContext(Dispatchers.IO) {
        db.historyDao().last()?.let { History(it.surah, it.ayah, it.positionMs, it.moshafId) }
    }

    // --------------------------------------------------------------- Mappers

    private fun SurahEntity.toModel() =
        Surah(number, nameArabic, nameEnglish, translatedName, ayahCount, revelationPlace)

    private fun AyahEntity.toModel() = Ayah(surah, number, arabic, translation)
}
