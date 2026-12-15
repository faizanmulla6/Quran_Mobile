package com.quransync.app.player

import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahTiming
import com.quransync.core.model.Moshaf
import com.quransync.core.model.Reciter
import com.quransync.core.model.RepeatMode
import com.quransync.core.model.Surah

data class PlayerState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val surah: Surah? = null,
    val currentAyah: Int = 1,
    val currentWordIndex: Int = -1,
    val reciter: Reciter? = null,
    val moshaf: Moshaf? = null,
    val ayahs: List<Ayah> = emptyList(),
    val timings: List<AyahTiming> = emptyList(),
    val isEstimatedTiming: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null
) {
    val progressPercent: Int
        get() = if (durationMs > 0) ((positionMs * 100) / durationMs).toInt() else 0
}
