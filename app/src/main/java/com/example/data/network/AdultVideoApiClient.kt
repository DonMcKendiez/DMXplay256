package com.example.data.network

import android.content.Context
import com.example.BuildConfig
import com.example.vault.IncognitoVaultManager
import com.example.vault.VaultVideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AdultVideoItem(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrl: String,
    val length: String,
    val views: String
)

data class AdultVideoPlayback(
    val title: String,
    val url: String,
    val referer: String
)

object AdultVideoApiClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun endpoint(path: String): HttpUrl {
        val baseUrl = BuildConfig.XVIDEOS_API_URL.trim().trimEnd('/')
        if (baseUrl.isBlank() || baseUrl.equals("NOT_CONFIGURED", ignoreCase = true)) {
            throw IOException("Configure XVIDEOS_API_URL in .env and rebuild the app.")
        }
        val parsed = baseUrl.toHttpUrlOrNull()
            ?: throw IOException("XVIDEOS_API_URL must be a valid HTTP(S) URL.")
        if (!parsed.isHttps && parsed.host !in setOf("localhost", "127.0.0.1", "10.0.2.2")) {
            throw IOException("XVIDEOS_API_URL must use HTTPS outside local development.")
        }
        return parsed.newBuilder()
            .addPathSegments(path)
            .build()
    }

    private fun responseJson(request: Request): JSONObject {
        httpClient.newCall(authorized(request)).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Adult video service returned HTTP ${response.code}.")
            }
            val body = response.body?.string()
                ?: throw IOException("Adult video service returned an empty response.")
            return JSONObject(body)
        }
    }

    suspend fun search(query: String, page: Int = 1): List<AdultVideoItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) throw IOException("Enter at least two characters to search.")
        val url = endpoint("api/search").newBuilder()
            .addQueryParameter("q", cleanQuery)
            .addQueryParameter("page", page.toString())
            .build()
        val json = responseJson(Request.Builder().url(url).get().build())
        val items = json.optJSONArray("items")
            ?: throw IOException("Adult video service returned malformed search results.")
        buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index)
                    ?: throw IOException("Adult video service returned an invalid search result.")
                val videoUrl = item.optString("url")
                val title = item.optString("title")
                if (videoUrl.isBlank() || title.isBlank()) continue
                add(
                    AdultVideoItem(
                        id = item.optString("id", videoUrl),
                        title = title,
                        url = videoUrl,
                        thumbnailUrl = item.optString("thumbnail_url"),
                        length = item.optString("length"),
                        views = item.optString("views")
                    )
                )
            }
        }
    }

    suspend fun resolve(videoUrl: String): AdultVideoPlayback = withContext(Dispatchers.IO) {
        val url = endpoint("api/resolve").newBuilder()
            .addQueryParameter("url", videoUrl)
            .build()
        val json = responseJson(Request.Builder().url(url).get().build())
        val playbackUrl = json.optString("playback_url")
        if (playbackUrl.isBlank()) throw IOException("The video service did not return a playable stream.")
        AdultVideoPlayback(
            title = json.optString("title", "Adult video"),
            url = playbackUrl,
            referer = json.optString("referer", "https://www.xvideos.com/")
        )
    }

    suspend fun downloadToVault(
        context: Context,
        video: AdultVideoItem,
        quality: String = "best"
    ): VaultVideoItem = withContext(Dispatchers.IO) {
        val requestJson = JSONObject()
            .put("url", video.url)
            .put("quality", quality)
            .toString()
        val request = Request.Builder()
            .url(endpoint("api/download"))
            .post(requestJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(authorized(request)).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Video download failed with HTTP ${response.code}.")
            }
            val stream = response.body?.byteStream()
                ?: throw IOException("The download service returned an empty video.")
            IncognitoVaultManager.importVideoStream(context, stream, video.title).getOrThrow()
        }
    }

    private fun authorized(request: Request): Request {
        val token = BuildConfig.XVIDEOS_API_TOKEN.trim()
        if (token.length < 32 || token.equals("NOT_CONFIGURED", ignoreCase = true)) {
            throw IOException("Configure a random 32+ character XVIDEOS_API_TOKEN in .env and on the service.")
        }
        return request.newBuilder()
            .header("X-DMXplay-API-Token", token)
            .build()
    }
}
