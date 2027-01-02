package com.example.util

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.worker.NotificationAlarmReceiver
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Opt-in release reminder engine for upcoming movies:
 * - Persists user-selected reminders locally.
 * - Schedules an AlarmManager device notification for release day (or fires immediately if released).
 * - Creates a Device Calendar event via zero-permission CalendarContract intent.
 * - Syncs an all-day reminder event to Google Calendar API v3 when an OAuth Bearer token is available.
 */
object ReleaseReminderManager {
    private const val TAG = "ReleaseReminderManager"
    private const val PREFS_NAME = "dmx_release_reminders"
    private const val KEY_LIST = "reminders_json"
    const val CHANNEL_ID = "dmx_movie_releases"
    private const val CALENDAR_SCOPE_URI = "https://www.googleapis.com/auth/calendar.events"
    private const val GOOGLE_CALENDAR_EVENTS_URL = "https://www.googleapis.com/calendar/v3/calendars/primary/events"

    sealed class CalendarAuthResult {
        data class Authorized(val accessToken: String) : CalendarAuthResult()
        data class NeedsResolution(val pendingIntent: PendingIntent) : CalendarAuthResult()
        data class Unavailable(val reason: String) : CalendarAuthResult()
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    data class ReleaseReminder(
        val subjectId: String,
        val title: String,
        val releaseDateMillis: Long,
        val releaseLabel: String,
        val googleEventId: String = ""
    )

    data class ReminderOutcome(
        val reminder: ReleaseReminder,
        val firedImmediately: Boolean,
        val googleCalendarSynced: Boolean
    )

    fun isReminded(context: Context, subjectId: String): Boolean {
        return getAllReminders(context).any { it.subjectId == subjectId }
    }

    fun getAllReminders(context: Context): List<ReleaseReminder> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIST, "[]")
            .orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("subjectId")
                    val title = o.optString("title")
                    if (id.isBlank() || title.isBlank()) continue
                    add(
                        ReleaseReminder(
                            subjectId = id,
                            title = title,
                            releaseDateMillis = o.optLong("releaseDateMillis", 0L),
                            releaseLabel = o.optString("releaseLabel", "Coming Soon"),
                            googleEventId = o.optString("googleEventId", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveReminders(context: Context, list: List<ReleaseReminder>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("subjectId", r.subjectId)
                    put("title", r.title)
                    put("releaseDateMillis", r.releaseDateMillis)
                    put("releaseLabel", r.releaseLabel)
                    put("googleEventId", r.googleEventId)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, arr.toString())
            .apply()
    }

    fun computeTriggerMillis(releaseDate: String?, year: String?): Long {
        val parsed = ReleaseStateHelper.parseReleaseDateMillis(releaseDate)
        val cal = Calendar.getInstance()
        if (parsed != null) {
            cal.timeInMillis = parsed
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        val yr = year.orEmpty().trim().take(4).toIntOrNull()
        if (yr != null && yr > cal.get(Calendar.YEAR)) {
            cal.set(Calendar.YEAR, yr)
            cal.set(Calendar.MONTH, Calendar.JANUARY)
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        return System.currentTimeMillis() + 60_000L
    }

    suspend fun enableReminder(
        context: Context,
        subjectId: String,
        title: String,
        releaseDate: String?,
        year: String?,
        accountEmail: String? = null,
        explicitAccessToken: String? = null
    ): ReminderOutcome {
        val appCtx = context.applicationContext
        val releaseLabel = ReleaseStateHelper.formatReleaseDateLabel(releaseDate, year)
        val triggerMillis = computeTriggerMillis(releaseDate, year)
        val isDueNow = triggerMillis <= System.currentTimeMillis() + 5_000L

        var googleEventId = ""
        val token = explicitAccessToken?.takeIf { it.isNotBlank() }
            ?: (authorizeGoogleCalendar(appCtx) as? CalendarAuthResult.Authorized)?.accessToken
        if (!token.isNullOrBlank()) {
            googleEventId = syncToGoogleCalendarApi(
                accessToken = token,
                title = "Movie Release: $title",
                releaseDateMillis = triggerMillis,
                description = "$title releases on DMXplay ($releaseLabel). Open DMXplay to stream it!"
            ).getOrDefault("")
        }

        val reminder = ReleaseReminder(
            subjectId = subjectId,
            title = title,
            releaseDateMillis = triggerMillis,
            releaseLabel = releaseLabel,
            googleEventId = googleEventId
        )
        val updated = getAllReminders(appCtx).filterNot { it.subjectId == subjectId } + reminder
        saveReminders(appCtx, updated)

        if (isDueNow) {
            showReleaseNotificationNow(appCtx, subjectId, title, "Now streaming on DMXplay!")
        } else {
            scheduleReleaseAlarm(appCtx, reminder)
        }

        return ReminderOutcome(
            reminder = reminder,
            firedImmediately = isDueNow,
            googleCalendarSynced = googleEventId.isNotBlank()
        )
    }

    fun removeReminder(context: Context, subjectId: String) {
        val appCtx = context.applicationContext
        val remaining = getAllReminders(appCtx).filterNot { it.subjectId == subjectId }
        saveReminders(appCtx, remaining)
        cancelReleaseAlarm(appCtx, subjectId)
    }

    fun rescheduleAllPending(context: Context) {
        val now = System.currentTimeMillis()
        getAllReminders(context).forEach { r ->
            if (r.releaseDateMillis > now + 5_000L) {
                scheduleReleaseAlarm(context, r)
            }
        }
    }

    private fun requestCodeFor(subjectId: String): Int = 14000 + (subjectId.hashCode() and 0x3FFF)

    private fun scheduleReleaseAlarm(context: Context, reminder: ReleaseReminder) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context.applicationContext, NotificationAlarmReceiver::class.java).apply {
                action = NotificationAlarmReceiver.ACTION_MOVIE_RELEASE
                putExtra(NotificationAlarmReceiver.EXTRA_SUBJECT_ID, reminder.subjectId)
                putExtra(NotificationAlarmReceiver.EXTRA_TITLE, reminder.title)
                putExtra(NotificationAlarmReceiver.EXTRA_RELEASE_LABEL, reminder.releaseLabel)
            }
            val pending = PendingIntent.getBroadcast(
                context.applicationContext,
                requestCodeFor(reminder.subjectId),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.releaseDateMillis, pending)
            } else {
                am.set(AlarmManager.RTC_WAKEUP, reminder.releaseDateMillis, pending)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to schedule alarm: ${e.message}")
        }
    }

    private fun cancelReleaseAlarm(context: Context, subjectId: String) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context.applicationContext, NotificationAlarmReceiver::class.java).apply {
                action = NotificationAlarmReceiver.ACTION_MOVIE_RELEASE
            }
            val pending = PendingIntent.getBroadcast(
                context.applicationContext,
                requestCodeFor(subjectId),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pending)
        } catch (_: Exception) {}
    }

    fun showReleaseNotificationNow(
        context: Context,
        subjectId: String,
        title: String,
        message: String
    ) {
        val appCtx = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Movie Release Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Immediate alerts when your reminded movies release on DMXplay."
            }
            nm?.createNotificationChannel(channel)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_subject_id", subjectId)
        }
        val contentIntent = PendingIntent.getActivity(
            appCtx,
            requestCodeFor(subjectId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(appCtx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle("$title is out now!")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        try {
            NotificationManagerCompat.from(appCtx).notify(requestCodeFor(subjectId), notification)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to show release notification: ${e.message}")
        }
    }

    fun createDeviceCalendarIntent(
        title: String,
        releaseDateMillis: Long,
        description: String
    ): Intent {
        val start = releaseDateMillis.coerceAtLeast(System.currentTimeMillis())
        val end = start + 60L * 60L * 1000L
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Movie Release: $title")
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            putExtra(CalendarContract.Events.HAS_ALARM, 1)
        }
    }

    suspend fun syncToGoogleCalendarApi(
        accessToken: String,
        title: String,
        releaseDateMillis: Long,
        description: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val startDate = dayFmt.format(Date(releaseDateMillis))
            val endDate = dayFmt.format(Date(releaseDateMillis + 24L * 60L * 60L * 1000L))
            val payload = JSONObject().apply {
                put("summary", title)
                put("description", description)
                put("start", JSONObject().put("date", startDate))
                put("end", JSONObject().put("date", endDate))
                put(
                    "reminders",
                    JSONObject().apply {
                        put("useDefault", false)
                        put(
                            "overrides",
                            JSONArray().put(
                                JSONObject()
                                    .put("method", "popup")
                                    .put("minutes", 60)
                            )
                        )
                    }
                )
            }
            val req = Request.Builder()
                .url(GOOGLE_CALENDAR_EVENTS_URL)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", "application/json; charset=utf-8")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Google Calendar HTTP ${resp.code}"))
                }
                val id = JSONObject(body).optString("id")
                Result.success(id)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Google Calendar sync failed: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Uses Google Play Services Identity AuthorizationClient to obtain an OAuth access token
     * silently when already granted, or returns a PendingIntent for one-tap user consent.
     */
    suspend fun authorizeGoogleCalendar(context: Context): CalendarAuthResult = withContext(Dispatchers.IO) {
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(CALENDAR_SCOPE_URI)))
                .build()
            val result = Identity.getAuthorizationClient(context.applicationContext)
                .authorize(request)
                .await()
            val pending = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && pending != null -> CalendarAuthResult.NeedsResolution(pending)
                !token.isNullOrBlank() -> CalendarAuthResult.Authorized(token)
                else -> CalendarAuthResult.Unavailable("No access token returned")
            }
        } catch (e: Exception) {
            Log.w(TAG, "AuthorizationClient failed: ${e.message}")
            CalendarAuthResult.Unavailable(e.message ?: "Google Play Services authorization unavailable")
        }
    }

    fun extractAccessTokenFromIntent(context: Context, data: Intent?): String? {
        if (data == null) return null
        return runCatching {
            Identity.getAuthorizationClient(context.applicationContext)
                .getAuthorizationResultFromIntent(data)
                .accessToken
                ?.takeIf { it.isNotBlank() }
        }.onFailure {
            Log.w(TAG, "Failed to extract Calendar OAuth token: ${it.message}")
        }.getOrNull()
    }
}
