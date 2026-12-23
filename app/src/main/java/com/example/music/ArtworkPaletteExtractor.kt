package com.example.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Harmonized dynamic palette derived from a track's real cover artwork
 * (stream provider URL or embedded local media file art).
 */
data class ArtworkPalette(
    val backdropColor: Color,
    val backdropDeepColor: Color,
    val titleTintColor: Color,
    val controlTintColor: Color,
    val subtitleTintColor: Color
) {
    companion object {
        val Default = ArtworkPalette(
            backdropColor = Color(0xFF3E3B3E),
            backdropDeepColor = Color(0xFF28262A),
            titleTintColor = Color(0xFFF3DDD2),
            controlTintColor = Color(0xFFF3DDD2),
            subtitleTintColor = Color(0xFFD5CDD0)
        )
    }
}

object ArtworkPaletteExtractor {
    private val cache = ConcurrentHashMap<String, ArtworkPalette>()

    suspend fun extractPalette(
        context: Context,
        artworkUrl: String?,
        localSourceUri: String?,
        fallbackKey: String
    ): ArtworkPalette = withContext(Dispatchers.IO) {
        val cacheKey = artworkUrl?.takeIf { it.isNotBlank() }
            ?: localSourceUri?.takeIf { it.isNotBlank() }
            ?: fallbackKey
        cache[cacheKey]?.let { return@withContext it }

        val bitmap: Bitmap? = try {
            val localArtUri = if (!localSourceUri.isNullOrBlank()) {
                LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, localSourceUri)
            } else null
            val localArtPath = localArtUri?.removePrefix("file://")

            when {
                !localArtPath.isNullOrBlank() && File(localArtPath).exists() -> {
                    decodeSampledFile(localArtPath)
                }
                !artworkUrl.isNullOrBlank() && artworkUrl.startsWith("http", ignoreCase = true) -> {
                    decodeSampledUrl(artworkUrl)
                }
                !artworkUrl.isNullOrBlank() && File(artworkUrl).exists() -> {
                    decodeSampledFile(artworkUrl)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }

        val result = if (bitmap != null) {
            try {
                computePaletteFromBitmap(bitmap)
            } finally {
                try { bitmap.recycle() } catch (_: Exception) {}
            }
        } else {
            fallbackPalette(fallbackKey)
        }

        cache[cacheKey] = result
        result
    }

    private fun decodeSampledFile(path: String): Bitmap? {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = 4
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeSampledUrl(urlStr: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4500
                readTimeout = 4500
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "DMXplay/4.9")
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { input ->
                val bytes = input.readBytes()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                var sample = 1
                while (maxDim / sample > 96) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun computePaletteFromBitmap(source: Bitmap): ArtworkPalette {
        val scaled = Bitmap.createScaledBitmap(source, 32, 32, true)
        val pixels = IntArray(32 * 32)
        scaled.getPixels(pixels, 0, 32, 0, 0, 32, 32)
        if (scaled !== source) {
            try { scaled.recycle() } catch (_: Exception) {}
        }

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var weightTotal = 0f

        var accentR = 0f
        var accentG = 0f
        var accentB = 0f
        var accentWeightTotal = 0f

        val hsl = FloatArray(3)
        for (px in pixels) {
            val a = AndroidColor.alpha(px)
            if (a < 180) continue
            val r = AndroidColor.red(px)
            val g = AndroidColor.green(px)
            val b = AndroidColor.blue(px)
            ColorUtils.RGBToHSL(r, g, b, hsl)
            val sat = hsl[1]
            val lum = hsl[2]

            // Weight slightly toward mid-tone rich pixels for an inviting muted Lark-style canvas
            val midToneWeight = 1f - abs(lum - 0.45f).coerceIn(0f, 0.45f)
            val w = 0.6f + sat * 1.4f + midToneWeight
            sumR += (r * w).toLong()
            sumG += (g * w).toLong()
            sumB += (b * w).toLong()
            weightTotal += w

            // Collect warm/saturated pixels for the soft pastel title & transport tint
            if (sat >= 0.14f && lum in 0.22f..0.85f) {
                val aw = sat * 2.2f + 0.3f
                accentR += r * aw
                accentG += g * aw
                accentB += b * aw
                accentWeightTotal += aw
            }
        }

        if (weightTotal <= 0f) return ArtworkPalette.Default

        val baseRgb = AndroidColor.rgb(
            (sumR / weightTotal).toInt().coerceIn(0, 255),
            (sumG / weightTotal).toInt().coerceIn(0, 255),
            (sumB / weightTotal).toInt().coerceIn(0, 255)
        )

        val baseHsl = FloatArray(3)
        ColorUtils.colorToHSL(baseRgb, baseHsl)
        // Clamp to a calm, refined muted backdrop matching the reference screenshot
        val bgHsl = floatArrayOf(
            baseHsl[0],
            baseHsl[1].coerceIn(0.04f, 0.28f),
            baseHsl[2].coerceIn(0.18f, 0.31f)
        )
        val deepHsl = floatArrayOf(
            baseHsl[0],
            baseHsl[1].coerceIn(0.05f, 0.30f),
            (bgHsl[2] - 0.06f).coerceIn(0.11f, 0.24f)
        )

        val accentBaseRgb = if (accentWeightTotal > 1f) {
            AndroidColor.rgb(
                (accentR / accentWeightTotal).toInt().coerceIn(0, 255),
                (accentG / accentWeightTotal).toInt().coerceIn(0, 255),
                (accentB / accentWeightTotal).toInt().coerceIn(0, 255)
            )
        } else {
            baseRgb
        }

        val accHsl = FloatArray(3)
        ColorUtils.colorToHSL(accentBaseRgb, accHsl)
        // Soft pastel warm/harmonized tint for title & large rounded transport icons
        val pastelHsl = floatArrayOf(
            accHsl[0],
            accHsl[1].coerceIn(0.16f, 0.42f),
            0.86f
        )
        val subHsl = floatArrayOf(
            baseHsl[0],
            baseHsl[1].coerceIn(0.04f, 0.14f),
            0.80f
        )

        return ArtworkPalette(
            backdropColor = Color(ColorUtils.HSLToColor(bgHsl)),
            backdropDeepColor = Color(ColorUtils.HSLToColor(deepHsl)),
            titleTintColor = Color(ColorUtils.HSLToColor(pastelHsl)),
            controlTintColor = Color(ColorUtils.HSLToColor(pastelHsl)),
            subtitleTintColor = Color(ColorUtils.HSLToColor(subHsl))
        )
    }

    private fun fallbackPalette(seed: String): ArtworkPalette {
        val options = listOf(
            ArtworkPalette(
                backdropColor = Color(0xFF3E3A3D),
                backdropDeepColor = Color(0xFF292629),
                titleTintColor = Color(0xFFF3DDD2),
                controlTintColor = Color(0xFFF3DDD2),
                subtitleTintColor = Color(0xFFD6CED1)
            ),
            ArtworkPalette(
                backdropColor = Color(0xFF2B3847),
                backdropDeepColor = Color(0xFF1A232E),
                titleTintColor = Color(0xFFD8E6F7),
                controlTintColor = Color(0xFFD8E6F7),
                subtitleTintColor = Color(0xFFC2CFDD)
            ),
            ArtworkPalette(
                backdropColor = Color(0xFF2F3F3B),
                backdropDeepColor = Color(0xFF1E2A27),
                titleTintColor = Color(0xFFD7ECE5),
                controlTintColor = Color(0xFFD7ECE5),
                subtitleTintColor = Color(0xFFC3D5CF)
            ),
            ArtworkPalette(
                backdropColor = Color(0xFF42362E),
                backdropDeepColor = Color(0xFF2B221D),
                titleTintColor = Color(0xFFF5DFCF),
                controlTintColor = Color(0xFFF5DFCF),
                subtitleTintColor = Color(0xFFD9C9BE)
            )
        )
        return options[abs(seed.hashCode()) % options.size]
    }
}
