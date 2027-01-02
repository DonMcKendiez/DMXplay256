package com.example.music

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.local.MovieDatabase
import com.example.data.local.MusicHistoryEntity
import com.example.data.local.MusicLikedTrackEntity
import com.example.data.local.MusicPlaylistEntity
import com.example.data.local.MusicPlaylistTrackEntity
import com.example.data.model.MusicLyrics
import com.example.data.model.MusicSource
import com.example.data.model.MusicTrack
import com.example.data.network.LrcLibClient
import com.example.data.network.YtMusicNetworkClient
import com.google.common.util.concurrent.MoreExecutors
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class RepeatMode { OFF, ALL, ONE }

/**
 * Central music playback controller.
 * - Uses YouTube Music exclusively for all online music (zero wrong-song cross-provider fallbacks).
 * - Drives YouTube Music tracks via the exact videoId background embed (YouTubeAudioBridge),
 *   keeping the existing audio player UI completely intact.
 * - Keeps ExoPlayer exclusively for local offline audio files.
 * - Coordinates automatic pause/resume whenever in-app video playback starts and stops.
 */
object MusicPlayerController {
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var appContext: Context? = null
    private var exoPlayer: ExoPlayer? = null
    private var mediaControllerStarted = false
    private var progressJob: Job? = null
    private var resolveJob: Job? = null
    private var micWatchdogJob: Job? = null

    private var usingYouTubeEmbed = false
    private var pausedByVideo = false
    private var activeVideoSessions = 0
    private var wasPlayingBeforeMic = false
    private var userPausedDuringMic = false

    private val musicAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    private val _currentTrack = MutableStateFlow<MusicTrack?>(null)
    val currentTrack: StateFlow<MusicTrack?> = _currentTrack.asStateFlow()

    private val _queue = MutableStateFlow<List<MusicTrack>>(emptyList())
    val queue: StateFlow<List<MusicTrack>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _playingFromLabel = MutableStateFlow("YouTube Music")
    val playingFromLabel: StateFlow<String> = _playingFromLabel.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _lyrics = MutableStateFlow<MusicLyrics?>(null)
    val lyrics: StateFlow<MusicLyrics?> = _lyrics.asStateFlow()

    private val _isLyricsLoading = MutableStateFlow(false)
    val isLyricsLoading: StateFlow<Boolean> = _isLyricsLoading.asStateFlow()

    private val _syncOffsetMs = MutableStateFlow(0L)
    val syncOffsetMs: StateFlow<Long> = _syncOffsetMs.asStateFlow()

    private val _hasCustomLyrics = MutableStateFlow(false)
    val hasCustomLyrics: StateFlow<Boolean> = _hasCustomLyrics.asStateFlow()

    private val _micListeningActive = MutableStateFlow(false)
    val micListeningActive: StateFlow<Boolean> = _micListeningActive.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _wasPausedForVideoNotice = MutableStateFlow(false)
    val wasPausedForVideoNotice: StateFlow<Boolean> = _wasPausedForVideoNotice.asStateFlow()

    private val _autoSkipNotice = MutableStateFlow<String?>(null)
    val autoSkipNotice: StateFlow<String?> = _autoSkipNotice.asStateFlow()

    private val _requestedArtist = MutableStateFlow<String?>(null)
    val requestedArtist: StateFlow<String?> = _requestedArtist.asStateFlow()

    private var consecutiveAutoSkips = 0

    fun requestOpenArtist(artistName: String) {
        val clean = artistName.substringBefore("•").substringBefore(",").substringBefore("feat.").trim()
        if (clean.isNotBlank()) _requestedArtist.value = clean
    }

    fun clearRequestedArtist() {
        _requestedArtist.value = null
    }

    fun clearAutoSkipNotice() {
        _autoSkipNotice.value = null
    }

    init {
        YouTubeAudioBridge.listener = object : YouTubeAudioBridge.Listener {
            override fun onReady() {
                if (usingYouTubeEmbed && _currentTrack.value != null && !pausedByVideo && activeVideoSessions == 0) {
                    _currentTrack.value?.id?.takeIf { isLikelyYouTubeId(it) }?.let { vid ->
                        YouTubeAudioBridge.loadExactVideoId(vid, autoPlay = true)
                    }
                }
            }

            override fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean, ended: Boolean) {
                if (!usingYouTubeEmbed) return
                // Override transient OS/Chromium audio-focus pause while Mic Lyrics is active
                if (!isPlaying && !isBuffering && !ended &&
                    _micListeningActive.value && wasPlayingBeforeMic &&
                    !pausedByVideo && !userPausedDuringMic && activeVideoSessions == 0
                ) {
                    YouTubeAudioBridge.setVolume(100)
                    YouTubeAudioBridge.play()
                    _isPlaying.value = true
                    return
                }
                _isPlaying.value = isPlaying
                _isBuffering.value = isBuffering
                if (ended) handleTrackEnded()
            }

            override fun onProgress(positionMs: Long, durationMs: Long) {
                if (!usingYouTubeEmbed) return
                _positionMs.value = positionMs
                if (durationMs > 0L) _durationMs.value = durationMs
            }

            override fun onError(code: Int) {
                if (!usingYouTubeEmbed) return
                val track = _currentTrack.value ?: return
                if (code in listOf(2, 5, 101, 150, 153) && YouTubeAudioBridge.switchHostAndReload()) {
                    _isBuffering.value = true
                    _errorMessage.value = null
                    return
                }
                val ctx = appContext
                if (ctx != null && isLikelyYouTubeId(track.id)) {
                    _isBuffering.value = true
                    scope.launch {
                        val resolved = com.example.data.network.YouTubeMediaExtractor.resolveMediaStream(
                            context = ctx,
                            videoOrUrl = track.id,
                            format = com.example.data.network.DownloadFormatKind.M4A_BEST
                        )
                        if (resolved is com.example.data.network.MediaResolveResult.Success &&
                            _currentTrack.value?.id == track.id
                        ) {
                            usingYouTubeEmbed = false
                            YouTubeAudioBridge.stop()
                            val player = ensurePlayer(ctx)
                            val meta = MediaMetadata.Builder()
                                .setTitle(track.title)
                                .setArtist(track.artist)
                                .setAlbumTitle(track.album.ifBlank { _playingFromLabel.value })
                                .build()
                            val item = MediaItem.Builder()
                                .setUri(resolved.stream.directUrl)
                                .setMediaId("${track.source.id}_${track.id}")
                                .setMediaMetadata(meta)
                                .build()
                            player.setMediaItem(item)
                            player.prepare()
                            player.playWhenReady = true
                            _errorMessage.value = null
                        } else {
                            _isBuffering.value = false
                            _isPlaying.value = false
                            _errorMessage.value = "YouTube Music could not play \"${track.title}\" (error $code)."
                        }
                    }
                    return
                }
                _isBuffering.value = false
                _isPlaying.value = false
                _errorMessage.value = "YouTube Music could not play \"${track.title}\" (error $code)."
            }
        }
    }

    fun isLikelyYouTubeId(id: String): Boolean =
        id.matches(Regex("^[A-Za-z0-9_-]{11}$"))

    private fun isLocalTrack(track: MusicTrack): Boolean {
        val url = track.streamUrl.orEmpty()
        return url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")
    }

    fun getOrCreatePlayer(context: Context): ExoPlayer = ensurePlayer(context)

    private fun ensureMediaSessionBound(context: Context) {
        if (mediaControllerStarted) return
        mediaControllerStarted = true
        try {
            val sessionToken = SessionToken(
                context.applicationContext,
                ComponentName(context.applicationContext, MusicPlaybackService::class.java)
            )
            val future = MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
            future.addListener({
                try {
                    future.get()
                } catch (_: Exception) {
                    mediaControllerStarted = false
                }
            }, MoreExecutors.directExecutor())
        } catch (_: Exception) {
            mediaControllerStarted = false
        }
    }

    private fun ensurePlayer(context: Context): ExoPlayer {
        appContext = context.applicationContext
        ensureMediaSessionBound(context.applicationContext)
        exoPlayer?.let { return it }

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36")
            .setAllowCrossProtocolRedirects(true)
        val dataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(context.applicationContext, httpFactory)

        return ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(musicAudioAttributes, !_micListeningActive.value)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { player ->
                player.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        if (!usingYouTubeEmbed) _isPlaying.value = playing
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (usingYouTubeEmbed) return
                        _isBuffering.value = playbackState == Player.STATE_BUFFERING
                        if (playbackState == Player.STATE_READY && player.duration > 0) {
                            _durationMs.value = player.duration
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            handleTrackEnded()
                        }
                    }

                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        AudioEqualizerManager.attachToSession(context.applicationContext, audioSessionId)
                    }
                })
                AudioEqualizerManager.attachToSession(context.applicationContext, player.audioSessionId)
                exoPlayer = player
                startProgressLoop()
            }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                if (!usingYouTubeEmbed) {
                    exoPlayer?.let { p ->
                        _positionMs.value = p.currentPosition.coerceAtLeast(0L)
                        if (p.duration > 0) _durationMs.value = p.duration
                    }
                }
                delay(400)
            }
        }
    }

    /**
     * Called automatically when any video surface (movie, series, trailer, music video, IPTV) starts.
     * Temporarily pauses active music so audio never clashes with video.
     */
    fun pauseForVideo() {
        activeVideoSessions++
        _wasPausedForVideoNotice.value = false
        if (_isPlaying.value || _isBuffering.value) {
            pausedByVideo = true
            _wasPausedForVideoNotice.value = true
            if (usingYouTubeEmbed) {
                YouTubeAudioBridge.pause()
            } else {
                exoPlayer?.pause()
            }
            _isPlaying.value = false
        }
    }

    /**
     * Called automatically when the video surface exits or stops.
     * Resumes music seamlessly ONLY if music was actively playing before the video started.
     */
    fun resumeAfterVideo() {
        activeVideoSessions = (activeVideoSessions - 1).coerceAtLeast(0)
        if (activeVideoSessions == 0 && pausedByVideo && _currentTrack.value != null) {
            pausedByVideo = false
            _wasPausedForVideoNotice.value = false
            if (usingYouTubeEmbed) {
                _isBuffering.value = true
                YouTubeAudioBridge.play()
            } else {
                exoPlayer?.play()
            }
        }
    }

    fun playTrack(
        context: Context,
        track: MusicTrack,
        queueList: List<MusicTrack> = listOf(track),
        fromLabel: String = "YouTube Music"
    ) {
        val ctx = context.applicationContext
        ensurePlayer(ctx)
        // Starting music explicitly clears any stale video pause marker
        pausedByVideo = false
        _wasPausedForVideoNotice.value = false
        val normalizedQueue = if (queueList.any { it.id == track.id }) queueList else listOf(track) + queueList
        val idx = normalizedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _queue.value = normalizedQueue
        _currentIndex.value = idx
        _playingFromLabel.value = fromLabel
        startPlayingIndex(ctx, idx)
    }

    fun addToQueue(track: MusicTrack) {
        val list = _queue.value.toMutableList()
        if (list.none { it.id == track.id }) {
            list.add(track)
            _queue.value = list
            appContext?.let { ctx ->
                com.example.downloads.SmartDownloadManager.scheduleNextTwoCache(ctx, list, _currentIndex.value)
            }
        }
    }

    fun playNext(context: Context, track: MusicTrack) {
        if (_currentTrack.value == null) {
            playTrack(context, track)
            return
        }
        val list = _queue.value.toMutableList()
        val existingIdx = list.indexOfFirst { it.id == track.id }
        if (existingIdx >= 0) {
            if (existingIdx == _currentIndex.value) return
            val moved = list.removeAt(existingIdx)
            val adjCur = if (existingIdx < _currentIndex.value) _currentIndex.value - 1 else _currentIndex.value
            val insertAt = (adjCur + 1).coerceAtMost(list.size)
            list.add(insertAt, moved)
            _currentIndex.value = adjCur.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        } else {
            val insertAt = (_currentIndex.value + 1).coerceAtMost(list.size)
            list.add(insertAt, track)
        }
        _queue.value = list
        com.example.downloads.SmartDownloadManager.scheduleNextTwoCache(context.applicationContext, list, _currentIndex.value)
    }

    /**
     * Appends an entire playlist to the Now Playing queue (deduplicating existing track IDs).
     * Returns the count of newly added tracks.
     */
    fun addPlaylistToQueue(
        context: Context,
        tracks: List<MusicTrack>,
        fromLabel: String = "Playlist"
    ): Int {
        if (tracks.isEmpty()) return 0
        val current = _queue.value.toMutableList()
        val existingIds = current.map { it.id }.toMutableSet()
        val toAdd = tracks.filter { existingIds.add(it.id) }
        if (toAdd.isEmpty()) return 0
        if (_currentTrack.value == null) {
            _playingFromLabel.value = fromLabel
            playTrack(context, toAdd.first(), toAdd, fromLabel)
            return toAdd.size
        }
        current.addAll(toAdd)
        _queue.value = current
        com.example.downloads.SmartDownloadManager.scheduleNextTwoCache(
            context.applicationContext,
            current,
            _currentIndex.value
        )
        return toAdd.size
    }

    /**
     * Swaps/moves a track inside the live Now Playing queue while keeping currentIndex accurate.
     */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val list = _queue.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val cur = _currentIndex.value
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        val newCur = when {
            cur == fromIndex -> toIndex
            fromIndex < cur && toIndex >= cur -> cur - 1
            fromIndex > cur && toIndex <= cur -> cur + 1
            else -> cur
        }
        _queue.value = list
        _currentIndex.value = newCur.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        appContext?.let { ctx ->
            com.example.downloads.SmartDownloadManager.scheduleNextTwoCache(ctx, list, _currentIndex.value)
        }
    }

    fun moveQueueItemToNext(index: Int) {
        val list = _queue.value
        if (index !in list.indices) return
        val cur = _currentIndex.value
        if (index == cur) return
        val target = if (index < cur) cur else (cur + 1).coerceAtMost(list.lastIndex)
        moveQueueItem(index, target)
    }

    fun removeQueueItem(index: Int) {
        val list = _queue.value.toMutableList()
        if (index !in list.indices) return
        val cur = _currentIndex.value
        val removingCurrent = index == cur
        list.removeAt(index)
        if (list.isEmpty()) {
            _queue.value = emptyList()
            _currentIndex.value = 0
            _currentTrack.value = null
            _isPlaying.value = false
            YouTubeAudioBridge.stop()
            exoPlayer?.stop()
            return
        }
        val newCur = when {
            index < cur -> cur - 1
            removingCurrent -> cur.coerceAtMost(list.lastIndex)
            else -> cur
        }.coerceIn(0, list.lastIndex)
        _queue.value = list
        _currentIndex.value = newCur
        if (removingCurrent) {
            appContext?.let { startPlayingIndex(it, newCur) }
        }
    }

    fun playQueueIndex(context: Context, index: Int) {
        val list = _queue.value
        if (index !in list.indices) return
        ensurePlayer(context.applicationContext)
        pausedByVideo = false
        _wasPausedForVideoNotice.value = false
        startPlayingIndex(context.applicationContext, index)
    }

    private fun startPlayingIndex(context: Context, index: Int) {
        val list = _queue.value
        if (index !in list.indices) return
        val track = list[index]
        _currentIndex.value = index
        _currentTrack.value = track
        _positionMs.value = 0L
        _durationMs.value = track.durationSec * 1000L
        _errorMessage.value = null
        _isBuffering.value = true
        YouTubeAudioBridge.resetHostPreference()

        resolveJob?.cancel()
        resolveJob = scope.launch {
            launch(Dispatchers.IO) {
                try {
                    MovieDatabase.getDatabase(context).musicDao().recordHistory(
                        MusicHistoryEntity(
                            trackId = "${track.source.id}_${track.id}",
                            source = track.source.id,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            artworkUrl = track.artworkUrl,
                            durationSec = track.durationSec,
                            ownerUserId = com.example.data.preferences.PreferencesManager(context).activeUserId
                        )
                    )
                } catch (_: Exception) {}
            }

            launch { loadLyricsForTrack(track) }

            if (_queue.value.size <= 1 && isLikelyYouTubeId(track.id)) {
                launch {
                    val related = YtMusicNetworkClient.getUpNextAndLyricsId(track.id).first
                    if (related.isNotEmpty() && _currentTrack.value?.id == track.id) {
                        val merged = (_queue.value + related).distinctBy { it.id }
                        _queue.value = merged
                    }
                }
            }

            // Trigger nonstop background pre-download caching for the next 2 tracks in queue
            com.example.downloads.SmartDownloadManager.scheduleNextTwoCache(
                context = context,
                queue = _queue.value,
                currentIndex = index
            )

            // Prefer cached or saved offline audio file on disk for instant, gapless playback
            val cachedOrOfflinePath = com.example.downloads.SmartDownloadManager.getCachedAudioPath(context, track.id)
            if (isLocalTrack(track) || !cachedOrOfflinePath.isNullOrBlank()) {
                consecutiveAutoSkips = 0
                usingYouTubeEmbed = false
                YouTubeAudioBridge.stop()
                val streamUrl = if (!cachedOrOfflinePath.isNullOrBlank()) {
                    "file://$cachedOrOfflinePath"
                } else {
                    track.streamUrl.orEmpty()
                }
                val player = ensurePlayer(context)
                val resolvedArtworkUri = if (LocalMediaArtworkExtractor.isLocalSource(track.artworkUrl)) {
                    LocalMediaArtworkExtractor.getOrExtractArtworkUri(context, track.artworkUrl)
                } else {
                    track.artworkUrl.ifBlank { null }
                }
                val metadataBuilder = MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album.ifBlank { _playingFromLabel.value })
                if (!resolvedArtworkUri.isNullOrBlank()) {
                    metadataBuilder.setArtworkUri(Uri.parse(resolvedArtworkUri))
                }
                val mediaItem = MediaItem.Builder()
                    .setUri(streamUrl)
                    .setMediaId("${track.source.id}_${track.id}")
                    .setMediaMetadata(metadataBuilder.build())
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.playWhenReady = true
                return@launch
            }

            // If background pre-cache exhausted all retries and track is unavailable offline, auto-skip cleanly
            if (com.example.downloads.SmartDownloadManager.isFailedAfterRetries(track.id) &&
                index + 1 < _queue.value.size &&
                consecutiveAutoSkips < 3
            ) {
                consecutiveAutoSkips++
                _isBuffering.value = false
                _autoSkipNotice.value = "Skipped \"${track.title}\" after failed downloads."
                android.widget.Toast.makeText(
                    context,
                    "Skipped \"${track.title}\" — download failed",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                startPlayingIndex(context, index + 1)
                return@launch
            }

            // Online track: LOCK strictly to exact YouTube Music videoId via background embed
            val exactVideoId = when {
                isLikelyYouTubeId(track.id) -> track.id
                else -> {
                    val query = "${track.title} ${track.artist.substringBefore("•").substringBefore(",")}".trim()
                    YtMusicNetworkClient.search(query).first.firstOrNull { isLikelyYouTubeId(it.id) }?.id.orEmpty()
                }
            }

            if (exactVideoId.isBlank()) {
                _isBuffering.value = false
                if (index + 1 < _queue.value.size && consecutiveAutoSkips < 3) {
                    consecutiveAutoSkips++
                    _autoSkipNotice.value = "Skipped \"${track.title}\" — stream unavailable."
                    startPlayingIndex(context, index + 1)
                } else {
                    _errorMessage.value = "Could not find an exact YouTube Music match for \"${track.title}\"."
                }
                return@launch
            }

            consecutiveAutoSkips = 0
            // Pause ExoPlayer if it was running a local file previously
            exoPlayer?.pause()
            exoPlayer?.stop()
            usingYouTubeEmbed = true
            YouTubeAudioBridge.loadExactVideoId(exactVideoId, autoPlay = true)
            // Update current track ID if it came from a legacy saved playlist entry
            if (exactVideoId != track.id && _currentTrack.value?.id == track.id) {
                _currentTrack.value = track.copy(id = exactVideoId, source = MusicSource.YTMUSIC)
            }
        }
    }

    suspend fun resolvePlayableUrl(track: MusicTrack): String? {
        if (isLocalTrack(track)) return track.streamUrl
        return if (isLikelyYouTubeId(track.id)) {
            "https://www.youtube.com/watch?v=${track.id}"
        } else {
            YtMusicNetworkClient.resolveStreamUrl(track.id)
        }
    }

    fun getExactMusicVideoUrl(track: MusicTrack?): String? {
        if (track == null) return null
        if (isLikelyYouTubeId(track.id)) return "https://www.youtube.com/watch?v=${track.id}"
        return null
    }

    /**
     * Keeps music playing at FULL VOLUME while Mic Lyrics (SpeechRecognizer) is active.
     * - ExoPlayer: disables automatic audio focus pausing (handleAudioFocus = false).
     * - YouTube embed: arms an immediate auto-resume watchdog at volume 100%.
     * Restores standard audio focus handling when Mic Lyrics stops.
     */
    fun setMicListeningActive(active: Boolean) {
        val prev = _micListeningActive.value
        _micListeningActive.value = active
        if (active) {
            if (!prev) {
                wasPlayingBeforeMic = _isPlaying.value || _isBuffering.value
                userPausedDuringMic = false
            }
            exoPlayer?.let { player ->
                player.setAudioAttributes(musicAudioAttributes, false)
                player.volume = 1f
                if (wasPlayingBeforeMic && !pausedByVideo && !userPausedDuringMic && !usingYouTubeEmbed && !player.isPlaying) {
                    player.play()
                }
            }
            if (usingYouTubeEmbed && wasPlayingBeforeMic && !pausedByVideo && !userPausedDuringMic) {
                YouTubeAudioBridge.setVolume(100)
                YouTubeAudioBridge.play()
            }
            micWatchdogJob?.cancel()
            micWatchdogJob = scope.launch {
                while (isActive && _micListeningActive.value) {
                    if (wasPlayingBeforeMic && !pausedByVideo && !userPausedDuringMic && activeVideoSessions == 0 && _currentTrack.value != null) {
                        if (usingYouTubeEmbed) {
                            YouTubeAudioBridge.setVolume(100)
                            if (!_isPlaying.value) YouTubeAudioBridge.play()
                        } else {
                            exoPlayer?.let { p ->
                                p.volume = 1f
                                if (!p.isPlaying && p.playbackState != Player.STATE_ENDED) {
                                    p.play()
                                }
                            }
                        }
                    }
                    delay(350)
                }
            }
        } else {
            micWatchdogJob?.cancel()
            micWatchdogJob = null
            wasPlayingBeforeMic = false
            userPausedDuringMic = false
            exoPlayer?.setAudioAttributes(musicAudioAttributes, true)
        }
    }

    private suspend fun loadLyricsForTrack(track: MusicTrack) {
        _isLyricsLoading.value = true
        _lyrics.value = null
        val ctx = appContext
        val key = LyricsStorageAndParser.trackKey(track.source.id, track.id)

        // 1. Check persisted per-track custom lyrics FIRST (imported, uploaded, or pasted)
        val savedOffset = ctx?.let { LyricsStorageAndParser.loadSyncOffset(it, key) } ?: 0L
        if (_currentTrack.value?.id == track.id) _syncOffsetMs.value = savedOffset
        val saved = ctx?.let { LyricsStorageAndParser.loadCustomLyrics(it, key) }
        if (saved != null) {
            val parsed = LyricsStorageAndParser.parseAny(saved.rawContent, "saved${saved.format.extension}")
            if (_currentTrack.value?.id == track.id) {
                _lyrics.value = parsed.toMusicLyrics("${saved.sourceLabel} (Saved)")
                _syncOffsetMs.value = saved.syncOffsetMs
                _hasCustomLyrics.value = true
                _isLyricsLoading.value = false
            }
            return
        }

        if (_currentTrack.value?.id == track.id) _hasCustomLyrics.value = false

        // 2. Auto-fetch free synced lyrics from LRCLIB first
        var result = LrcLibClient.fetchLyrics(
            trackName = track.title,
            artistName = track.artist,
            cacheDir = ctx?.cacheDir,
            durationSec = track.durationSec
        )
        // 3. YouTube Music official lyrics tab fallback
        if (result == null && isLikelyYouTubeId(track.id)) {
            val lyricsId = YtMusicNetworkClient.getUpNextAndLyricsId(track.id).second
            result = lyricsId?.let { YtMusicNetworkClient.getLyrics(it) }
        }
        // 4. Existing AI listening notes fallback
        if (result == null && !isLocalTrack(track)) {
            result = fetchAiLyricsFallback(track)
        }
        if (_currentTrack.value?.id == track.id) {
            _lyrics.value = result
            _isLyricsLoading.value = false
        }
    }

    fun saveCustomLyrics(
        context: Context,
        track: MusicTrack,
        rawContent: String,
        sourceLabel: String,
        fileName: String = "",
        syncOffsetMs: Long = _syncOffsetMs.value
    ): ParsedLyrics {
        val key = LyricsStorageAndParser.trackKey(track.source.id, track.id)
        val parsed = LyricsStorageAndParser.parseAny(rawContent, fileName)
        val saved = LyricsStorageAndParser.saveCustomLyrics(
            context = context.applicationContext,
            trackKey = key,
            rawContent = rawContent,
            sourceLabel = sourceLabel,
            fileName = fileName,
            syncOffsetMs = syncOffsetMs
        )
        if (_currentTrack.value?.id == track.id) {
            _lyrics.value = parsed.toMusicLyrics("${saved.sourceLabel} (Saved)")
            _syncOffsetMs.value = saved.syncOffsetMs
            _hasCustomLyrics.value = true
            _isLyricsLoading.value = false
        }
        return parsed
    }

    fun updateSyncOffset(context: Context, track: MusicTrack, offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-15_000L, 15_000L)
        val key = LyricsStorageAndParser.trackKey(track.source.id, track.id)
        LyricsStorageAndParser.saveSyncOffset(context.applicationContext, key, clamped)
        if (_currentTrack.value?.id == track.id) {
            _syncOffsetMs.value = clamped
        }
    }

    fun resetCustomLyrics(context: Context, track: MusicTrack) {
        val key = LyricsStorageAndParser.trackKey(track.source.id, track.id)
        LyricsStorageAndParser.clearCustomLyrics(context.applicationContext, key)
        if (_currentTrack.value?.id == track.id) {
            _hasCustomLyrics.value = false
            _syncOffsetMs.value = 0L
            scope.launch { loadLyricsForTrack(track) }
        }
    }

    fun setLiveTranscribedLyrics(lines: List<String>) {
        if (lines.isEmpty()) return
        _lyrics.value = MusicLyrics(
            plainText = lines.joinToString("\n"),
            syncedLines = emptyList(),
            sourceLabel = "Live Speech-to-Text"
        )
        _isLyricsLoading.value = false
    }

    private suspend fun fetchAiLyricsFallback(track: MusicTrack): MusicLyrics? {
        val ctx = appContext ?: return null
        return try {
            val prompt = "No official lyrics are available for \"${track.title}\" by \"${track.artist}\". " +
                "Provide a concise, original 4-6 line summary of the song's themes, mood, and listening vibe (do NOT reproduce copyrighted lyrics)."
            val aiRes = com.example.ai.UnifiedAiService.generateText(
                context = ctx,
                prompt = prompt,
                maxOutputTokens = 260
            )
            if (aiRes != null && aiRes.text.isNotBlank()) {
                MusicLyrics(
                    plainText = aiRes.text,
                    syncedLines = emptyList(),
                    sourceLabel = if (aiRes.usedPersonalKey) "AI Notes (Your Key)" else "AI-Generated Notes"
                )
            } else null
        } catch (_: Exception) {
            null
        }
    }

    fun togglePlayPause(context: Context) {
        pausedByVideo = false
        _wasPausedForVideoNotice.value = false
        if (usingYouTubeEmbed) {
            if (_isPlaying.value) {
                userPausedDuringMic = true
                YouTubeAudioBridge.pause()
                _isPlaying.value = false
            } else {
                userPausedDuringMic = false
                wasPlayingBeforeMic = true
                YouTubeAudioBridge.setVolume(100)
                YouTubeAudioBridge.play()
                _isPlaying.value = true
            }
        } else {
            val player = exoPlayer ?: return
            if (player.isPlaying) {
                userPausedDuringMic = true
                player.pause()
            } else {
                userPausedDuringMic = false
                wasPlayingBeforeMic = true
                player.play()
            }
        }
    }

    fun pausePlayback() {
        pausedByVideo = false
        userPausedDuringMic = true
        if (usingYouTubeEmbed) {
            YouTubeAudioBridge.pause()
            _isPlaying.value = false
        } else {
            exoPlayer?.pause()
        }
    }

    fun seekTo(ms: Long) {
        val target = ms.coerceAtLeast(0L)
        if (usingYouTubeEmbed) {
            YouTubeAudioBridge.seekToMs(target)
        } else {
            exoPlayer?.seekTo(target)
        }
        _positionMs.value = target
    }

    fun seekBy(deltaMs: Long) {
        val maxDur = _durationMs.value.coerceAtLeast(0L)
        val target = (_positionMs.value + deltaMs).coerceIn(0L, if (maxDur > 0) maxDur else Long.MAX_VALUE)
        seekTo(target)
    }

    fun skipNext(context: Context) {
        val list = _queue.value
        if (list.isEmpty()) return
        val nextIndex = if (_shuffleEnabled.value && list.size > 1) {
            (list.indices - _currentIndex.value).random()
        } else {
            val next = _currentIndex.value + 1
            if (next < list.size) next else if (_repeatMode.value == RepeatMode.ALL) 0 else return
        }
        startPlayingIndex(context, nextIndex)
    }

    fun skipPrevious(context: Context) {
        if (_positionMs.value > 3_000L) {
            seekTo(0L)
            return
        }
        val prev = (_currentIndex.value - 1).coerceAtLeast(0)
        startPlayingIndex(context, prev)
    }

    private fun handleTrackEnded() {
        val ctx = appContext ?: return
        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                seekTo(0L)
                if (usingYouTubeEmbed) YouTubeAudioBridge.play() else exoPlayer?.play()
            }
            RepeatMode.ALL -> skipNext(ctx)
            RepeatMode.OFF -> {
                if (_currentIndex.value + 1 < _queue.value.size) {
                    skipNext(ctx)
                } else {
                    _isPlaying.value = false
                }
            }
        }
    }

    fun toggleShuffle() {
        _shuffleEnabled.value = !_shuffleEnabled.value
    }

    fun cycleRepeatMode() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }

    fun stop(context: Context) {
        resolveJob?.cancel()
        pausedByVideo = false
        _wasPausedForVideoNotice.value = false
        usingYouTubeEmbed = false
        YouTubeAudioBridge.stop()
        exoPlayer?.pause()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _isPlaying.value = false
        _isBuffering.value = false
        _currentTrack.value = null
    }

    fun toggleLike(context: Context, track: MusicTrack, currentlyLiked: Boolean) {
        scope.launch(Dispatchers.IO) {
            val dao = MovieDatabase.getDatabase(context).musicDao()
            val dbId = "${track.source.id}_${track.id}"
            if (currentlyLiked) {
                dao.unlikeTrack(dbId)
            } else {
                dao.likeTrack(
                    MusicLikedTrackEntity(
                        trackId = dbId,
                        source = track.source.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        artworkUrl = track.artworkUrl,
                        durationSec = track.durationSec,
                        ownerUserId = com.example.data.preferences.PreferencesManager(context).activeUserId
                    )
                )
            }
        }
    }

    fun createPlaylist(context: Context, name: String, initialTrack: MusicTrack? = null) {
        if (name.isBlank()) return
        scope.launch(Dispatchers.IO) {
            val dao = MovieDatabase.getDatabase(context).musicDao()
            val uid = com.example.data.preferences.PreferencesManager(context).activeUserId
            val id = dao.insertPlaylist(MusicPlaylistEntity(name = name.trim(), ownerUserId = uid))
            if (initialTrack != null) {
                dao.insertTrackIntoPlaylist(
                    MusicPlaylistTrackEntity(
                        playlistId = id,
                        trackId = "${initialTrack.source.id}_${initialTrack.id}",
                        source = initialTrack.source.id,
                        title = initialTrack.title,
                        artist = initialTrack.artist,
                        album = initialTrack.album,
                        artworkUrl = initialTrack.artworkUrl,
                        durationSec = initialTrack.durationSec
                    )
                )
            }
        }
    }

    fun toggleTrackInPlaylist(context: Context, playlistId: Long, track: MusicTrack, alreadyIn: Boolean) {
        scope.launch(Dispatchers.IO) {
            val dao = MovieDatabase.getDatabase(context).musicDao()
            val dbId = "${track.source.id}_${track.id}"
            if (alreadyIn) {
                dao.removeTrackFromPlaylist(playlistId, dbId)
            } else {
                dao.insertTrackIntoPlaylist(
                    MusicPlaylistTrackEntity(
                        playlistId = playlistId,
                        trackId = dbId,
                        source = track.source.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        artworkUrl = track.artworkUrl,
                        durationSec = track.durationSec
                    )
                )
            }
        }
    }

    fun renamePlaylist(context: Context, playlistId: Long, newName: String) {
        if (newName.isBlank()) return
        scope.launch(Dispatchers.IO) {
            MovieDatabase.getDatabase(context).musicDao().renamePlaylist(playlistId, newName.trim())
        }
    }

    fun deletePlaylist(context: Context, playlistId: Long) {
        scope.launch(Dispatchers.IO) {
            val dao = MovieDatabase.getDatabase(context).musicDao()
            dao.deleteAllTracksFromPlaylist(playlistId)
            dao.deletePlaylist(playlistId)
        }
    }

    fun removeFromHistory(context: Context, track: MusicTrack) {
        scope.launch(Dispatchers.IO) {
            val dbId = "${track.source.id}_${track.id}"
            MovieDatabase.getDatabase(context).musicDao().removeFromHistory(dbId)
        }
    }

    fun clearHistory(context: Context) {
        scope.launch(Dispatchers.IO) {
            MovieDatabase.getDatabase(context).musicDao().clearHistory()
        }
    }
}
