package com.quransync.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.quransync.app.R
import com.quransync.app.player.PlayerState
import com.quransync.app.ui.main.MainActivity
import com.quransync.app.ui.player.PlayerActivity

object MediaNotificationHelper {

    const val CHANNEL_ID = "quran_playback_channel"
    const val NOTIFICATION_ID = 1001

    const val ACTION_PLAY = "com.quransync.app.ACTION_PLAY"
    const val ACTION_PAUSE = "com.quransync.app.ACTION_PAUSE"
    const val ACTION_TOGGLE_PLAY = "com.quransync.app.ACTION_TOGGLE_PLAY"
    const val ACTION_NEXT = "com.quransync.app.ACTION_NEXT"
    const val ACTION_PREV = "com.quransync.app.ACTION_PREV"
    const val ACTION_STOP = "com.quransync.app.ACTION_STOP"

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Quran Recitation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows current recitation playback and steering wheel/media controls"
                setShowBadge(false)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun buildNotification(
        context: Context,
        state: PlayerState,
        mediaSession: MediaSessionCompat?
    ): Notification {
        val surah = state.surah
        val title = if (surah != null) {
            "${surah.number}. ${surah.nameEnglish} • ${surah.nameArabic}"
        } else {
            "The Holy Quran"
        }
        val text = if (state.reciter != null) {
            "Ayah ${state.currentAyah} • ${state.reciter.name}"
        } else {
            "Recitation • Ayah ${state.currentAyah}"
        }

        val openIntent = Intent(context, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun createServiceAction(action: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, QuranPlaybackService::class.java).apply { this.action = action }
            return PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val prevIntent = createServiceAction(ACTION_PREV, 101)
        val toggleIntent = createServiceAction(ACTION_TOGGLE_PLAY, 102)
        val nextIntent = createServiceAction(ACTION_NEXT, 103)
        val stopIntent = createServiceAction(ACTION_STOP, 104)

        val playPauseIcon = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        val playPauseTitle = if (state.isPlaying) "Pause" else "Play"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_surahs)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(state.isPlaying)
            .addAction(R.drawable.ic_skip_previous, "Previous", prevIntent)
            .addAction(playPauseIcon, playPauseTitle, toggleIntent)
            .addAction(R.drawable.ic_skip_next, "Next", nextIntent)
            .addAction(R.drawable.ic_close, "Stop", stopIntent)

        val mediaStyle = MediaStyle()
            .setShowActionsInCompactView(0, 1, 2)
            .setShowCancelButton(true)
            .setCancelButtonIntent(stopIntent)

        if (mediaSession != null) {
            mediaStyle.setMediaSession(mediaSession.sessionToken)
        }

        builder.setStyle(mediaStyle)
        return builder.build()
    }
}
