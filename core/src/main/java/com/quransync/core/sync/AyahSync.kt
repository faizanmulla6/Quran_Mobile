package com.quransync.core.sync

import com.quransync.core.model.Ayah
import com.quransync.core.model.AyahTiming
import kotlin.math.max

/** Maps a playback position to the ayah being recited (binary search). */
class AyahSyncEngine(timings: List<AyahTiming>) {
    private val sorted = timings.sortedBy { it.startMs }

    fun ayahAt(positionMs: Long): Int {
        if (sorted.isEmpty()) return 1
        var lo = 0
        var hi = sorted.size - 1
        var ans = 0
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].startMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return sorted[ans].ayah
    }

    fun startOf(ayah: Int): Long = sorted.firstOrNull { it.ayah == ayah }?.startMs ?: 0L

    fun endOf(ayah: Int): Long = sorted.firstOrNull { it.ayah == ayah }?.endMs ?: 0L
}

object TimingTools {

    /**
     * Sanity-checks timings against the real audio duration. Accepts milliseconds,
     * converts seconds to milliseconds, and rejects data that clearly does not match
     * this audio file (returns null so the caller can estimate instead).
     */
    fun validate(timings: List<AyahTiming>, durationMs: Long): List<AyahTiming>? {
        if (timings.isEmpty() || durationMs <= 0) return null
        val lastEnd = timings.maxOf { it.endMs }
        val low = (durationMs * 0.5).toLong()
        val high = (durationMs * 1.5).toLong()
        val scale: Long = when {
            lastEnd in low..high -> 1L
            lastEnd * 1000 in low..high -> 1000L
            else -> return null
        }
        return timings.sortedBy { it.startMs }
            .map { AyahTiming(it.ayah, it.startMs * scale, it.endMs * scale) }
    }

    /**
     * Fallback when a reciter has no timing data: split the audio duration across
     * ayahs using spoken Arabic letter weights (ignoring diacritics), madd elongation,
     * per-ayah waqf/breath pause, and an optional Basmala intro for Surahs 2..114 (except 9).
     */
    fun estimate(
        ayahs: List<Ayah>,
        durationMs: Long,
        hasBasmalaIntro: Boolean = false
    ): List<AyahTiming> {
        if (ayahs.isEmpty() || durationMs <= 0) return emptyList()

        val introMs = if (hasBasmalaIntro && durationMs > 20_000L) 4_500L else 0L
        val effectiveDuration = (durationMs - introMs).coerceAtLeast(1L)

        val weights = ayahs.map { a ->
            var letterWeight = 0.0
            for (ch in a.arabic) {
                if (ch in '\u0621'..'\u064A' || ch == '\u0671') {
                    letterWeight += 1.0
                    // Long vowels / madd letters take slightly longer to recite
                    if (ch == 'ا' || ch == 'و' || ch == 'ي' || ch == 'ى' || ch == '\u0670') {
                        letterWeight += 0.45
                    }
                }
            }
            // Base pause/waqf weight per ayah so short ayahs aren't compressed to <1s
            max(1.0, letterWeight) + 8.0
        }

        val total = weights.sum()
        var cursor = 0.0
        return ayahs.mapIndexed { i, a ->
            val start = if (i == 0) 0L else introMs + (cursor / total * effectiveDuration).toLong()
            cursor += weights[i]
            val end = if (i == ayahs.lastIndex) {
                durationMs
            } else {
                introMs + (cursor / total * effectiveDuration).toLong()
            }
            AyahTiming(a.number, start, end.coerceAtLeast(start))
        }
    }
}
