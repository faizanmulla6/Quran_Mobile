package com.quransync.core.api

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface QuranApi {
    @GET("chapters")
    suspend fun chapters(@Query("language") language: String = "en"): ChaptersResponse

    @GET("chapters/{chapter}/info")
    suspend fun chapterInfo(
        @Path("chapter") chapter: Int,
        @Query("language") language: String = "en"
    ): ChapterInfoResponse

    @GET("verses/by_chapter/{chapter}")
    suspend fun verses(
        @Path("chapter") chapter: Int,
        @Query("language") language: String = "en",
        @Query("translations") translations: String = ApiConfig.TRANSLATION_ID,
        @Query("words") words: Boolean = true,
        @Query("word_fields") wordFields: String = "text_uthmani,location,audio_url",
        @Query("fields") fields: String = "text_uthmani",
        @Query("per_page") perPage: Int = 50,
        @Query("page") page: Int = 1
    ): VersesResponse

    @GET("tafsirs/{tafsirId}/by_ayah/{verseKey}")
    suspend fun ayahTafsir(
        @Path("tafsirId") tafsirId: String,
        @Path("verseKey") verseKey: String
    ): TafsirResponse

    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("size") size: Int = 20,
        @Query("page") page: Int = 1
    ): SearchResponse

    @GET("verses/by_page/{pageNumber}")
    suspend fun versesByPage(
        @Path("pageNumber") pageNumber: Int,
        @Query("fields") fields: String = "text_uthmani,verse_key,page_number",
        @Query("per_page") perPage: Int = 50
    ): VersesResponse

    @GET("juzs")
    suspend fun juzs(): JuzsResponse

    @GET("chapter_recitations/{recitationId}/{chapter}")
    suspend fun chapterRecitationSegments(
        @Path("recitationId") recitationId: Int = 7,
        @Path("chapter") chapter: Int,
        @Query("segments") segments: Boolean = true
    ): ChapterRecitationResponse
}

data class ChaptersResponse(val chapters: List<ChapterDto> = emptyList())

data class ChapterDto(
    val id: Int = 0,
    @SerializedName("revelation_place") val revelationPlace: String? = null,
    @SerializedName("name_simple") val nameSimple: String? = null,
    @SerializedName("name_arabic") val nameArabic: String? = null,
    @SerializedName("verses_count") val versesCount: Int = 0,
    @SerializedName("translated_name") val translatedName: TranslatedNameDto? = null
)

data class TranslatedNameDto(val name: String? = null)

data class ChapterInfoResponse(
    @SerializedName("chapter_info") val chapterInfo: ChapterInfoDto? = null
)

data class ChapterInfoDto(
    val id: Int = 0,
    @SerializedName("chapter_id") val chapterId: Int = 0,
    @SerializedName("language_name") val languageName: String? = null,
    @SerializedName("short_text") val shortText: String? = null,
    val source: String? = null,
    val text: String? = null
)

data class VersesResponse(
    val verses: List<VerseDto> = emptyList(),
    val pagination: PaginationDto? = null
)

data class PaginationDto(@SerializedName("next_page") val nextPage: Int? = null)

data class VerseDto(
    @SerializedName("verse_number") val verseNumber: Int = 0,
    @SerializedName("verse_key") val verseKey: String? = null,
    @SerializedName("text_uthmani") val textUthmani: String? = null,
    val translations: List<TranslationDto>? = null,
    val words: List<WordDto>? = null
)

data class TranslationDto(val text: String? = null)

data class WordDto(
    val id: Int = 0,
    val position: Int = 0,
    @SerializedName("text_uthmani") val textUthmani: String? = null,
    @SerializedName("char_type_name") val charTypeName: String? = null,
    @SerializedName("audio_url") val audioUrl: String? = null,
    val translation: TranslationDto? = null,
    val transliteration: TransliterationDto? = null
)

data class TransliterationDto(val text: String? = null)

data class TafsirResponse(val tafsir: TafsirDto? = null)

data class TafsirDto(
    @SerializedName("resource_id") val resourceId: Int = 0,
    @SerializedName("resource_name") val resourceName: String? = null,
    @SerializedName("verse_key") val verseKey: String? = null,
    val text: String? = null
)

data class SearchResponse(val search: SearchDataDto? = null)

data class SearchDataDto(val results: List<SearchResultDto> = emptyList())

data class SearchResultDto(
    @SerializedName("verse_key") val verseKey: String? = null,
    val text: String? = null,
    val translations: List<TranslationDto>? = null
)

data class JuzsResponse(val juzs: List<JuzDto> = emptyList())

data class JuzDto(
    @SerializedName("juz_number") val juzNumber: Int = 0,
    @SerializedName("verse_mapping") val verseMapping: Map<String, String>? = null,
    @SerializedName("verses_count") val versesCount: Int = 0
)

data class ChapterRecitationResponse(
    @SerializedName("audio_file") val audioFile: ChapterAudioFileDto? = null
)

data class ChapterAudioFileDto(
    val timestamps: List<VerseTimestampDto> = emptyList()
)

data class VerseTimestampDto(
    @SerializedName("verse_key") val verseKey: String? = null,
    @SerializedName("timestamp_from") val timestampFrom: Long = 0L,
    @SerializedName("timestamp_to") val timestampTo: Long = 0L,
    val segments: List<List<Long>> = emptyList()
)
