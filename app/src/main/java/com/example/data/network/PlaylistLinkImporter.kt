package com.example.data.network

import com.example.data.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ImportedPlaylistResult(
    val playlistTitle: String,
    val sourceLabel: String,
    val tracks: List<MusicTrack>,
    val note: String? = null
)

/**
 * Imports public Spotify & YouTube Music / YouTube playlist or track links
 * without needing private OAuth tokens, then matches playable audio streams in-app.
 */
object PlaylistLinkImporter {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun importPublicLink(rawUrl: String): Result<ImportedPlaylistResult> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Paste a valid Spotify or YouTube Music link"))
        }

        val isSpotify = url.contains("spotify.com", ignoreCase = true)
        val isYoutube = url.contains("youtube.com", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true)
        if (!isSpotify && !isYoutube) {
            return@withContext Result.failure(IllegalArgumentException("Supported links: Spotify and YouTube Music"))
        }

        val queries = mutableListOf<String>()
        var playlistTitle = if (isSpotify) "Imported Spotify List" else "Imported YouTube Music"

        try {
            // 1. Fetch oEmbed metadata for accurate track or playlist title
            val oembedUrl = if (isSpotify) {
                "https://open.spotify.com/oembed?url=${URLEncoder.encode(url, "UTF-8")}"
            } else {
                "https://www.youtube.com/oembed?format=json&url=${URLEncoder.encode(url, "UTF-8")}"
            }
            val oReq = Request.Builder()
                .url(oembedUrl)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            client.newCall(oReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    val t = obj.optString("title").trim()
                    val author = obj.optString("author_name").trim()
                    if (t.isNotBlank()) playlistTitle = t
                    if (url.contains("/track/") || url.contains("watch?v=") || url.contains("youtu.be/")) {
                        queries.add("$t $author".trim())
                    }
                }
            }

            // 2. For playlist links, inspect public HTML meta / track headings (best effort)
            if (queries.isEmpty()) {
                val pageReq = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36")
                    .build()
                client.newCall(pageReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val html = resp.body?.string().orEmpty()
                        if (isSpotify) {
                            val trackRegex = Regex("""data-testid="tracklist-row".*?<div[^>]*>([^<]{2,80})</div>""", RegexOption.DOT_MATCHES_ALL)
                            trackRegex.findAll(html).take(12).forEach { m ->
                                val candidate = m.groupValues[1].trim()
                                if (candidate.isNotBlank()) queries.add(candidate)
                            }
                            val ogDesc = Regex("""property="og:description"\s+content="([^"]+)"""").find(html)?.groupValues?.get(1).orEmpty()
                            if (queries.isEmpty() && ogDesc.isNotBlank()) {
                                queries.add(playlistTitle)
                            }
                        } else {
                            val ytRegex = Regex(""""title":\{"runs":\[\{"text":"([^"]{3,80})"\}\]""")
                            ytRegex.findAll(html).take(15).forEach { m ->
                                val t = m.groupValues[1].trim()
                                if (!t.equals("Play all", true) && !t.equals("Shuffle", true)) {
                                    queries.add(t)
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        if (queries.isEmpty()) {
            queries.add(playlistTitle)
        }

        // 3. Match playable tracks through DMXplay's active music APIs
        val matched = mutableListOf<MusicTrack>()
        val seen = mutableSetOf<String>()
        for (q in queries.distinct().take(12)) {
            val ytFound = try {
                YtMusicNetworkClient.search(q).first.take(2)
            } catch (_: Exception) {
                emptyList()
            }
            val candidates = if (ytFound.isNotEmpty()) ytFound else {
                try {
                    JioSaavnNetworkClient.searchSongs(q, limit = 2)
                } catch (_: Exception) {
                    emptyList()
                }
            }
            candidates.forEach { tr ->
                val key = "${tr.title.lowercase()}_${tr.artist.lowercase()}"
                if (seen.add(key)) matched.add(tr)
            }
        }

        if (matched.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Could not match tracks from this link. Try searching by song title.")
            )
        }

        Result.success(
            ImportedPlaylistResult(
                playlistTitle = playlistTitle,
                sourceLabel = if (isSpotify) "Spotify Link" else "YouTube Music Link",
                tracks = matched,
                note = "Matched ${matched.size} playable tracks"
            )
        )
    }
}
