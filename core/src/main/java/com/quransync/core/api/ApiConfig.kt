package com.quransync.core.api

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

object ApiConfig {
    /** Reciters, audio servers and ayah timing data. */
    const val MP3QURAN_BASE = "https://mp3quran.net/api/v3/"

    /**
     * Primary Quran text, translations, chapter info and word-by-word endpoint:
     * Quran Foundation API authenticated via OAuth2.
     */
    const val QURAN_FOUNDATION_BASE = "https://apis.quran.foundation/content/api/v4/"

    /** Public Quran.com v4 fallback endpoint */
    const val QURAN_PUBLIC_FALLBACK_BASE = "https://api.quran.com/api/v4/"

    const val QURAN_BASE = QURAN_FOUNDATION_BASE

    /** Translation resource id on Quran.com (20 = Saheeh International). */
    const val TRANSLATION_ID = "20"

    const val ZEKR_BASE = "https://www.zekr.online/"

    /** Way2Quran Public API v1 (1,300+ reciters, riwayat, audio streams). */
    const val WAY2QURAN_BASE = "https://way2quran.com/api/public/v1/"

    /** AlQuran.cloud API v1 (Colored Tajweed edition). */
    const val ALQURAN_CLOUD_BASE = "https://api.alquran.cloud/v1/"
}

object ApiFactory {
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(QuranFoundationInterceptor())
            .build()
    }

    private fun retrofit(base: String): Retrofit = Retrofit.Builder()
        .baseUrl(base)
        .client(http)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val mp3Quran: MP3QuranApi by lazy { retrofit(ApiConfig.MP3QURAN_BASE).create(MP3QuranApi::class.java) }
    val quran: QuranApi by lazy { retrofit(ApiConfig.QURAN_BASE).create(QuranApi::class.java) }
    val zekr: ZekrApi by lazy { retrofit(ApiConfig.ZEKR_BASE).create(ZekrApi::class.java) }
    val way2Quran: Way2QuranApi by lazy { retrofit(ApiConfig.WAY2QURAN_BASE).create(Way2QuranApi::class.java) }
    val alQuranCloud: AlQuranCloudApi by lazy { retrofit(ApiConfig.ALQURAN_CLOUD_BASE).create(AlQuranCloudApi::class.java) }
}
