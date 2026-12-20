package com.example.worker

import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.HistoryEntity
import com.example.data.local.MovieDatabase
import com.example.data.model.MovieSubject
import com.example.data.network.AniFamRetrofitClient
import com.example.data.network.AppDohDns
import com.example.data.network.CastleNetworkClient
import com.example.data.network.MovieBoxDirectSearchClient
import com.example.data.network.MxPlayerNetworkClient
import com.example.data.network.TmdbOttService
import com.example.data.preferences.PreferencesManager
import com.example.util.AppNotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.TimeUnit

class RecommendationAndUpdateWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "RecUpdateWorker"
        private const val LEGACY_UNIQUE_WORK_NAME = "dmxplay_periodic_notif_check"
        private const val UNIQUE_WORK_NAME = "dmxplay_periodic_notif_check_v2"
        private const val IMMEDIATE_WORK_NAME = "dmxplay_immediate_notif_check"
        private const val REC_COOLDOWN_MS = 3L * 60 * 60 * 1000 // every 3 hours
        private const val REC_JITTER_GRACE_MS = 15L * 60 * 1000 // tolerate WorkManager early execution

        fun schedule(context: Context, @Suppress("UNUSED_PARAMETER") history: List<HistoryEntity> = emptyList()) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY_UNIQUE_WORK_NAME)

            val prefs = PreferencesManager(context)
            val now = System.currentTimeMillis()
            val lastSent = prefs.lastRecommendationNotificationTime
            val initialDelayMinutes = if (lastSent <= 0L) {
                10L
            } else {
                val elapsed = (now - lastSent).coerceAtLeast(0L)
                val remaining = (REC_COOLDOWN_MS - elapsed).coerceAtLeast(10L * 60 * 1000L)
                TimeUnit.MILLISECONDS.toMinutes(remaining).coerceIn(10L, 180L)
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<RecommendationAndUpdateWorker>(3, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )

            // Also arm AlarmManager fallback so 3-hour checks fire even when the app is closed / Doze-throttled
            NotificationAlarmReceiver.scheduleNextAlarm(
                context,
                TimeUnit.MINUTES.toMillis(initialDelayMinutes)
            )
        }

        fun enqueueImmediateCheck(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<RecommendationAndUpdateWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!AppNotificationHelper.hasNotificationPermission(applicationContext)) {
            return@withContext Result.success()
        }

        // Ensure DoH DNS and network clients are initialized when woken up in a cold background process
        try {
            AppDohDns.init(applicationContext)
            MxPlayerNetworkClient.init(applicationContext)
        } catch (_: Exception) {}

        val prefs = PreferencesManager(applicationContext)

        if (prefs.notificationsUpdateEnabled) {
            checkAndNotifyAppUpdate(prefs)
        }

        if (prefs.notificationsRecommendationsEnabled) {
            checkTrackedProgrammesAndReleases()
            val now = System.currentTimeMillis()
            if (now - prefs.lastRecommendationNotificationTime >= (REC_COOLDOWN_MS - REC_JITTER_GRACE_MS)) {
                checkAndNotifyNewRelease(prefs)
            }
        }

        NotificationAlarmReceiver.scheduleNextAlarm(applicationContext)
        Result.success()
    }

    private suspend fun checkTrackedProgrammesAndReleases() {
        try {
            val store = com.example.data.repository.ProgrammeTrackerStore
            store.ensureLoaded(applicationContext)
            val now = System.currentTimeMillis()
            val tracked = store.trackedFlow.value

            tracked.forEachIndexed { idx, item ->
                if (item.notified) return@forEachIndexed
                if (item.targetType == "LIVE_PROGRAMME" && item.airTimeMs > 0L) {
                    val minsUntil = (item.airTimeMs - now) / 60_000L
                    if (minsUntil in -10L..15L) {
                        val label = if (minsUntil <= 0L) "On Air Now" else "Starts in ${minsUntil}m"
                        AppNotificationHelper.showProgrammeReminderNotification(
                            context = applicationContext,
                            notificationId = 9300 + (idx % 40),
                            programmeTitle = item.title,
                            channelName = item.channelName.ifBlank { "Live TV" },
                            startLabel = label
                        )
                        store.markNotified(applicationContext, item.targetId)
                    }
                } else if (item.targetType == "SERIES" || item.targetType == "MOVIE") {
                    val fresh = TmdbOttService.fetchTitleMetadata(item.title, item.isTvShow)
                    if (fresh.first.isNotEmpty() && item.createdAtMs < now - 24L * 60 * 60 * 1000) {
                        AppNotificationHelper.showTrackedReleaseNotification(
                            context = applicationContext,
                            notificationId = 9400 + (idx % 40),
                            title = item.title,
                            message = if (item.isTvShow) "Check for new episodes & parts now streaming." else "Now ready to watch on DMXplay.",
                            subjectId = item.targetId,
                            posterUrl = item.posterUrl,
                            isTvShow = item.isTvShow
                        )
                        store.markNotified(applicationContext, item.targetId)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tracked programme check failed: ${e.message}")
        }
    }

    private fun checkAndNotifyAppUpdate(prefs: PreferencesManager) {
        try {
            val endpoints = listOf(
                "https://cdn.jsdelivr.net/gh/DonMcKendiez/DMXplay256@main/version.json",
                "https://raw.githubusercontent.com/DonMcKendiez/DMXplay256/main/version.json"
            )
            val client = OkHttpClient.Builder()
                .dns(AppDohDns)
                .followRedirects(true)
                .retryOnConnectionFailure(true)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()

            var bodyString: String? = null
            for (url in endpoints) {
                try {
                    val finalUrl = if (url.contains("jsdelivr")) "$url?t=${System.currentTimeMillis()}" else url
                    val req = Request.Builder()
                        .url(finalUrl)
                        .header("User-Agent", "DMXplayApp")
                        .header("Cache-Control", "no-cache")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            bodyString = resp.body?.string()
                        }
                    }
                    if (!bodyString.isNullOrBlank()) break
                } catch (_: Exception) {}
            }

            if (bodyString.isNullOrBlank()) return
            val json = JSONObject(bodyString!!)
            val remoteVersionName = json.optString("versionName", "").trim()
            val remoteVersionCode = json.optInt("versionCode", 0)
            val changelog = json.optString("changelog", "").trim()
            val downloadUrl = json.optString("downloadUrl", "").trim()

            val pInfo = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
            val currentVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode
            }

            val currentVersionName = pInfo.versionName ?: "0"
            val hasNewerVersion = remoteVersionCode > currentVersionCode ||
                (remoteVersionName.isNotEmpty() && isVersionGreater(remoteVersionName, currentVersionName))

            val updateKey = maxOf(remoteVersionCode, currentVersionCode + if (hasNewerVersion) 1 else 0)
            if (hasNewerVersion &&
                downloadUrl.isNotEmpty() &&
                updateKey > prefs.lastNotifiedUpdateVersionCode
            ) {
                AppNotificationHelper.showAppUpdateNotification(
                    context = applicationContext,
                    versionName = remoteVersionName.ifBlank { remoteVersionCode.toString() },
                    changelog = changelog
                )
                prefs.lastNotifiedUpdateVersionCode = updateKey
            }
        } catch (e: Exception) {
            Log.w(TAG, "Background update check failed: ${e.message}")
        }
    }

    private suspend fun checkAndNotifyNewRelease(prefs: PreferencesManager) {
        try {
            val dao = MovieDatabase.getDatabase(applicationContext).movieDao()
            val history = dao.getAllHistoryDirect()

            // Filter out dropped titles (<10% watched) and weight by completion + recency
            val now = System.currentTimeMillis()
            val fourteenDaysMs = 14L * 24 * 60 * 60 * 1000
            val meaningfulHistory = history.filter { item ->
                item.totalTime <= 0L || (item.seeTime.toFloat() / item.totalTime.toFloat()) >= 0.10f
            }

            var animeScore = 0.0
            var tvScore = 0.0
            var movieScore = 0.0

            for (item in meaningfulHistory) {
                val completion = if (item.totalTime > 0L) (item.seeTime.toFloat() / item.totalTime.toFloat()) else 0.5f
                val completionWeight = if (completion >= 0.70f) 2.0 else 1.0
                val recencyWeight = if (now - item.timestamp <= fourteenDaysMs) 1.5 else 1.0
                val weight = completionWeight * recencyWeight

                when {
                    item.subjectId.startsWith("anifam_") -> animeScore += weight
                    item.isTvShow -> tvScore += weight
                    else -> movieScore += weight
                }
            }

            val preferAnime = animeScore > tvScore && animeScore > movieScore
            val preferTv = preferAnime || (tvScore > movieScore)

            // Extract top genres & language from up to 3 recent meaningful titles
            val genreCounts = mutableMapOf<Int, Int>()
            val langCounts = mutableMapOf<String, Int>()
            val distinctTitles = meaningfulHistory.distinctBy { it.subjectId }.take(3)
            for (item in distinctTitles) {
                val (genres, lang) = TmdbOttService.fetchTitleMetadata(item.name, item.isTvShow)
                for (g in genres) {
                    genreCounts[g] = (genreCounts[g] ?: 0) + 1
                }
                if (!lang.isNullOrBlank() && lang != "en") {
                    langCounts[lang] = (langCounts[lang] ?: 0) + 1
                }
            }

            val topGenres = genreCounts.entries.sortedByDescending { it.value }.map { it.key }.take(2)
            val topLang = langCounts.entries.maxByOrNull { it.value }?.key

            val candidates = TmdbOttService.discoverRecentReleases(
                isTv = preferTv,
                genreIds = topGenres,
                language = topLang,
                isAnime = preferAnime
            )
            if (candidates.isEmpty()) return

            val watchedNames = history.map { normalizeTitle(it.name) }.toSet()
            val alreadyNotified = prefs.getNotifiedRecommendationIds()

            // Check top 12 TMDB candidates for actual streamable availability across providers
            for (candidate in candidates.take(12)) {
                val norm = normalizeTitle(candidate.name)
                if (norm.isBlank() || norm in watchedNames || candidate.id in alreadyNotified || norm in alreadyNotified) {
                    continue
                }

                val match = findAvailableProviderMatch(prefs, candidate, preferAnime)
                if (match != null) {
                    val (provider, matchedSubject) = match
                    val subtitle = buildString {
                        if (!candidate.rating.isNullOrBlank()) append("★ ${candidate.rating} • ")
                        append(
                            when (provider) {
                                PreferencesManager.PROVIDER_ANIFAM -> "New Anime on AniFam"
                                PreferencesManager.PROVIDER_CASTLE -> "Now streaming on Castle"
                                PreferencesManager.PROVIDER_MXPLAYER -> "Now streaming on MX Player"
                                else -> "Now streaming on MovieBox"
                            }
                        )
                    }
                    AppNotificationHelper.showNewReleaseNotification(
                        context = applicationContext,
                        subjectId = matchedSubject.id,
                        title = candidate.name,
                        subtitle = subtitle,
                        posterUrl = candidate.poster.ifBlank { matchedSubject.poster },
                        isTvShow = candidate.isTvShow,
                        provider = provider
                    )
                    prefs.addNotifiedRecommendationId(candidate.id)
                    prefs.addNotifiedRecommendationId(norm)
                    prefs.lastRecommendationNotificationTime = now
                    break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Background recommendation check failed: ${e.message}")
        }
    }

    private suspend fun findAvailableProviderMatch(
        prefs: PreferencesManager,
        candidate: MovieSubject,
        preferAnime: Boolean
    ): Pair<String, MovieSubject>? {
        val isIndia = try {
            com.example.util.GeoLocationDetector.detectCountryIso(applicationContext).equals("IN", ignoreCase = true)
        } catch (_: Exception) {
            true
        }
        val baseOrder = if (preferAnime) {
            listOf(PreferencesManager.PROVIDER_ANIFAM, PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CASTLE, PreferencesManager.PROVIDER_MXPLAYER)
        } else {
            listOf(PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CASTLE, PreferencesManager.PROVIDER_MXPLAYER, PreferencesManager.PROVIDER_ANIFAM)
        }
        val providerOrder = if (isIndia) baseOrder else baseOrder.filter { it != PreferencesManager.PROVIDER_MXPLAYER }

        val normTarget = normalizeTitle(candidate.name)

        for (provider in providerOrder) {
            try {
                when (provider) {
                    PreferencesManager.PROVIDER_MOVIEBOX -> {
                        val mbMatch = MovieBoxDirectSearchClient.searchFirstMatch(
                            context = applicationContext,
                            query = candidate.name,
                            isTvShow = candidate.isTvShow
                        )
                        if (mbMatch != null) return Pair(PreferencesManager.PROVIDER_MOVIEBOX, mbMatch)
                    }
                    PreferencesManager.PROVIDER_CASTLE -> {
                        val castleResults = CastleNetworkClient.search(candidate.name, 1)
                        val matched = castleResults.firstOrNull {
                            val n = normalizeTitle(it.name)
                            n == normTarget || n.contains(normTarget) || normTarget.contains(n)
                        }
                        if (matched != null) return Pair(PreferencesManager.PROVIDER_CASTLE, matched)
                    }
                    PreferencesManager.PROVIDER_MXPLAYER -> {
                        val mxResults = MxPlayerNetworkClient.search(candidate.name)
                        val matched = mxResults.firstOrNull {
                            val n = normalizeTitle(it.name)
                            n == normTarget || n.contains(normTarget) || normTarget.contains(n)
                        }
                        if (matched != null) return Pair(PreferencesManager.PROVIDER_MXPLAYER, matched)
                    }
                    PreferencesManager.PROVIDER_ANIFAM -> {
                        if (!preferAnime && !candidate.isTvShow) continue
                        val resp = AniFamRetrofitClient.getApi(prefs).search(candidate.name, 1)
                        val matchedItem = resp.data.firstOrNull { item ->
                            val itemTitle = item.title ?: item.name ?: ""
                            val n = normalizeTitle(itemTitle)
                            n.isNotEmpty() && (n == normTarget || n.contains(normTarget) || normTarget.contains(n))
                        }
                        if (matchedItem != null) {
                            return Pair(
                                PreferencesManager.PROVIDER_ANIFAM,
                                MovieSubject(
                                    id = "anifam_${matchedItem.id}",
                                    name = matchedItem.title ?: matchedItem.name ?: candidate.name,
                                    poster = matchedItem.poster ?: "",
                                    isTvShow = true
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun normalizeTitle(title: String): String {
        return title.lowercase().replace(Regex("[^a-z0-9]"), "")
    }

    private fun isVersionGreater(remote: String, current: String): Boolean {
        val remoteParts = remote.removePrefix("v").removePrefix("V").split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val currentParts = current.removePrefix("v").removePrefix("V").split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
