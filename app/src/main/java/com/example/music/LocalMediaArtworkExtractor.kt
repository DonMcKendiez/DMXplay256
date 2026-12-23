package com.example.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Extracts embedded album art (ID3/MP4 covr) or a representative video frame thumbnail
 * from local audio and movie files, caching the downscaled JPEG inside app cache.
 */
object LocalMediaArtworkExtractor {
    private val memoryPathCache = ConcurrentHashMap<String, String>()
    private val negativeCache = ConcurrentHashMap.newKeySet<String>()

    fun isLocalSource(rawUri: String?): Boolean {
        if (rawUri.isNullOrBlank()) return false
        return rawUri.startsWith("content://", ignoreCase = true) ||
            rawUri.startsWith("file://", ignoreCase = true) ||
            rawUri.startsWith("/")
    }

    suspend fun getOrExtractArtworkUri(context: Context, sourceUri: String?): String? {
        if (sourceUri.isNullOrBlank() || !isLocalSource(sourceUri)) return null
        val appContext = context.applicationContext
        val cacheKey = buildCacheKey(sourceUri)
        memoryPathCache[cacheKey]?.let { cachedPath ->
            if (File(cachedPath).exists()) return "file://$cachedPath"
        }
        if (negativeCache.contains(cacheKey)) return null

        return withContext(Dispatchers.IO) {
            val artDir = File(appContext.cacheDir, "local_media_art").apply {
                if (!exists()) mkdirs()
            }
            val outFile = File(artDir, "$cacheKey.jpg")
            if (outFile.exists() && outFile.length() > 0L) {
                memoryPathCache[cacheKey] = outFile.absolutePath
                return@withContext "file://${outFile.absolutePath}"
            }

            val retriever = MediaMetadataRetriever()
            try {
                when {
                    sourceUri.startsWith("content://", ignoreCase = true) -> {
                        retriever.setDataSource(appContext, Uri.parse(sourceUri))
                    }
                    sourceUri.startsWith("file://", ignoreCase = true) -> {
                        val path = Uri.parse(sourceUri).path ?: return@withContext null
                        retriever.setDataSource(path)
                    }
                    else -> {
                        retriever.setDataSource(sourceUri)
                    }
                }

                // 1) Try embedded cover art first (works for MP3, M4A, FLAC, OGG, MP4 with cover)
                val embeddedBytes = retriever.embeddedPicture
                val rawBitmap: Bitmap? = if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
                    decodeSampledBitmap(embeddedBytes, 512)
                } else {
                    // 2) Fallback: grab a crisp frame from local movie/video files playing in audio mode
                    val durationMs = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                    val sampleUs = when {
                        durationMs > 20_000L -> (durationMs * 100L) // 10% into file
                        durationMs > 3_000L -> 2_000_000L
                        else -> 0L
                    }
                    retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }

                if (rawBitmap == null) {
                    negativeCache.add(cacheKey)
                    return@withContext null
                }

                val scaled = scaleDownIfNeeded(rawBitmap, 512)
                FileOutputStream(outFile).use { fos ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 86, fos)
                }
                if (scaled !== rawBitmap) rawBitmap.recycle()
                scaled.recycle()

                memoryPathCache[cacheKey] = outFile.absolutePath
                "file://${outFile.absolutePath}"
            } catch (_: Exception) {
                negativeCache.add(cacheKey)
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun buildCacheKey(sourceUri: String): String {
        val lastMod = if (sourceUri.startsWith("/") || sourceUri.startsWith("file://")) {
            val path = if (sourceUri.startsWith("file://")) Uri.parse(sourceUri).path else sourceUri
            path?.let { File(it).lastModified() } ?: 0L
        } else 0L
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$sourceUri|$lastMod".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
