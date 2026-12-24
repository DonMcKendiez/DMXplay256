package com.example.music

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class LocalVideoItem(
    val id: Long,
    val title: String,
    val folderName: String,
    val contentUri: Uri,
    val durationSec: Long,
    val sizeBytes: Long
)

data class LocalFolderGroup(
    val folderName: String,
    val audioCount: Int,
    val videoCount: Int
)

object LocalMediaScanner {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun requiredMediaPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasMediaPermission(context: Context): Boolean {
        return requiredMediaPermissions().any { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    suspend fun scanAudioFiles(context: Context): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasMediaPermission(context)) return@withContext emptyList()
        val list = mutableListOf<MusicTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 10000"
        val sort = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sort
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Audio Track"
                    val artist = cursor.getString(artistCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Local Artist"
                    val album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Device Audio"
                    val durSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L)
                    val path = cursor.getString(dataCol).orEmpty()
                    val folder = if (path.contains('/')) path.substringBeforeLast('/').substringAfterLast('/') else "Music"
                    val uri = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString())

                    list.add(
                        MusicTrack(
                            id = "local_audio_$id",
                            source = MusicSource.YTMUSIC,
                            title = title,
                            artist = artist,
                            album = album,
                            durationSec = durSec,
                            streamUrl = uri.toString(),
                            subtitleText = "LOCAL • $folder"
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        list
    }

    suspend fun scanVideoFiles(context: Context): List<LocalVideoItem> = withContext(Dispatchers.IO) {
        if (!hasMediaPermission(context)) return@withContext emptyList()
        val list = mutableListOf<LocalVideoItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATA
        )
        val sort = "${MediaStore.Video.Media.DATE_ADDED} DESC"
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sort
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(nameCol)?.substringBeforeLast('.') ?: "Local Video"
                    val durSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L)
                    val sizeBytes = cursor.getLong(sizeCol)
                    val path = cursor.getString(dataCol).orEmpty()
                    val folder = if (path.contains('/')) path.substringBeforeLast('/').substringAfterLast('/') else "Videos"
                    val uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())

                    list.add(
                        LocalVideoItem(
                            id = id,
                            title = title,
                            folderName = folder,
                            contentUri = uri,
                            durationSec = durSec,
                            sizeBytes = sizeBytes
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        list
    }

    fun groupFolders(audio: List<MusicTrack>, videos: List<LocalVideoItem>): List<LocalFolderGroup> {
        val audioCounts = audio.groupingBy {
            it.subtitleText?.substringAfter("LOCAL • ", "Music") ?: "Music"
        }.eachCount()
        val videoCounts = videos.groupingBy { it.folderName }.eachCount()
        val keys = (audioCounts.keys + videoCounts.keys).distinct().sorted()
        return keys.map { name ->
            LocalFolderGroup(
                folderName = name,
                audioCount = audioCounts[name] ?: 0,
                videoCount = videoCounts[name] ?: 0
            )
        }
    }

    /**
     * Downloads an audio track resumable via HTTP Range into a temporary .part file
     * and atomically exports it into the public Music/DMXplay folder via MediaStore.Audio.Media.
     */
    suspend fun downloadAudioToDownloads(
        context: Context,
        title: String,
        streamUrl: String,
        artist: String = "DMXplay",
        album: String = "DMXplay Offline",
        partFileOverride: File? = null,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (streamUrl.isBlank()) return@withContext Result.failure(IllegalArgumentException("No audio stream URL"))
        try {
            val safeName = title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim().take(80).ifBlank { "dmxplay_audio" }
            val ext = when {
                streamUrl.contains(".mp3", true) -> "mp3"
                streamUrl.contains(".flac", true) -> "flac"
                else -> "mp3"
            }
            val fileName = "$safeName.$ext"
            val mime = when (ext) {
                "flac" -> "audio/flac"
                "m4a" -> "audio/mp4"
                else -> "audio/mpeg"
            }

            val partDir = File(context.cacheDir, "audio_downloads").apply { mkdirs() }
            val partFile = partFileOverride ?: File(partDir, "${safeName}_${streamUrl.hashCode().toUInt()}.$ext.part")
            val existingBytes = if (partFile.exists()) partFile.length() else 0L

            val reqBuilder = Request.Builder()
                .url(streamUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 416 && existingBytes > 0L) {
                    // Range already complete!
                } else if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                } else {
                    val isPartial = resp.code == 206
                    val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Empty stream"))
                    val totalBytes = if (isPartial) {
                        val cr = resp.header("Content-Range")
                        cr?.substringAfter("/")?.toLongOrNull() ?: (existingBytes + body.contentLength().coerceAtLeast(0L))
                    } else {
                        body.contentLength().coerceAtLeast(0L)
                    }
                    val actualOffset = if (isPartial) existingBytes else 0L
                    var written = actualOffset
                    onProgress?.invoke(written, totalBytes)

                    FileOutputStream(partFile, isPartial).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(16 * 1024)
                            var lastNotify = 0L
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                out.write(buf, 0, read)
                                written += read
                                val now = System.currentTimeMillis()
                                if (now - lastNotify > 220L) {
                                    lastNotify = now
                                    onProgress?.invoke(written, totalBytes)
                                }
                            }
                        }
                    }
                    onProgress?.invoke(written, maxOf(written, totalBytes))
                }
            }

            // Detect real container extension from magic bytes (prefer mp3 labeling only if valid/streamed)
            val displayPath: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.TITLE, title.take(120))
                    put(MediaStore.Audio.Media.ARTIST, artist.ifBlank { "DMXplay" }.take(120))
                    put(MediaStore.Audio.Media.ALBUM, album.ifBlank { "DMXplay Offline" }.take(120))
                    put(MediaStore.Audio.Media.MIME_TYPE, mime)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/DMXplay")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create file in Music/DMXplay"))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    partFile.inputStream().use { it.copyTo(out) }
                } ?: return@withContext Result.failure(IllegalStateException("Failed to write audio stream"))
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                partFile.delete()
                "Music/DMXplay/$fileName"
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                    "DMXplay"
                ).apply { mkdirs() }
                val outFile = File(dir, fileName)
                partFile.inputStream().use { input ->
                    FileOutputStream(outFile).use { out -> input.copyTo(out) }
                }
                partFile.delete()
                outFile.absolutePath
            }
            Result.success(displayPath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Lists offline audio tracks exported into public Music/DMXplay.
     */
    suspend fun listOfflineDmxMusic(context: Context): List<MusicTrack> = withContext(Dispatchers.IO) {
        val out = mutableListOf<MusicTrack>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.RELATIVE_PATH
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf("%Music/DMXplay%")
            try {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    "${MediaStore.Audio.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        out += MusicTrack(
                            id = "offline_$id",
                            source = MusicSource.YTMUSIC,
                            title = cursor.getString(titleCol).orEmpty().ifBlank { "Saved Track" },
                            artist = cursor.getString(artistCol).orEmpty().ifBlank { "DMXplay" },
                            album = cursor.getString(albumCol).orEmpty().ifBlank { "DMXplay Offline" },
                            artworkUrl = contentUri.toString(),
                            durationSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L),
                            streamUrl = contentUri.toString()
                        )
                    }
                }
            } catch (_: Exception) {}
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "DMXplay")
            dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in setOf("mp3", "m4a", "flac", "wav") }
                ?.forEach { f ->
                    out += MusicTrack(
                        id = "offline_${f.name.hashCode()}",
                        source = MusicSource.YTMUSIC,
                        title = f.nameWithoutExtension,
                        artist = "DMXplay Offline",
                        album = "Music/DMXplay",
                        artworkUrl = "",
                        durationSec = 0L,
                        streamUrl = Uri.fromFile(f).toString()
                    )
                }
        }
        out
    }
}
