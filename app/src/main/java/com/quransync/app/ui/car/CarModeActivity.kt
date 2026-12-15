package com.quransync.app.ui.car

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.quransync.app.R
import com.quransync.app.databinding.ActivityCarModeBinding
import com.quransync.app.player.PlayerState
import com.quransync.app.player.QuranPlayerManager
import com.quransync.core.data.QuranRepository
import com.quransync.core.model.RepeatMode
import com.quransync.core.model.Surah
import com.quransync.core.ui.QuranBackgroundHelper
import com.quransync.core.ui.QuranBackgroundTheme
import com.quransync.core.ui.QuranFontHelper
import com.quransync.core.ui.TajweedParser
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CarModeActivity : AppCompatActivity() {

    private lateinit var b: ActivityCarModeBinding
    private lateinit var playerManager: QuranPlayerManager
    private lateinit var repo: QuranRepository
    private var allSurahs: List<Surah> = emptyList()
    private var carTajweedMap: Map<Int, String> = emptyMap()
    private var carTajweedSurah: Int = -1
    private var carTranslatedAyahs: Map<Int, String> = emptyMap()
    private var carTranslatedKey: String = ""
    private var isUserSeeking = false
    private var isFullscreen = false

    private val handler = Handler(Looper.getMainLooper())
    private val hideHudRunnable = Runnable { b.carHudOverlay.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCarModeBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playerManager = QuranPlayerManager.get(this)
        repo = playerManager.repo

        setupBackNavigation()
        setupViews()
        applyBackgroundTheme(QuranBackgroundHelper.getTheme(playerManager.settings.backgroundTheme))
        observePlayerState()
        loadSurahs()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isFullscreen) {
                    toggleFullscreen(false)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun setupViews() {
        b.carTextArabic.typeface = QuranFontHelper.getTypeface(this, playerManager.settings.quranScriptFont)

        // Split Mode Main Driving Controls
        b.carBtnPlayPause.setOnClickListener { playerManager.togglePlay() }
        b.carBtnPrevAyah.setOnClickListener { playerManager.prevAyah() }
        b.carBtnNextAyah.setOnClickListener { playerManager.nextAyah() }
        b.carBtnPrevSurah.setOnClickListener { playerManager.prevSurah() }
        b.carBtnNextSurah.setOnClickListener { playerManager.nextSurah() }

        b.carBtnRepeat.setOnClickListener {
            val mode = playerManager.cycleRepeatMode()
            Toast.makeText(this, "Repeat: ${mode.name}", Toast.LENGTH_SHORT).show()
        }

        b.carBtnQuickSurah.setOnClickListener { showQuickSurahPicker() }
        b.carBtnExit.setOnClickListener { finish() }

        // Fullscreen, Settings & Artwork Header Triggers
        b.carBtnFullscreen.setOnClickListener { toggleFullscreen(true) }
        b.carBtnTheme.setOnClickListener { showBackgroundPicker() }
        b.carBtnSettings.setOnClickListener {
            startActivity(android.content.Intent(this, CarSettingsActivity::class.java))
        }
        b.carBtnExitFullscreenTop.setOnClickListener { toggleFullscreen(false) }

        // Tap on Ayah text/screen reveals HUD if in fullscreen, or enters fullscreen if in normal mode
        val onAyahAreaClick = View.OnClickListener {
            if (isFullscreen) {
                showHudTemporarily()
            } else {
                toggleFullscreen(true)
            }
        }
        b.carScrollView.setOnClickListener(onAyahAreaClick)
        b.carAyahContainer.setOnClickListener(onAyahAreaClick)
        b.carTextArabic.setOnClickListener(onAyahAreaClick)
        b.carTextTranslation.setOnClickListener(onAyahAreaClick)
        b.carDisplaySection.setOnClickListener(onAyahAreaClick)

        // Fullscreen Floating HUD Controls
        b.carHudBtnPlayPause.setOnClickListener {
            playerManager.togglePlay()
            showHudTemporarily()
        }
        b.carHudBtnPrevAyah.setOnClickListener {
            playerManager.prevAyah()
            showHudTemporarily()
        }
        b.carHudBtnNextAyah.setOnClickListener {
            playerManager.nextAyah()
            showHudTemporarily()
        }
        b.carHudBtnRepeat.setOnClickListener {
            val mode = playerManager.cycleRepeatMode()
            Toast.makeText(this, "Repeat: ${mode.name}", Toast.LENGTH_SHORT).show()
            showHudTemporarily()
        }
        b.carHudBtnTheme.setOnClickListener {
            cycleBackgroundArtwork()
        }
        b.carHudBtnQuickSurah.setOnClickListener {
            showQuickSurahPicker()
        }
        b.carHudBtnExitFullscreen.setOnClickListener {
            toggleFullscreen(false)
        }

        b.carSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val dur = playerManager.state.value.durationMs
                    if (dur > 0) {
                        val seekMs = (progress.toLong() * dur) / 1000L
                        b.carTimeCurrent.text = formatTime(seekMs)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserSeeking = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val dur = playerManager.state.value.durationMs
                val prog = seekBar?.progress ?: 0
                if (dur > 0) {
                    val seekMs = (prog.toLong() * dur) / 1000L
                    playerManager.seekToPosition(seekMs)
                }
                isUserSeeking = false
            }
        })
    }

    private fun toggleFullscreen(enabled: Boolean) {
        isFullscreen = enabled
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        if (enabled) {
            b.carHeaderRow.visibility = View.GONE
            b.carSurahInfoRow.visibility = View.GONE
            b.carDivider.visibility = View.GONE
            b.carControlsPanel.visibility = View.GONE
            b.carBtnExitFullscreenTop.visibility = View.GONE
            b.carTextArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, (playerManager.settings.carArabicFontSize + 8).coerceAtMost(68).toFloat())

            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

            showHudTemporarily()
            Toast.makeText(this, "Fullscreen Car Mode. Tap screen to reveal controls.", Toast.LENGTH_SHORT).show()
        } else {
            b.carHeaderRow.visibility = View.VISIBLE
            b.carSurahInfoRow.visibility = View.VISIBLE
            b.carDivider.visibility = View.VISIBLE
            b.carControlsPanel.visibility = View.VISIBLE
            b.carBtnExitFullscreenTop.visibility = View.GONE
            b.carTextArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, playerManager.settings.carArabicFontSize.toFloat())

            b.carHudOverlay.visibility = View.GONE
            handler.removeCallbacks(hideHudRunnable)

            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showHudTemporarily() {
        if (!isFullscreen) return
        b.carHudOverlay.visibility = View.VISIBLE
        handler.removeCallbacks(hideHudRunnable)
        handler.postDelayed(hideHudRunnable, 4000)
    }

    private fun applyBackgroundTheme(theme: QuranBackgroundTheme) {
        val res = theme.drawableRes
        if (res != null) {
            b.carBackgroundImageView.visibility = View.VISIBLE
            b.carBackgroundImageView.setImageResource(res)
        } else {
            b.carBackgroundImageView.visibility = View.GONE
        }

        // Dynamically adjust text contrast and typography depending on theme
        if (theme.isLight) {
            // Antique Illuminated Manuscript theme
            b.carBackgroundScrimView.setBackgroundColor(0x1A000000)
            b.carTextArabic.setTextColor(theme.textColorPrimary) // Deep charcoal
            b.carTextTranslation.setTextColor(theme.textColorSecondary) // Deep emerald
            b.carSurahTitle.setTextColor(theme.textColorPrimary)
            b.carReciterSubtitle.setTextColor(theme.accentColor)
            b.carBtnExitFullscreenTop.setColorFilter(theme.accentColor)
            b.carAyahCounterBadge.setTextColor(theme.accentColor)
        } else {
            // Dark & Night artworks or AMOLED Black
            b.carBackgroundScrimView.setBackgroundColor(if (res != null) 0x4D000000 else 0x00000000)
            b.carTextArabic.setTextColor(0xFFFFFFFF.toInt())
            b.carTextTranslation.setTextColor(getColor(R.color.car_text_secondary))
            b.carSurahTitle.setTextColor(getColor(R.color.car_text_primary))
            b.carReciterSubtitle.setTextColor(getColor(R.color.car_accent))
            b.carBtnExitFullscreenTop.setColorFilter(getColor(com.quransync.core.R.color.gold_bright))
            b.carAyahCounterBadge.setTextColor(getColor(com.quransync.core.R.color.gold_bright))
        }
    }

    private fun cycleBackgroundArtwork() {
        val next = QuranBackgroundHelper.getNextTheme(playerManager.settings.backgroundTheme)
        playerManager.settings.backgroundTheme = next.key
        applyBackgroundTheme(next)
        Toast.makeText(this, next.displayName, Toast.LENGTH_SHORT).show()
        showHudTemporarily()
    }

    private fun showBackgroundPicker() {
        val themes = QuranBackgroundHelper.allThemes
        val items = themes.map { "${it.displayName}\n${it.subtitle}" }.toTypedArray()
        val current = QuranBackgroundHelper.getTheme(playerManager.settings.backgroundTheme)
        val currentIdx = themes.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.choose_background))
            .setSingleChoiceItems(items, currentIdx) { dialog, which ->
                val chosen = themes[which]
                playerManager.settings.backgroundTheme = chosen.key
                applyBackgroundTheme(chosen)
                Toast.makeText(this, "Active: ${chosen.displayName}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && isFullscreen) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(hideHudRunnable)
    }

    private fun observePlayerState() {
        lifecycleScope.launch {
            playerManager.state.collectLatest { state ->
                updateCarUI(state)
            }
        }
    }

    private fun updateCarUI(state: PlayerState) {
        val surah = state.surah ?: return

        b.carSurahNumberBadge.text = surah.number.toString()
        b.carSurahTitle.text = "${surah.number}. ${surah.nameEnglish} (${surah.nameArabic})"
        b.carReciterSubtitle.text = "${state.reciter?.name ?: "Holy Quran"} • ${state.moshaf?.name ?: ""}"
        b.carAyahCounterBadge.text = "Ayah ${state.currentAyah} / ${surah.ayahCount}"

        // Find current Ayah text
        val s = playerManager.settings
        if (s.carShowTajweed && !s.carOnlyTranslation && carTajweedSurah != surah.number) {
            carTajweedSurah = surah.number
            lifecycleScope.launch {
                carTajweedMap = repo.tajweedAyahs(surah.number)
                updateCarUI(playerManager.state.value)
            }
        }
        val desiredTransId = s.carTranslationId
        val transCacheKey = "${surah.number}_$desiredTransId"
        if (desiredTransId.isNotBlank() && desiredTransId != s.translationId && carTranslatedKey != transCacheKey) {
            carTranslatedKey = transCacheKey
            lifecycleScope.launch {
                try {
                    val list = repo.ayahs(surah.number, desiredTransId)
                    carTranslatedAyahs = list.associate { it.number to it.translation }
                    updateCarUI(playerManager.state.value)
                } catch (_: Exception) {}
            }
        } else if (desiredTransId.isBlank() || desiredTransId == s.translationId) {
            carTranslatedAyahs = emptyMap()
            carTranslatedKey = ""
        }

        b.carTextArabic.visibility = if (s.carOnlyTranslation) View.GONE else View.VISIBLE
        b.carTextTranslation.visibility = if (s.carOnlyTranslation || s.carShowTranslation) View.VISIBLE else View.GONE
        b.carTextTranslation.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            if (s.carOnlyTranslation) (if (isFullscreen) 30f else 26f) else 19f
        )

        val activeAyah = state.ayahs.firstOrNull { it.number == state.currentAyah }
        if (activeAyah != null) {
            if (!s.carOnlyTranslation) {
                val isLight = QuranBackgroundHelper.getTheme(s.backgroundTheme).isLight
                val baseColor = b.carTextArabic.currentTextColor
                val tjRaw = if (s.carShowTajweed) carTajweedMap[activeAyah.number] else null
                val ssb = if (!tjRaw.isNullOrBlank()) {
                    TajweedParser.parse(tjRaw, baseColor, isLight)
                } else {
                    SpannableStringBuilder(activeAyah.arabic)
                }
                if (s.carWordByWordSync && state.currentWordIndex >= 0) {
                    applyCarKaraokeHighlight(ssb, state.currentWordIndex, !tjRaw.isNullOrBlank())
                }
                b.carTextArabic.text = ssb
            }
            val transText = carTranslatedAyahs[activeAyah.number]?.takeIf { it.isNotBlank() } ?: activeAyah.translation
            b.carTextTranslation.text = transText
        } else {
            b.carTextArabic.text = "سُورَةُ ${surah.nameArabic}"
            b.carTextTranslation.text = surah.translatedName
        }

        val playPauseRes = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        b.carBtnPlayPause.setImageResource(playPauseRes)
        b.carHudBtnPlayPause.setImageResource(playPauseRes)

        val repeatColor = getColor(
            when (state.repeatMode) {
                RepeatMode.OFF -> R.color.car_text_secondary
                RepeatMode.SURAH -> R.color.car_accent
                RepeatMode.AYAH -> com.quransync.core.R.color.gold_bright
            }
        )
        b.carBtnRepeat.setColorFilter(repeatColor)
        b.carHudBtnRepeat.setColorFilter(repeatColor)

        if (!isUserSeeking && state.durationMs > 0) {
            val progress = ((state.positionMs * 1000L) / state.durationMs).toInt()
            b.carSeekBar.progress = progress
            b.carTimeCurrent.text = formatTime(state.positionMs)
            b.carTimeTotal.text = formatTime(state.durationMs)
        }
    }

    override fun onResume() {
        super.onResume()
        val s = playerManager.settings
        if (s.carKeepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val fontSize = if (isFullscreen) (s.carArabicFontSize + 8).coerceAtMost(68) else s.carArabicFontSize
        b.carTextArabic.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize.toFloat())
        applyBackgroundTheme(QuranBackgroundHelper.getTheme(s.backgroundTheme))
        updateCarUI(playerManager.state.value)
    }

    private fun applyCarKaraokeHighlight(
        ssb: SpannableStringBuilder,
        activeWordIdx: Int,
        preserveTajweed: Boolean
    ) {
        val waqfOnly = Regex("^[\\u06D6-\\u06ED]+$")
        val wordMatches = Regex("\\S+").findAll(ssb.toString())
            .filter { !waqfOnly.matches(it.value) }
            .toList()
        if (wordMatches.isEmpty() || activeWordIdx !in wordMatches.indices) return

        val baseColor = b.carTextArabic.currentTextColor
        val upcomingColor = (baseColor and 0x00FFFFFF) or 0x88000000.toInt()
        val accentColor = getColor(R.color.car_accent)
        val pillBg = (accentColor and 0x00FFFFFF) or 0x3D000000

        for (i in wordMatches.indices) {
            val range = wordMatches[i].range
            when {
                i == activeWordIdx -> {
                    if (!preserveTajweed) {
                        ssb.setSpan(ForegroundColorSpan(accentColor), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    ssb.setSpan(BackgroundColorSpan(pillBg), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                i > activeWordIdx && !preserveTajweed -> {
                    ssb.setSpan(ForegroundColorSpan(upcomingColor), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }

    private fun loadSurahs() {
        lifecycleScope.launch {
            try {
                allSurahs = repo.surahs()
            } catch (_: Exception) {}
        }
    }

    private fun showQuickSurahPicker() {
        if (allSurahs.isEmpty()) return
        val names = allSurahs.map { "${it.number}. ${it.nameEnglish} (${it.nameArabic})" }.toTypedArray()
        val currentIdx = (playerManager.state.value.surah?.number ?: 1) - 1

        AlertDialog.Builder(this)
            .setTitle("Select Surah")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = allSurahs[which]
                playerManager.playSurah(chosen.number, 1)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // Hardware steering wheel and car stereo knob handling
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                playerManager.togglePlay()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                playerManager.resume()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                playerManager.pause()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                playerManager.nextAyah()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                playerManager.prevAyah()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                playerManager.nextAyah()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                playerManager.prevAyah()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER -> {
                playerManager.togglePlay()
                if (isFullscreen) showHudTemporarily()
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (isFullscreen) {
                    toggleFullscreen(false)
                    true
                } else {
                    super.onKeyDown(keyCode, event)
                }
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val m = totalSec / 60
        val s = totalSec % 60
        return "%02d:%02d".format(m, s)
    }
}
