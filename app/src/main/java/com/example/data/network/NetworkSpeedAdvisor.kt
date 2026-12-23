package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.util.Locale

enum class NetworkSpeedTier {
    SLOW,    // < 1.5 Mbps or constrained metered network -> prefer 360p / lowest
    MEDIUM,  // 1.5 - 6 Mbps -> prefer 480p / lowest suitable
    FAST     // >= 6 Mbps unmetered or strong link -> prefer 720p (still fast start, never bloated 4K by default)
}

/**
 * Lightweight network speed advisor that inspects ConnectivityManager link bandwidth
 * plus rolling measured throughput from active downloads/streams.
 * Used by Auto playback and Auto download modes to start with the lowest suitable quality.
 */
object NetworkSpeedAdvisor {
    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var rollingBytesPerSec: Long = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun recordThroughput(bytes: Long, durationMs: Long) {
        if (bytes < 64 * 1024L || durationMs < 200L) return
        val sampleBps = (bytes * 1000L) / durationMs
        val current = rollingBytesPerSec
        rollingBytesPerSec = if (current <= 0L) {
            sampleBps
        } else {
            ((current * 3L) + sampleBps) / 4L
        }
    }

    fun currentTier(context: Context? = appContext): NetworkSpeedTier {
        val measuredKbps = (rollingBytesPerSec * 8L) / 1000L
        if (measuredKbps > 0L) {
            return when {
                measuredKbps < 1_500L -> NetworkSpeedTier.SLOW
                measuredKbps < 6_000L -> NetworkSpeedTier.MEDIUM
                else -> NetworkSpeedTier.FAST
            }
        }

        val ctx = context ?: return NetworkSpeedTier.SLOW
        val cm = try {
            ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (_: Exception) {
            null
        } ?: return NetworkSpeedTier.SLOW

        return try {
            val active = cm.activeNetwork ?: return NetworkSpeedTier.SLOW
            val caps = cm.getNetworkCapabilities(active) ?: return NetworkSpeedTier.SLOW
            val downKbps = caps.linkDownstreamBandwidthKbps
            val isMetered = cm.isActiveNetworkMetered || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

            when {
                downKbps in 1..1_500 -> NetworkSpeedTier.SLOW
                isMetered && downKbps < 8_000 -> NetworkSpeedTier.SLOW
                downKbps in 1_501..6_000 -> NetworkSpeedTier.MEDIUM
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && isMetered -> NetworkSpeedTier.MEDIUM
                downKbps > 6_000 && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkSpeedTier.FAST
                else -> NetworkSpeedTier.MEDIUM
            }
        } catch (_: Exception) {
            NetworkSpeedTier.SLOW
        }
    }

    /**
     * Target max resolution height for Auto startup (lowest suitable first for instant start).
     */
    fun recommendedStartupMaxHeight(context: Context? = appContext): Int {
        return when (currentTier(context)) {
            NetworkSpeedTier.SLOW -> 360
            NetworkSpeedTier.MEDIUM -> 480
            NetworkSpeedTier.FAST -> 720
        }
    }

    /**
     * Target max resolution height for Auto downloads (balances fast download and compact file size).
     */
    fun recommendedDownloadMaxHeight(context: Context? = appContext): Int {
        return when (currentTier(context)) {
            NetworkSpeedTier.SLOW -> 360
            NetworkSpeedTier.MEDIUM -> 480
            NetworkSpeedTier.FAST -> 720
        }
    }

    /**
     * Formats byte counts cleanly as B, KB, MB, or GB with sensible precision.
     */
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> {
                val value = bytes / mb
                if (value >= 100.0) String.format(Locale.US, "%.0f MB", value)
                else String.format(Locale.US, "%.1f MB", value)
            }
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    /**
     * Estimates file size string for a stream quality option based on typical bitrate
     * when the server does not return an exact Content-Length.
     */
    fun estimateSizeLabel(quality: String, durationMinutes: Int = 100): String {
        val q = quality.lowercase()
        val mbPerMin = when {
            q.contains("4k") || q.contains("2160") -> 48.0
            q.contains("1440") -> 28.0
            q.contains("1080") -> 18.0
            q.contains("720") -> 9.5
            q.contains("480") || q.contains("460") -> 4.8
            q.contains("360") -> 2.8
            q.contains("240") -> 1.6
            else -> 6.0
        }
        val estimatedBytes = (mbPerMin * durationMinutes.coerceIn(15, 240) * 1024.0 * 1024.0).toLong()
        return "~${formatFileSize(estimatedBytes)}"
    }
}
