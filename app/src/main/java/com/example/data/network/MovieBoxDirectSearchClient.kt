package com.example.data.network

import android.content.Context
import android.util.Log
import com.example.data.model.MovieSubject
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight direct MovieBox search client delegating through MovieBoxLocalRouter
 * so search shares the unified host pool, dual mobile/TV BFF visitor-login fallback,
 * cooldown protection, and response caching.
 */
object MovieBoxDirectSearchClient {

    private const val TAG = "MovieBoxDirectSearch"

    fun searchFirstMatch(context: Context, query: String, isTvShow: Boolean? = null): MovieSubject? {
        if (query.isBlank()) return null
        return try {
            val prefs = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)
            val region = prefs.getString("custom_local_iso", "")?.takeIf { it.isNotEmpty() }?.uppercase() ?: "IN"
            val payload = JSONObject().apply {
                put("keyword", query)
                put("page", 1)
                put("pageSize", 10)
            }.toString()

            val router = MovieBoxLocalRouter.getInstance(context)
            var raw = router.executeSignedRequest(
                method = "POST",
                endpoint = "/wefeed-mobile-bff/subject-api/search",
                bodyString = payload,
                targetRegion = region
            )
            if (raw.isBlank()) {
                raw = router.executeSignedRequest(
                    method = "POST",
                    endpoint = "/wefeed-tv-bff/subject/search",
                    bodyString = payload,
                    targetRegion = region
                )
            }
            if (raw.isBlank()) return null

            val root = JSONObject(raw)
            val data = root.optJSONObject("data") ?: return null
            val arr: JSONArray = data.optJSONArray("items")
                ?: data.optJSONArray("list")
                ?: data.optJSONArray("subjects")
                ?: return null

            val normalizedQuery = normalizeTitle(query)
            var bestPartial: MovieSubject? = null

            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("title").ifBlank { item.optString("name") }
                if (title.isBlank()) continue

                val subjectType = item.optInt("subjectType", 1)
                val itemIsTv = subjectType == 2
                if (isTvShow != null && itemIsTv != isTvShow) continue

                val subjectId = item.optString("subjectId").ifBlank { item.optString("id") }
                if (subjectId.isBlank()) continue

                val coverObj = item.optJSONObject("cover")
                val poster = coverObj?.optString("url")
                    ?.ifBlank { item.optString("poster") }
                    ?: item.optString("poster")

                val subject = MovieSubject(
                    id = subjectId,
                    name = title,
                    poster = poster,
                    isTvShow = itemIsTv,
                    rating = item.optString("imdbRatingValue").takeIf { it.isNotBlank() },
                    year = item.optString("releaseDate").take(4).takeIf { it.isNotBlank() }
                )

                val normalizedTitle = normalizeTitle(title)
                if (normalizedTitle == normalizedQuery) {
                    return subject
                }
                if (bestPartial == null &&
                    (normalizedTitle.contains(normalizedQuery) || normalizedQuery.contains(normalizedTitle))
                ) {
                    bestPartial = subject
                }
            }
            bestPartial
        } catch (e: Exception) {
            Log.w(TAG, "Direct MovieBox search failed: ${e.message}")
            null
        }
    }

    private fun normalizeTitle(title: String): String {
        return title.lowercase().replace(Regex("[^a-z0-9]"), "")
    }
}
