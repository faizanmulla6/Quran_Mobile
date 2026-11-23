package com.quransync.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.quransync.app.player.QuranPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class QuranPlaybackService : Service(), AudioManager.OnAudioFocusChangeListener {

    private lateinit var playerManager: QuranPlayerManager
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var stateCollectJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        playerManager = QuranPlayerManager.get(this)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        MediaNotificationHelper.createNotificationChannel(this)

        stateCollectJob = serviceScope.launch {
            playerManager.state.collectLatest { state ->
                val notification = MediaNotificationHelper.buildNotification(
                    this@QuranPlaybackService,
                    state,
                    playerManager.mediaSession
                )
                startForeground(MediaNotificationHelper.NOTIFICATION_ID, notification)
                if (!state.isPlaying && !state.isBuffering) {
                    ServiceCompat.stopForeground(this@QuranPlaybackService, ServiceCompat.STOP_FOREGROUND_DETACH)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            MediaNotificationHelper.ACTION_TOGGLE_PLAY -> {
                if (playerManager.state.value.isPlaying) {
                    playerManager.pause()
                } else {
                    requestAudioFocus()
                    playerManager.resume()
                }
            }
            MediaNotificationHelper.ACTION_PLAY -> {
                requestAudioFocus()
                playerManager.resume()
            }
            MediaNotificationHelper.ACTION_PAUSE -> {
                playerManager.pause()
            }
            MediaNotificationHelper.ACTION_NEXT -> {
                playerManager.nextSurah()
            }
            MediaNotificationHelper.ACTION_PREV -> {
                playerManager.prevSurah()
            }
            MediaNotificationHelper.ACTION_STOP -> {
                playerManager.pause()
                abandonAudioFocus()
                stopForeground(true)
                stopSelf()
            }
            else -> {
                requestAudioFocus()
            }
        }
        return START_STICKY
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val playbackAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(this)
                .build()

            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                this,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }

        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(this)
        }
        hasAudioFocus = false
    }

    override fun onAudioFocusChange(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                playerManager.pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                if (playerManager.state.value.isPlaying) {
                    resumeOnFocusGain = true
                    playerManager.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Navigation prompt speaking, lower volume or temporarily pause
                if (playerManager.state.value.isPlaying) {
                    resumeOnFocusGain = true
                    playerManager.pause()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    playerManager.resume()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stateCollectJob?.cancel()
        abandonAudioFocus()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
