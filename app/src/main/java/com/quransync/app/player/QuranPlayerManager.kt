package com.quransync.app.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.quransync.app.service.QuranPlaybackService
import com.quransync.core.data.AppSettings
import com.quransync.core.data.QuranRepository
import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahTiming
import com.quransync.core.model.History
import com.quransync.core.model.Moshaf
import com.quransync.core.model.Reciter
import com.quransync.core.model.RepeatMode
import com.quransync.core.model.Surah
import com.quransync.core.sync.AyahSyncEngine
import com.quransync.core.sync.TimingTools
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class QuranPlayerManager private constructor(context: Context) {

    companion object {
        @Volatile
        private var instance: QuranPlayerManager? = null

        fun get(context: Context): QuranPlayerManager =
            instance ?: synchronized(this) {
                instance ?: QuranPlayerManager(context.applicationContext).also { instance = it }
            }
    }

    private val appContext = context.applicationContext
    val repo = QuranRepository(appContext)
    val settings: AppSettings = repo.settings

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val handler = Handler(Looper.getMainLooper())

    private var exoPlayer: ExoPlayer? = null
    private var syncEngine: AyahSyncEngine? = null
    private var rawApiTimings: List<AyahTiming>? = null
    private var wordSegments: Map<Int, List<FloatArray>> = emptyMap()
    private var lastSyncDurationMs: Long = 0L
    private var pendingSeekAyah: Int = 1
    private var loadJob: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    var mediaSession: MediaSessionCompat? = null

    private val ticker = object : Runnable {
        override fun run() {
            onPlaybackTick()
            val delayMs = when {
                settings.batterySaverAudioOnly -> 1500L
                wordSegments.isNotEmpty() -> 60L
                else -> 150L
            }
            handler.postDelayed(this, delayMs)
        }
    }

    init {
        initExoPlayer()
        initMediaSession()
        restoreInitialState()
    }

    private fun initExoPlayer() {
        exoPlayer = ExoPlayer.Builder(appContext).build().apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> onPlayerReady()
                        Player.STATE_ENDED -> onPlayerEnded()
                        Player.STATE_BUFFERING -> {
                            _state.value = _state.value.copy(isBuffering = true)
                            updateMediaSessionState()
                        }
                        Player.STATE_IDLE -> {
                            _state.value = _state.value.copy(isBuffering = false)
                            updateMediaSessionState()
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(
                        isPlaying = isPlaying,
                        isBuffering = false
                    )
                    updateMediaSessionState()
                    if (isPlaying) {
                        handler.removeCallbacks(ticker)
                        handler.post(ticker)
                        startForegroundPlaybackService()
                    } else {
                        handler.removeCallbacks(ticker)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = error.localizedMessage ?: "Playback error"
                    )
                    updateMediaSessionState()
                }
            })
        }
    }

    private fun initMediaSession() {
        mediaSession = MediaSessionCompat(appContext, "QuranSyncMediaSession").apply {
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { togglePlay() }
                override fun onPause() { pause() }
                override fun onSkipToNext() { nextSurah() }
                override fun onSkipToPrevious() { prevSurah() }
                override fun onStop() { pause() }
                override fun onSeekTo(pos: Long) { seekToPosition(pos) }
            })
            isActive = true
        }
    }

    private fun updateMediaSessionState() {
        val player = exoPlayer ?: return
        val session = mediaSession ?: return
        val playbackState = when {
            _state.value.isBuffering -> PlaybackStateCompat.STATE_BUFFERING
            player.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            player.playbackState == Player.STATE_ENDED -> PlaybackStateCompat.STATE_STOPPED
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val actions = PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                PlaybackStateCompat.ACTION_SEEK_TO

        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(playbackState, player.currentPosition, _state.value.playbackSpeed)
                .build()
        )
    }

    private fun restoreInitialState() {
        scope.launch {
            try {
                val reciters = repo.reciters()
                val targetReciter = reciters.firstOrNull { it.id == settings.activeReciterId }
                    ?: reciters.firstOrNull()
                val targetMoshaf = targetReciter?.moshafs?.firstOrNull { it.id == settings.activeMoshafId }
                    ?: targetReciter?.moshafs?.firstOrNull()

                val surahs = repo.surahs()
                val initialSurah = surahs.firstOrNull { it.number == settings.activeSurah }
                    ?: surahs.firstOrNull()

                val repMode = try {
                    RepeatMode.valueOf(settings.defaultRepeatMode)
                } catch (_: Exception) {
                    RepeatMode.OFF
                }

                _state.value = _state.value.copy(
                    surah = initialSurah,
                    reciter = targetReciter,
                    moshaf = targetMoshaf,
                    currentAyah = settings.activeAyah,
                    repeatMode = repMode,
                    playbackSpeed = settings.playbackSpeed
                )
            } catch (_: Exception) {
            }
        }
    }

    fun playSurah(
        surahNumber: Int,
        startAyah: Int = 1,
        reciterOverride: Reciter? = null,
        moshafOverride: Moshaf? = null
    ) {
        loadJob?.cancel()
        loadJob = scope.launch {
            _state.value = _state.value.copy(isBuffering = true, errorMessage = null)
            try {
                val allSurahs = repo.surahs()
                val targetSurah = allSurahs.firstOrNull { it.number == surahNumber } ?: return@launch

                val allReciters = repo.reciters()
                val rawR = reciterOverride ?: _state.value.reciter
                    ?: allReciters.firstOrNull { it.id == settings.activeReciterId }
                    ?: allReciters.first()
                val r = repo.resolveReciterMoshafs(rawR)
                val m = if (moshafOverride != null && !moshafOverride.server.startsWith("way2quran://")) {
                    moshafOverride
                } else {
                    r.moshafs.firstOrNull { it.id == settings.activeMoshafId } ?: r.moshafs.first()
                }

                settings.activeSurah = surahNumber
                settings.activeAyah = startAyah
                settings.activeReciterId = r.id
                settings.activeMoshafId = m.id

                val ayahs = if (settings.batterySaverAudioOnly) emptyList() else repo.ayahs(surahNumber)
                val timings = if (settings.batterySaverAudioOnly) null else repo.apiTimings(surahNumber, m)
                rawApiTimings = timings
                wordSegments = if (!settings.batterySaverAudioOnly && settings.wordByWordSync &&
                    (m.hasWordSync || !m.quaSlug.isNullOrBlank() || m.server.startsWith("qua://"))
                ) {
                    repo.wordSegments(surahNumber, m)
                } else {
                    emptyMap()
                }
                lastSyncDurationMs = 0L
                pendingSeekAyah = startAyah
                syncEngine = null

                _state.value = _state.value.copy(
                    surah = targetSurah,
                    reciter = r,
                    moshaf = m,
                    ayahs = ayahs,
                    timings = timings ?: emptyList(),
                    isEstimatedTiming = timings == null,
                    currentAyah = startAyah
                )

                if (timings != null && timings.isNotEmpty()) {
                    syncEngine = AyahSyncEngine(timings)
                }

                val audioUrl = repo.resolveAudioUrl(m, surahNumber)

                val player = exoPlayer ?: return@launch
                player.setMediaItem(MediaItem.fromUri(audioUrl))
                player.playbackParameters = PlaybackParameters(_state.value.playbackSpeed)
                player.prepare()

                if (startAyah > 1 && syncEngine != null) {
                    val startPos = syncEngine?.startOf(startAyah) ?: 0L
                    player.seekTo(startPos)
                }

                player.play()
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = e.localizedMessage ?: "Failed to load recitation"
                )
            }
        }
    }

    private fun onPlayerReady() {
        val player = exoPlayer ?: return
        val dur = player.duration.coerceAtLeast(0L)
        _state.value = _state.value.copy(
            durationMs = dur,
            isBuffering = false
        )
        initSyncEngineIfReady(dur)
    }

    private fun initSyncEngineIfReady(dur: Long) {
        if (dur <= 0L || settings.batterySaverAudioOnly) return
        lastSyncDurationMs = dur
        val api = rawApiTimings
        if (!api.isNullOrEmpty()) {
            val validated = TimingTools.validate(api, dur)
            if (validated != null) {
                _state.value = _state.value.copy(timings = validated, isEstimatedTiming = false)
                syncEngine = AyahSyncEngine(validated)
                if (pendingSeekAyah > 1) {
                    exoPlayer?.seekTo(syncEngine?.startOf(pendingSeekAyah) ?: 0L)
                    pendingSeekAyah = 1
                }
                return
            }
        }
        val ayahs = _state.value.ayahs
        if (ayahs.isNotEmpty()) {
            val surahNo = _state.value.surah?.number ?: 1
            val hasBasmala = surahNo != 1 && surahNo != 9
            val estimated = repo.estimateTimings(ayahs, dur, hasBasmala)
            if (estimated.isNotEmpty()) {
                _state.value = _state.value.copy(timings = estimated, isEstimatedTiming = true)
                syncEngine = AyahSyncEngine(estimated)
                if (pendingSeekAyah > 1) {
                    exoPlayer?.seekTo(syncEngine?.startOf(pendingSeekAyah) ?: 0L)
                    pendingSeekAyah = 1
                }
            }
        }
    }

    private fun onPlaybackTick() {
        val player = exoPlayer ?: return
        if (!player.isPlaying) return

        val pos = player.currentPosition
        val dur = player.duration.coerceAtLeast(0L)
        val durationShifted = lastSyncDurationMs > 0 && kotlin.math.abs(dur - lastSyncDurationMs) > (dur * 0.03).toLong()
        if (dur > 0 && (syncEngine == null || _state.value.timings.isEmpty() || durationShifted)) {
            initSyncEngineIfReady(dur)
        }
        val engine = syncEngine

        var ayah = _state.value.currentAyah
        if (engine != null && dur > 0) {
            val detectedAyah = engine.ayahAt(pos)
            if (detectedAyah != ayah && detectedAyah in 1..(_state.value.surah?.ayahCount ?: 286)) {
                ayah = detectedAyah
                settings.activeAyah = ayah
                saveHistoryAsync(pos)
            }
        }

        // Compute active word index ONLY when real per-reciter word timestamps are available
        var wordIdx = -1
        if (engine != null && dur > 0 && settings.wordByWordSync && !_state.value.isEstimatedTiming) {
            val segs = wordSegments[ayah]
            val aStart = engine.startOf(ayah)
            val aEnd = engine.endOf(ayah)
            if (!segs.isNullOrEmpty() && aEnd > aStart) {
                val frac = ((pos - aStart).toFloat() / (aEnd - aStart).toFloat()).coerceIn(0f, 0.9999f)
                var best = -1
                for (i in segs.indices) {
                    val s = segs[i][0]
                    val e = segs[i][1]
                    if (s >= 0f && frac >= s && frac <= e) {
                        best = i
                        break
                    }
                    if (s >= 0f && frac >= s) {
                        best = i
                    }
                }
                wordIdx = if (best >= 0) best else 0
            }
        }

        // Ayah repeat mode check
        if (_state.value.repeatMode == RepeatMode.AYAH && engine != null) {
            val endMs = engine.endOf(ayah)
            if (endMs > 0 && pos >= endMs) {
                val startMs = engine.startOf(ayah)
                player.seekTo(startMs)
                return
            }
        }

        _state.value = _state.value.copy(
            positionMs = pos,
            durationMs = dur,
            currentAyah = ayah,
            currentWordIndex = wordIdx
        )
    }

    private fun onPlayerEnded() {
        when (_state.value.repeatMode) {
            RepeatMode.SURAH -> {
                exoPlayer?.seekTo(0)
                exoPlayer?.play()
            }
            RepeatMode.AYAH -> {
                val ayah = _state.value.currentAyah
                val startMs = syncEngine?.startOf(ayah) ?: 0L
                exoPlayer?.seekTo(startMs)
                exoPlayer?.play()
            }
            RepeatMode.OFF -> {
                if (settings.autoPlayNextSurah) {
                    nextSurah()
                } else {
                    _state.value = _state.value.copy(isPlaying = false, isBuffering = false)
                }
            }
        }
    }

    fun togglePlay() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
            }
            if (player.playbackState == Player.STATE_IDLE) {
                val s = _state.value.surah?.number ?: settings.activeSurah
                playSurah(s, _state.value.currentAyah)
            } else {
                player.play()
            }
        }
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun resume() {
        exoPlayer?.play()
    }

    fun seekToAyah(ayahNumber: Int) {
        val player = exoPlayer ?: return
        val count = _state.value.surah?.ayahCount ?: 286
        val target = ayahNumber.coerceIn(1, count)
        val pos = syncEngine?.startOf(target) ?: 0L
        player.seekTo(pos)
        _state.value = _state.value.copy(currentAyah = target, positionMs = pos)
        settings.activeAyah = target
        saveHistoryAsync(pos)
    }

    fun seekToPosition(positionMs: Long) {
        exoPlayer?.seekTo(positionMs)
        _state.value = _state.value.copy(positionMs = positionMs)
    }

    fun nextAyah() {
        seekToAyah(_state.value.currentAyah + 1)
    }

    fun prevAyah() {
        seekToAyah(_state.value.currentAyah - 1)
    }

    fun nextSurah() {
        val curr = _state.value.surah?.number ?: settings.activeSurah
        val next = if (curr >= 114) 1 else curr + 1
        playSurah(next, 1)
    }

    fun prevSurah() {
        val curr = _state.value.surah?.number ?: settings.activeSurah
        val prev = if (curr <= 1) 114 else curr - 1
        playSurah(prev, 1)
    }

    fun cycleRepeatMode(): RepeatMode {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.SURAH
            RepeatMode.SURAH -> RepeatMode.AYAH
            RepeatMode.AYAH -> RepeatMode.OFF
        }
        _state.value = _state.value.copy(repeatMode = next)
        settings.defaultRepeatMode = next.name
        return next
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.value = _state.value.copy(playbackSpeed = speed)
        settings.playbackSpeed = speed
        exoPlayer?.playbackParameters = PlaybackParameters(speed)
    }

    fun setReciter(reciter: Reciter, moshaf: Moshaf) {
        val s = _state.value.surah?.number ?: settings.activeSurah
        val ayah = _state.value.currentAyah
        playSurah(s, ayah, reciter, moshaf)
    }

    private fun saveHistoryAsync(positionMs: Long) {
        val s = _state.value.surah?.number ?: return
        val a = _state.value.currentAyah
        val mId = _state.value.moshaf?.id ?: 118
        scope.launch(Dispatchers.IO) {
            repo.saveHistory(History(s, a, positionMs, mId))
        }
    }

    private fun startForegroundPlaybackService() {
        try {
            val intent = Intent(appContext, QuranPlaybackService::class.java)
            appContext.startService(intent)
        } catch (_: Exception) {}
    }

    fun release() {
        handler.removeCallbacks(ticker)
        exoPlayer?.release()
        exoPlayer = null
        mediaSession?.release()
        mediaSession = null
    }
}
