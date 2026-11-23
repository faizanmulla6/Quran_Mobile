package com.quransync.core.api

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Authentication and Token Manager for the Quran Foundation API.
 * Uses OAuth2 Client Credentials grant to obtain JWT access tokens,
 * handles token caching, proactive refresh, and automatic resilient fallback.
 */
object QuranFoundationAuth {
    private const val TAG = "QuranFoundationAuth"

    const val CLIENT_ID = "2c365774-d84c-4fad-ab3f-c5142b024c12"
    private const val CLIENT_SECRET = "qfcs_3d45f58da0244a86a934546ff9ab33cc02a0547f9cfe49a0ae868bd10acfd665"
    private const val TOKEN_URL = "https://oauth2.quran.foundation/oauth2/token"
    private const val SCOPE = "content.quran.read"
    const val USER_AGENT = "QuranSyncTV/1.0"

    @Volatile
    var isQuranFoundationEnabled: Boolean = true

    @Volatile
    var isQuranComFallbackEnabled: Boolean = true

    private data class CachedToken(
        val accessToken: String,
        val expiresAtMs: Long
    )

    private val cachedTokenRef = AtomicReference<CachedToken?>()
    private val tokenLock = Any()

    private val tokenHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private data class TokenResponse(
        @SerializedName("access_token") val accessToken: String? = null,
        @SerializedName("token_type") val tokenType: String? = null,
        @SerializedName("expires_in") val expiresIn: Long = 0L
    )

    /**
     * Retrieves an active OAuth2 access token, fetching or refreshing if expired.
     * Thread-safe with synchronization to prevent duplicate token requests.
     */
    fun getValidAccessToken(): String? {
        val now = System.currentTimeMillis()
        val current = cachedTokenRef.get()
        // Proactive refresh: 90 seconds safety buffer before expiration
        if (current != null && current.expiresAtMs > (now + 90_000L)) {
            return current.accessToken
        }

        synchronized(tokenLock) {
            val checkAgain = cachedTokenRef.get()
            if (checkAgain != null && checkAgain.expiresAtMs > (now + 90_000L)) {
                return checkAgain.accessToken
            }

            return try {
                val basicAuth = Credentials.basic(CLIENT_ID, CLIENT_SECRET)
                val body = FormBody.Builder()
                    .add("grant_type", "client_credentials")
                    .add("scope", SCOPE)
                    .build()

                val request = Request.Builder()
                    .url(TOKEN_URL)
                    .header("Authorization", basicAuth)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .post(body)
                    .build()

                tokenHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "OAuth2 token request failed: HTTP ${response.code}")
                        return null
                    }
                    val json = response.body?.string() ?: return null
                    val tokenData = Gson().fromJson(json, TokenResponse::class.java)
                    val token = tokenData?.accessToken
                    if (!token.isNullOrBlank()) {
                        val ttlSeconds = if (tokenData.expiresIn > 0) tokenData.expiresIn else 3600L
                        val expiresAt = System.currentTimeMillis() + (ttlSeconds * 1000L)
                        cachedTokenRef.set(CachedToken(token, expiresAt))
                        Log.i(TAG, "Successfully acquired Quran Foundation OAuth2 token (expires in ${ttlSeconds}s)")
                        token
                    } else {
                        Log.w(TAG, "OAuth2 response did not contain access_token")
                        null
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Exception during Quran Foundation token fetch: ${e.message}")
                null
            }
        }
    }

    /**
     * Clears token cache forcing a refresh on next request.
     */
    fun invalidateToken() {
        cachedTokenRef.set(null)
    }

    /**
     * Returns true if a cached valid token currently exists in memory.
     */
    fun hasValidCachedToken(): Boolean {
        val current = cachedTokenRef.get() ?: return false
        return current.expiresAtMs > System.currentTimeMillis()
    }
}

/**
 * Interceptor that injects authentication headers required by Quran Foundation API:
 * - x-auth-token: OAuth2 Bearer/JWT token
 * - x-client-id: registered client ID
 * - User-Agent: customized identifier
 *
 * If Quran Foundation service is unreachable or returns 401/403/5xx, it transparently
 * rewrites the request to the public api.quran.com endpoint as a reliable fallback.
 */
class QuranFoundationInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val host = original.url.host

        val reqBuilder = original.newBuilder()
            .header("User-Agent", QuranFoundationAuth.USER_AGENT)

        val isQuranFoundation = host.contains("apis.quran.foundation")

        if (isQuranFoundation && !QuranFoundationAuth.isQuranFoundationEnabled) {
            // Quran Foundation disabled by user in Settings; use Quran.com directly
            return executePublicFallback(chain, original)
        }

        if (isQuranFoundation) {
            reqBuilder.header("x-client-id", QuranFoundationAuth.CLIENT_ID)
            val token = QuranFoundationAuth.getValidAccessToken()
            if (!token.isNullOrBlank()) {
                reqBuilder.header("x-auth-token", token)
            }
        }

        val response = try {
            chain.proceed(reqBuilder.build())
        } catch (e: IOException) {
            if (isQuranFoundation) {
                Log.w("QuranFoundationInterceptor", "Quran Foundation unreachable (${e.message}), falling back to api.quran.com")
                return executePublicFallback(chain, original)
            } else {
                throw e
            }
        }

        // If Quran Foundation returned 401, 403, or 5xx, retry transparently against public api.quran.com
        if (isQuranFoundation && (!response.isSuccessful && response.code in listOf(401, 403, 500, 502, 503, 504))) {
            Log.w("QuranFoundationInterceptor", "Quran Foundation HTTP ${response.code}, falling back to api.quran.com")
            if (response.code == 401 || response.code == 403) {
                QuranFoundationAuth.invalidateToken()
            }
            response.close()
            return executePublicFallback(chain, original)
        }

        return response
    }

    private fun executePublicFallback(chain: Interceptor.Chain, original: Request): Response {
        // Rewrite https://apis.quran.foundation/content/api/v4/... to https://api.quran.com/api/v4/...
        val originalPath = original.url.encodedPath
        val fallbackPath = originalPath.removePrefix("/content")
        val fallbackUrl = original.url.newBuilder()
            .scheme("https")
            .host("api.quran.com")
            .encodedPath(fallbackPath)
            .build()

        val fallbackReq = original.newBuilder()
            .url(fallbackUrl)
            .header("User-Agent", QuranFoundationAuth.USER_AGENT)
            .removeHeader("x-auth-token")
            .removeHeader("x-client-id")
            .build()

        return chain.proceed(fallbackReq)
    }
}
