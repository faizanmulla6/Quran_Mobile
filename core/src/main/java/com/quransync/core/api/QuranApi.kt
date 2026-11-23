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
        @Query("word_fields") wordFields: String = "text_uthmani,location",
        @Query("fields") fields: String = "text_uthmani",
        @Query("per_page") perPage: Int = 50,
        @Query("page") page: Int = 1
    ): VersesResponse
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
    val translation: TranslationDto? = null,
    val transliteration: TransliterationDto? = null
)

data class TransliterationDto(val text: String? = null)
