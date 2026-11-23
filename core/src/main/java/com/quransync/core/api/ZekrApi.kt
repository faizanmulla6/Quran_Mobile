package com.quransync.core.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Url

/**
 * Hook for the zekr.online ("Jami' al-Tilawat") developer API.
 *
 * The public developer page (https://www.zekr.online/dev) lists three GET endpoints
 * (reciters list, a reciter's mushafs, and a full offline-data dump) but renders the
 * exact URLs with JavaScript, so they are NOT hard-coded here. Copy the endpoint URLs
 * from that page and call [ZekrClient.fetch] with them, then map the JSON into
 * [com.quransync.core.model.Reciter] / [com.quransync.core.model.Moshaf] to add them
 * as an extra reciter source inside QuranRepository.reciters().
 */
interface ZekrApi {
    @GET
    suspend fun get(@Url url: String): ResponseBody
}

object ZekrClient {
    suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        ApiFactory.zekr.get(url).string()
    }
}
