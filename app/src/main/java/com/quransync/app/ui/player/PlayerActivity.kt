package com.quransync.app.ui.player

import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import com.quransync.app.R
import com.quransync.app.databinding.ActivityPlayerBinding
import com.quransync.app.player.PlayerState
import com.quransync.app.player.QuranPlayerManager
import com.quransync.app.ui.adapters.AyahAdapter
import com.quransync.app.ui.car.CarModeActivity
import com.quransync.core.data.AppSettings
import com.quransync.core.data.QuranRepository
import com.quransync.core.model.AyahWord
import com.quransync.core.model.RepeatMode
import com.quransync.core.ui.AppUiTheme
import com.quransync.core.ui.QuranBackgroundHelper
import com.quransync.core.ui.QuranBackgroundTheme
import com.quransync.core.ui.QuranFontHelper
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class PlayerActivity : AppCompatActivity() {

    private lateinit var b: ActivityPlayerBinding
    private lateinit var playerManager: QuranPlayerManager
    private lateinit var repo: QuranRepository
    private lateinit var settings: AppSettings

    private lateinit var adapter: AyahAdapter
    private var isUserSeeking = false
    private var isFullscreen = false
    private var lastScrolledAyah = -1
    private var bookmarkedAyahs: Set<Int> = emptySet()
    private var wordsMap: Map<Int, List<AyahWord>> = emptyMap()
    private var tajweedMap: Map<Int, String> = emptyMap()
    private var wordMediaPlayer: MediaPlayer? = null

    private val handler = Handler(Looper.getMainLooper())
    private val hideHudRunnable = Runnable { b.hudOverlay.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playerManager = QuranPlayerManager.get(this)
        repo = playerManager.repo
        settings = playerManager.settings

        setupBackNavigation()
        setupAyahList()
        setupControls()
        setupFullscreenHud()
        applyBackgroundTheme(QuranBackgroundHelper.getTheme(settings.backgroundTheme))
        applyAppChromeTheme()
        applyBatterySaverMode()

        observeState()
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

    private fun setupAyahList() {
        adapter = AyahAdapter(
            onClick = { ayah ->
                playerManager.seekToAyah(ayah.number)
                if (isFullscreen) showHudTemporarily()
            },
            onLongClick = { ayah ->
                showAyahActionsDialog(ayah.number)
            }
        ).apply {
            arabicFontSizeSp = settings.arabicFontSize
            translationFontSizeSp = settings.translationFontSize
            showTranslation = settings.showTranslation
            showWordByWord = settings.showWordByWord
            showTajweed = settings.showTajweed
            isLightTheme = AppUiTheme.fromKey(settings.appTheme).resolveColors(this@PlayerActivity, settings.darkMode).isLight
            arabicTypeface = QuranFontHelper.getTypeface(this@PlayerActivity, settings.quranScriptFont)
        }

        b.recyclerAyahs.layoutManager = LinearLayoutManager(this)
        (b.recyclerAyahs.itemAnimator as? androidx.recyclerview.widget.SimpleItemAnimator)?.supportsChangeAnimations = false
        b.recyclerAyahs.adapter = adapter
    }

    private fun setupControls() {
        b.btnBack.setOnClickListener { finish() }

        b.btnPlayPause.setOnClickListener { playerManager.togglePlay() }
        b.btnPrevAyah.setOnClickListener { playerManager.prevAyah() }
        b.btnNextAyah.setOnClickListener { playerManager.nextAyah() }
        b.btnPrevSurah.setOnClickListener { playerManager.prevSurah() }
        b.btnNextSurah.setOnClickListener { playerManager.nextSurah() }

        b.btnRepeatMode.setOnClickListener {
            val mode = playerManager.cycleRepeatMode()
            Toast.makeText(this, "Repeat: ${mode.name}", Toast.LENGTH_SHORT).show()
        }

        b.btnPlaybackSpeed.setOnClickListener {
            val nextSpeed = when (playerManager.state.value.playbackSpeed) {
                1.0f -> 1.25f
                1.25f -> 1.5f
                1.5f -> 0.75f
                else -> 1.0f
            }
            playerManager.setPlaybackSpeed(nextSpeed)
            b.btnPlaybackSpeed.text = "${nextSpeed}x"
        }

        b.btnBookmarkAyah.setOnClickListener {
            val ayah = playerManager.state.value.currentAyah
            toggleBookmark(ayah)
        }

        b.btnWordByWord.setOnClickListener {
            settings.showWordByWord = !settings.showWordByWord
            adapter.showWordByWord = settings.showWordByWord
            adapter.notifyDataSetChanged()
            Toast.makeText(this, if (settings.showWordByWord) "Word-by-word ON" else "Word-by-word OFF", Toast.LENGTH_SHORT).show()
        }

        b.btnBatterySaver.setOnClickListener {
            settings.batterySaverAudioOnly = !settings.batterySaverAudioOnly
            applyBatterySaverMode()
            Toast.makeText(
                this,
                if (settings.batterySaverAudioOnly) "Battery Saver ON (Audio-Only)" else "Battery Saver OFF",
                Toast.LENGTH_SHORT
            ).show()
        }

        b.btnDisableBatterySaver.setOnClickListener {
            settings.batterySaverAudioOnly = false
            applyBatterySaverMode()
            // Reload current surah ayahs if they were skipped in audio-only mode
            val currentSurah = playerManager.state.value.surah?.number
            if (currentSurah != null && playerManager.state.value.ayahs.isEmpty()) {
                playerManager.playSurah(currentSurah, playerManager.state.value.currentAyah)
            }
        }

        b.btnCarModePlayer.setOnClickListener {
            startActivity(Intent(this, CarModeActivity::class.java))
        }

        b.btnSurahInfo.setOnClickListener {
            showSurahInfoModal()
        }

        b.btnTafsirPlayer.setOnClickListener {
            showTafsirDialog(playerManager.state.value.currentAyah)
        }

        b.btnBackgroundTheme.setOnClickListener {
            showBackgroundPicker()
        }

        b.btnFullscreen.setOnClickListener {
            toggleFullscreen(true)
        }

        b.playerSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val dur = playerManager.state.value.durationMs
                    if (dur > 0) {
                        val seekMs = (progress.toLong() * dur) / 1000L
                        b.textTimeCurrent.text = formatTime(seekMs)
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

    private fun setupFullscreenHud() {
        b.hudBtnPlayPause.setOnClickListener {
            playerManager.togglePlay()
            showHudTemporarily()
        }
        b.hudBtnPrevAyah.setOnClickListener {
            playerManager.prevAyah()
            showHudTemporarily()
        }
        b.hudBtnNextAyah.setOnClickListener {
            playerManager.nextAyah()
            showHudTemporarily()
        }
        b.hudBtnTheme.setOnClickListener {
            cycleBackgroundArtwork()
        }
        b.hudBtnExitFullscreen.setOnClickListener {
            toggleFullscreen(false)
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            playerManager.state.collectLatest { state ->
                updateUI(state)
            }
        }
    }

    private fun updateUI(state: PlayerState) {
        val surah = state.surah ?: return

        b.playerSurahTitle.text = "${surah.number}. ${surah.nameEnglish} • ${surah.nameArabic}"
        b.playerReciterSubtitle.text = "${state.reciter?.name ?: "Holy Quran"} (${state.moshaf?.name ?: ""})"
        b.batterySaverSurahText.text = "${surah.number}. ${surah.nameEnglish} • ${state.reciter?.name ?: "Holy Quran"}"
        b.textCurrentAyahNumber.text = "Ayah ${state.currentAyah} / ${surah.ayahCount}"

        b.badgeSyncMethod.text = if (state.isEstimatedTiming) {
            "⏱️ Smart Estimated Sync"
        } else {
            "⚡ Synced (Official Timings)"
        }

        b.btnPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        b.hudBtnPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )

        b.btnRepeatMode.setImageResource(R.drawable.ic_repeat)
        b.btnRepeatMode.setColorFilter(
            getColor(
                when (state.repeatMode) {
                    RepeatMode.OFF -> com.quransync.core.R.color.text_secondary
                    RepeatMode.SURAH -> com.quransync.core.R.color.gold
                    RepeatMode.AYAH -> com.quransync.core.R.color.gold_bright
                }
            )
        )

        b.btnPlaybackSpeed.text = "${state.playbackSpeed}x"

        if (!isUserSeeking && state.durationMs > 0) {
            val progress = ((state.positionMs * 1000L) / state.durationMs).toInt()
            b.playerSeekBar.progress = progress
            b.textTimeCurrent.text = formatTime(state.positionMs)
            b.textTimeTotal.text = formatTime(state.durationMs)
        }

        // Skip heavy ayah list rendering & auto-scroll when Battery Saver is ON
        if (settings.batterySaverAudioOnly) return

        // Check if surah ayahs need reloading
        if (adapter.itemCount != state.ayahs.size || adapter.itemCount == 0) {
            lifecycleScope.launch {
                bookmarkedAyahs = repo.bookmarkedAyahs(surah.number)
                wordsMap = repo.words(surah.number)
                tajweedMap = if (settings.showTajweed) repo.tajweedAyahs(surah.number) else emptyMap()
                adapter.submit(state.ayahs, state.currentAyah, bookmarkedAyahs, wordsMap, tajweedMap)
                updateBookmarkButton(state.currentAyah)
            }
        } else {
            adapter.updateCurrentAyah(state.currentAyah)
            adapter.updateWordHighlight(state.currentAyah, state.currentWordIndex)
            updateBookmarkButton(state.currentAyah)
        }

        // Auto-scroll to active Ayah smoothly
        if (settings.autoScroll && state.currentAyah != lastScrolledAyah) {
            lastScrolledAyah = state.currentAyah
            val targetIdx = (state.currentAyah - 1).coerceAtLeast(0)
            val scroller = object : LinearSmoothScroller(this) {
                override fun getVerticalSnapPreference(): Int = SNAP_TO_START
            }
            scroller.targetPosition = targetIdx
            b.recyclerAyahs.layoutManager?.startSmoothScroll(scroller)
        }
    }

    private fun applyAppChromeTheme() {
        val c = AppUiTheme.fromKey(settings.appTheme).resolveColors(this, settings.darkMode)
        b.playerTopBar.setBackgroundColor(c.surface)
        val bottomBg = c.surface
        b.playerBottomControls.setBackgroundColor(bottomBg)
        b.playerSurahTitle.setTextColor(if (c.isLight) c.textPrimary else c.accent)
        b.playerReciterSubtitle.setTextColor(c.textSecondary)
        b.btnBack.setColorFilter(c.textPrimary)
        b.btnBookmarkAyah.setColorFilter(c.accent)
        b.btnCarModePlayer.setColorFilter(c.accent)
        b.btnFullscreen.setColorFilter(c.textPrimary)
        b.btnPrevAyah.setColorFilter(c.textPrimary)
        b.btnNextAyah.setColorFilter(c.textPrimary)
        b.btnPlaybackSpeed.setTextColor(c.textPrimary)
        b.textTimeCurrent.setTextColor(c.textSecondary)
        b.textTimeTotal.setTextColor(c.textSecondary)
        window.statusBarColor = c.surface
        window.navigationBarColor = bottomBg
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = c.isLight
            isAppearanceLightNavigationBars = c.isLight
        }

        val bgTheme = QuranBackgroundHelper.getTheme(settings.backgroundTheme)
        if (bgTheme.drawableRes == null) {
            b.playerRootLayout.setBackgroundColor(c.bg)
        }
        adapter.themeCardColor = if (bgTheme.drawableRes == null) c.card else (c.card and 0x00FFFFFF) or 0xD9000000.toInt()
        adapter.themeCardElevatedColor = if (bgTheme.drawableRes == null) c.cardElevated else (c.cardElevated and 0x00FFFFFF) or 0xEB000000.toInt()
        adapter.isLightTheme = c.isLight
        adapter.themeAccentColor = c.accent
        adapter.themeTextPrimary = if (bgTheme.drawableRes != null && bgTheme.isLight) bgTheme.textColorPrimary else c.textPrimary
        adapter.themeTextSecondary = if (bgTheme.drawableRes != null && bgTheme.isLight) bgTheme.textColorSecondary else c.textSecondary
        adapter.notifyDataSetChanged()
    }

    private fun applyBatterySaverMode() {
        val enabled = settings.batterySaverAudioOnly
        if (enabled) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            b.recyclerAyahs.visibility = View.GONE
            b.batterySaverPanel.visibility = View.VISIBLE
            b.btnBatterySaver.setColorFilter(getColor(com.quransync.core.R.color.gold_bright))
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            b.recyclerAyahs.visibility = View.VISIBLE
            b.batterySaverPanel.visibility = View.GONE
            b.btnBatterySaver.setColorFilter(getColor(com.quransync.core.R.color.text_secondary))
        }
    }

    private fun updateBookmarkButton(ayahNumber: Int) {
        val isBm = bookmarkedAyahs.contains(ayahNumber)
        b.btnBookmarkAyah.setImageResource(
            if (isBm) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border
        )
    }

    private fun toggleBookmark(ayahNumber: Int) {
        val s = playerManager.state.value.surah?.number ?: return
        lifecycleScope.launch {
            val isNowBookmarked = repo.toggleBookmark(s, ayahNumber)
            bookmarkedAyahs = repo.bookmarkedAyahs(s)
            adapter.updateBookmarks(bookmarkedAyahs)
            updateBookmarkButton(ayahNumber)
            Toast.makeText(
                this@PlayerActivity,
                if (isNowBookmarked) "★ Ayah $ayahNumber bookmarked" else "Bookmark removed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun toggleFullscreen(enabled: Boolean) {
        isFullscreen = enabled
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)

        if (enabled) {
            b.playerTopBar.visibility = View.GONE
            b.playerBottomControls.visibility = View.GONE
            applyBackgroundTheme(QuranBackgroundHelper.getTheme(settings.backgroundTheme))
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            showHudTemporarily()
            Toast.makeText(this, "Fullscreen Mushaf mode. Tap screen to reveal controls.", Toast.LENGTH_SHORT).show()
        } else {
            b.playerTopBar.visibility = View.VISIBLE
            b.playerBottomControls.visibility = View.VISIBLE
            b.hudOverlay.visibility = View.GONE
            b.playerBackgroundImageView.visibility = View.GONE
            b.playerBackgroundScrimView.visibility = View.GONE
            handler.removeCallbacks(hideHudRunnable)
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun showHudTemporarily() {
        if (!isFullscreen) return
        b.hudOverlay.visibility = View.VISIBLE
        handler.removeCallbacks(hideHudRunnable)
        handler.postDelayed(hideHudRunnable, 3500)
    }

    private fun applyBackgroundTheme(theme: QuranBackgroundTheme) {
        val res = theme.drawableRes
        if (res != null && isFullscreen) {
            b.playerBackgroundImageView.visibility = View.VISIBLE
            b.playerBackgroundImageView.setImageResource(res)
            b.playerBackgroundScrimView.visibility = View.VISIBLE
            b.playerBackgroundScrimView.setBackgroundColor(if (theme.isLight) 0x1A000000 else 0x4D000000)
        } else {
            b.playerBackgroundImageView.visibility = View.GONE
            b.playerBackgroundScrimView.visibility = View.GONE
        }
    }

    private fun cycleBackgroundArtwork() {
        val next = QuranBackgroundHelper.getNextTheme(settings.backgroundTheme)
        settings.backgroundTheme = next.key
        applyBackgroundTheme(next)
        Toast.makeText(this, next.displayName, Toast.LENGTH_SHORT).show()
        showHudTemporarily()
    }

    private fun showBackgroundPicker() {
        val themes = QuranBackgroundHelper.allThemes
        val items = themes.map { "${it.displayName}\n${it.subtitle}" }.toTypedArray()
        val current = QuranBackgroundHelper.getTheme(settings.backgroundTheme)
        val currentIdx = themes.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.choose_background))
            .setSingleChoiceItems(items, currentIdx) { dialog, which ->
                val chosen = themes[which]
                settings.backgroundTheme = chosen.key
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
        wordMediaPlayer?.release()
        wordMediaPlayer = null
    }

    private fun showAyahActionsDialog(ayahNumber: Int) {
        val actions = arrayOf(
            "📖 Read Tafsir (Ayah $ayahNumber)",
            "🔊 Word-by-Word Pronunciation Audio",
            "🔖 Toggle Bookmark",
            "▶ Play from Ayah $ayahNumber"
        )
        AlertDialog.Builder(this)
            .setTitle("Ayah $ayahNumber Options")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> showTafsirDialog(ayahNumber)
                    1 -> showWordByWordAudioDialog(ayahNumber)
                    2 -> toggleBookmark(ayahNumber)
                    3 -> playerManager.seekToAyah(ayahNumber)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showTafsirDialog(ayahNumber: Int) {
        val s = playerManager.state.value.surah ?: return
        Toast.makeText(this, "Loading Tafsir for ${s.number}:$ayahNumber…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val tafsir = repo.tafsir(s.number, ayahNumber)
            val title = tafsir?.let { "${it.resourceName} (${it.verseKey})" }
                ?: "Tafsir (${s.number}:$ayahNumber)"
            val body = tafsir?.text ?: "Tafsir is unavailable offline or for this verse."
            AlertDialog.Builder(this@PlayerActivity)
                .setTitle(title)
                .setMessage(body)
                .setPositiveButton("Close", null)
                .show()
        }
    }

    private fun showWordByWordAudioDialog(ayahNumber: Int) {
        val words = wordsMap[ayahNumber]
        if (words.isNullOrEmpty()) {
            Toast.makeText(this, "Word-by-word data not available for this verse yet.", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = words.map { w ->
            val audioTag = if (!w.audioUrl.isNullOrBlank()) "🔊 " else ""
            val tr = if (w.transliteration.isNotBlank()) " [${w.transliteration}]" else ""
            "$audioTag${w.arabic}  —  ${w.translation}$tr"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Tap a Word to Hear Pronunciation (Ayah $ayahNumber)")
            .setItems(labels) { _, which ->
                val word = words[which]
                val url = word.audioUrl
                if (!url.isNullOrBlank()) {
                    playWordAudio(url)
                } else {
                    Toast.makeText(this, "No audio clip for ${word.arabic}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun playWordAudio(url: String) {
        try {
            wordMediaPlayer?.release()
            wordMediaPlayer = MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener {
                    it.release()
                    if (wordMediaPlayer === it) wordMediaPlayer = null
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Could not play word audio", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showSurahInfoModal() {
        val s = playerManager.state.value.surah ?: return
        lifecycleScope.launch {
            val info = repo.chapterInfo(s.number)
            val summary = info?.summary?.ifBlank { null }
                ?: "${s.nameEnglish} (${s.nameArabic}) is the ${s.number}th chapter of the Holy Quran, revealed in ${s.revelationPlace} with ${s.ayahCount} verses."

            AlertDialog.Builder(this@PlayerActivity)
                .setTitle("${s.number}. ${s.nameEnglish} (${s.nameArabic})")
                .setMessage(summary)
                .setPositiveButton("Close", null)
                .show()
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val m = totalSec / 60
        val s = totalSec % 60
        return "%02d:%02d".format(m, s)
    }
}
