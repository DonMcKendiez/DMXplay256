package com.example.util

import android.content.Context
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import org.json.JSONArray

/**
 * Caches thumbnail URLs of the latest movies & series so the startup Splash screen
 * and Auth backdrop instantly render rich, fresh posters on every launch (including offline).
 */
object SplashPosterCache {
    private const val PREFS_NAME = "dmxplay_splash_posters"
    private const val KEY_URLS = "latest_poster_urls"
    private const val KEY_UPDATED_AT = "updated_at_ms"
    private const val MAX_CACHED_POSTERS = 18

    @Volatile
    private var memoryCache: List<String>? = null

    fun getCachedPosters(context: Context): List<String> {
        memoryCache?.let { if (it.isNotEmpty()) return it }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_URLS, null) ?: return emptyList()
        val parsed = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val url = arr.optString(i).trim()
                    if (url.startsWith("http")) add(url)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        memoryCache = parsed
        return parsed
    }

    /**
     * Merges fresh movie & series poster URLs into the front of the cache, persists them,
     * and enqueues Coil disk-cache pre-fetching so subsequent launches display them instantly.
     */
    fun updateAndPrefetch(context: Context, freshUrls: List<String>) {
        val cleaned = freshUrls
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
        if (cleaned.isEmpty()) return

        val appCtx = context.applicationContext
        val existing = getCachedPosters(appCtx)
        val merged = (cleaned + existing).distinct().take(MAX_CACHED_POSTERS)

        if (merged == existing) return
        memoryCache = merged

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = JSONArray().apply { merged.forEach { put(it) } }
        prefs.edit()
            .putString(KEY_URLS, json.toString())
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()

        try {
            val loader = Coil.imageLoader(appCtx)
            merged.take(12).forEach { url ->
                val req = ImageRequest.Builder(appCtx)
                    .data(url)
                    .size(360, 520)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
                loader.enqueue(req)
            }
        } catch (_: Exception) {
            // Best-effort prefetch; splash falls back gracefully
        }
    }
}
