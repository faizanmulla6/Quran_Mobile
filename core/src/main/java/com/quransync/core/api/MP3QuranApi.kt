package com.quransync.core.api

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Query

interface MP3QuranApi {
    @GET("reciters")
    suspend fun reciters(@Query("language") language: String = "eng"): RecitersResponse

    /** List of reciters that have ayah-level timing data. */
    @GET("ayat_timing/reads")
    suspend fun timingReads(): List<TimingReadDto>

    @GET("ayat_timing")
    suspend fun ayatTiming(
        @Query("surah") surah: Int,
        @Query("read") read: Int
    ): List<AyatTimingDto>
}

data class RecitersResponse(val reciters: List<ReciterDto> = emptyList())

data class ReciterDto(
    val id: Int = 0,
    val name: String? = null,
    val moshaf: List<MoshafDto>? = null
)

data class MoshafDto(
    val id: Int = 0,
    val name: String? = null,
    val server: String? = null,
    @SerializedName("surah_list") val surahList: String? = null
)

data class TimingReadDto(
    val id: Int = 0,
    val name: String? = null,
    @SerializedName("folder_url") val folderUrl: String? = null
)

data class AyatTimingDto(
    val ayah: Int = 0,
    @SerializedName("start_time") val startTime: Long? = null,
    @SerializedName("end_time") val endTime: Long? = null
)
