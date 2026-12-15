package com.quransync.app.ui.main

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.quransync.app.R
import com.quransync.app.databinding.ActivityMainBinding
import com.quransync.app.player.PlayerState
import com.quransync.app.player.QuranPlayerManager
import com.quransync.app.ui.adapters.BookmarkAdapter
import com.quransync.app.ui.adapters.DownloadSurahAdapter
import com.quransync.app.ui.adapters.DownloadSurahItem
import com.quransync.app.ui.adapters.ReciterAdapter
import com.quransync.app.ui.adapters.SurahAdapter
import com.quransync.app.ui.car.CarModeActivity
import com.quransync.app.ui.player.PlayerActivity
import com.quransync.core.data.AppSettings
import com.quransync.core.data.QuranRepository
import com.quransync.core.model.Bookmark
import com.quransync.core.model.Moshaf
import com.quransync.core.model.Reciter
import com.quransync.core.model.Surah
import com.quransync.core.ui.AppThemeHelper
import com.quransync.core.ui.AppUiTheme
import com.quransync.core.ui.DarkModeOption
import com.quransync.core.ui.QuranBackgroundHelper
import com.quransync.core.ui.QuranBackgroundTheme
import com.quransync.core.ui.QuranScriptFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    enum class SurahFilter { ALL, MAKKI, MADANI, DOWNLOADED }
    enum class ReciterFilter { ALL, FAVORITES, QUA_SYNC, DOWNLOADED, CUSTOM }

    private lateinit var b: ActivityMainBinding
    private lateinit var playerManager: QuranPlayerManager
    private lateinit var repo: QuranRepository
    private lateinit var settings: AppSettings

    private lateinit var surahAdapter: SurahAdapter
    private lateinit var reciterAdapter: ReciterAdapter
    private lateinit var bookmarkAdapter: BookmarkAdapter
    private lateinit var downloadAdapter: DownloadSurahAdapter

    private var allSurahs: List<Surah> = emptyList()
    private var allReciters: List<Reciter> = emptyList()
    private var downloadedSurahIds: Set<Int> = emptySet()
    private var surahFilter = SurahFilter.ALL
    private var reciterFilter = ReciterFilter.ALL
    private var searchQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        playerManager = QuranPlayerManager.get(this)
        repo = playerManager.repo
        settings = playerManager.settings

        setupRecyclerViews()
        setupBottomNav()
        setupSearch()
        setupFilters()
        setupMiniPlayer()
        setupTopBar()
        setupSettings()
        applyAppTheme()

        observePlayerState()
        loadData()
    }

    override fun onResume() {
        super.onResume()
        updateOfflineButton()
        loadSavedAndDownloads()
    }

    private fun setupRecyclerViews() {
        // Surahs List
        surahAdapter = SurahAdapter(
            onClick = { surah ->
                playerManager.playSurah(surah.number, 1)
                openPlayerScreen()
            },
            onLongClick = { surah ->
                showSurahQuickDialog(surah)
            }
        )
        b.recyclerSurahs.layoutManager = LinearLayoutManager(this)
        b.recyclerSurahs.adapter = surahAdapter

        // Reciters List
        reciterAdapter = ReciterAdapter(
            activeMoshafId = settings.activeMoshafId,
            onSelect = { reciter, moshaf ->
                playerManager.setReciter(reciter, moshaf)
                b.headerActiveReciter.text = reciter.name
                Toast.makeText(this, "Active: ${reciter.name}", Toast.LENGTH_SHORT).show()
                refreshRecitersList()
            },
            onToggleFavorite = { reciter, _ ->
                val favs = settings.favoriteReciters.toMutableSet()
                if (favs.contains(reciter.id)) {
                    favs.remove(reciter.id)
                    Toast.makeText(this, "Removed from Favorites", Toast.LENGTH_SHORT).show()
                } else {
                    favs.add(reciter.id)
                    Toast.makeText(this, "★ Added to Favorites", Toast.LENGTH_SHORT).show()
                }
                settings.favoriteReciters = favs
                refreshRecitersList()
            }
        )
        b.recyclerReciters.layoutManager = LinearLayoutManager(this)
        b.recyclerReciters.adapter = reciterAdapter

        // Bookmarks List
        bookmarkAdapter = BookmarkAdapter(
            surahsMap = emptyMap(),
            onClick = { bm ->
                playerManager.playSurah(bm.surah, bm.ayah)
                openPlayerScreen()
            },
            onDelete = { bm ->
                lifecycleScope.launch {
                    repo.toggleBookmark(bm.surah, bm.ayah)
                    loadSavedAndDownloads()
                }
            }
        )
        b.recyclerBookmarks.layoutManager = LinearLayoutManager(this)
        b.recyclerBookmarks.adapter = bookmarkAdapter

        // Downloads List
        downloadAdapter = DownloadSurahAdapter { item ->
            handleDownloadAction(item)
        }
        b.recyclerDownloads.layoutManager = LinearLayoutManager(this)
        b.recyclerDownloads.adapter = downloadAdapter
    }

    private fun setupBottomNav() {
        b.bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_surahs -> showContainer(b.containerSurahs, "Search Surahs…")
                R.id.nav_reciters -> showContainer(b.containerReciters, "Search Reciters…")
                R.id.nav_saved -> {
                    showContainer(b.containerSaved, null)
                    loadSavedAndDownloads()
                }
                R.id.nav_downloads -> {
                    showContainer(b.containerDownloads, null)
                    loadSavedAndDownloads()
                }
                R.id.nav_settings -> showContainer(b.containerSettings, null)
            }
            true
        }
    }

    private fun showContainer(target: View, searchHint: String?) {
        b.containerSurahs.visibility = View.GONE
        b.containerReciters.visibility = View.GONE
        b.containerSaved.visibility = View.GONE
        b.containerDownloads.visibility = View.GONE
        b.containerSettings.visibility = View.GONE

        target.visibility = View.VISIBLE

        if (searchHint != null) {
            b.searchCard.visibility = View.VISIBLE
            b.searchEditText.hint = searchHint
        } else {
            b.searchCard.visibility = View.GONE
        }
    }

    private fun setupSearch() {
        b.searchEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim() ?: ""
                b.btnClearSearch.visibility = if (searchQuery.isNotEmpty()) View.VISIBLE else View.GONE
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        b.btnClearSearch.setOnClickListener {
            b.searchEditText.setText("")
        }
    }

    private fun setupFilters() {
        b.chipFilterAll.setOnClickListener { surahFilter = SurahFilter.ALL; applyFilters() }
        b.chipFilterMakki.setOnClickListener { surahFilter = SurahFilter.MAKKI; applyFilters() }
        b.chipFilterMadani.setOnClickListener { surahFilter = SurahFilter.MADANI; applyFilters() }
        b.chipFilterDownloaded.setOnClickListener { surahFilter = SurahFilter.DOWNLOADED; applyFilters() }
        b.chipMushaf1441.setOnClickListener {
            startActivity(Intent(this, com.quransync.app.ui.mushaf.MushafActivity::class.java))
        }
        b.chipBrowseJuz.setOnClickListener { showJuzPickerDialog() }
        b.chipSearchVerses.setOnClickListener { showVerseSearchDialog() }
        b.chipQuickKursi.setOnClickListener {
            playerManager.playSurah(2, 255)
            openPlayerScreen()
        }

        b.chipReciterAll.setOnClickListener { reciterFilter = ReciterFilter.ALL; applyFilters() }
        b.chipReciterFav.setOnClickListener { reciterFilter = ReciterFilter.FAVORITES; applyFilters() }
        b.chipReciterWordSync.setOnClickListener { reciterFilter = ReciterFilter.QUA_SYNC; applyFilters() }
        b.chipReciterDownloaded.setOnClickListener { reciterFilter = ReciterFilter.DOWNLOADED; applyFilters() }
        b.chipReciterCustom.setOnClickListener { reciterFilter = ReciterFilter.CUSTOM; applyFilters() }

        b.btnAddCustomReciter.setOnClickListener { showAddCustomReciterDialog() }

        findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefreshSurahs)
            ?.setOnRefreshListener { loadData() }
        findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefreshReciters)
            ?.setOnRefreshListener { loadData() }
    }

    private fun setupMiniPlayer() {
        b.miniPlayer.miniPlayerRoot.setOnClickListener {
            openPlayerScreen()
        }
        b.miniPlayer.miniBtnPlayPause.setOnClickListener {
            playerManager.togglePlay()
        }
        b.miniPlayer.miniBtnPrev.setOnClickListener {
            playerManager.prevAyah()
        }
        b.miniPlayer.miniBtnNext.setOnClickListener {
            playerManager.nextAyah()
        }
    }

    private fun setupTopBar() {
        b.btnCarMode.setOnClickListener {
            startActivity(Intent(this, CarModeActivity::class.java))
        }

        b.btnOfflineToggle.setOnClickListener {
            settings.offlineMode = !settings.offlineMode
            updateOfflineButton()
            loadData()
        }

        findViewById<View>(R.id.btnTabletOpenPlayer)?.setOnClickListener {
            openPlayerScreen()
        }
    }

    private fun updateOfflineButton() {
        if (settings.offlineMode) {
            b.btnOfflineToggle.text = getString(R.string.offline_mode_on)
            b.btnOfflineToggle.setTextColor(getColor(com.quransync.core.R.color.gold_bright))
        } else {
            b.btnOfflineToggle.text = "Online"
            b.btnOfflineToggle.setTextColor(getColor(com.quransync.core.R.color.accent_green))
        }
    }

    private fun setupSettings() {
        b.cardLaunchCarMode.setOnClickListener {
            startActivity(Intent(this, CarModeActivity::class.java))
        }

        b.btnSelectScriptFont.text = "Font: ${QuranScriptFont.fromKey(settings.quranScriptFont).displayName}"
        b.btnSelectScriptFont.setOnClickListener { showScriptFontPicker() }

        val currentBg = QuranBackgroundHelper.getTheme(settings.backgroundTheme)
        b.btnSelectBackgroundTheme.text = "Artwork: ${currentBg.displayName}"
        b.btnSelectBackgroundTheme.setOnClickListener { showBackgroundThemePicker() }

        val currentAppTheme = AppUiTheme.fromKey(settings.appTheme)
        b.btnSelectAppTheme.text = "App Theme: ${currentAppTheme.displayName}"
        b.btnSelectAppTheme.setOnClickListener { showAppThemePicker() }

        val currentDark = DarkModeOption.fromKey(settings.darkMode)
        b.btnSelectDarkMode.text = "Appearance: ${currentDark.displayName}"
        b.btnSelectDarkMode.setOnClickListener { showDarkModePicker() }

        b.switchDarkMode.isChecked = currentDark != DarkModeOption.LIGHT
        b.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            val target = if (isChecked) DarkModeOption.DARK else DarkModeOption.LIGHT
            settings.darkMode = target.key
            AppThemeHelper.applyNightMode(target.key)
            b.btnSelectDarkMode.text = "Appearance: ${target.displayName}"
            applyAppTheme()
        }

        b.textArabicFontSizeLabel.text = "Arabic Font Size: ${settings.arabicFontSize} sp"
        b.sliderArabicFontSize.value = settings.arabicFontSize.toFloat().coerceIn(28f, 56f)
        b.sliderArabicFontSize.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val size = value.toInt()
                settings.arabicFontSize = size
                b.textArabicFontSizeLabel.text = "Arabic Font Size: $size sp"
            }
        }

        b.switchShowTranslation.isChecked = settings.showTranslation
        b.switchShowTranslation.setOnCheckedChangeListener { _, isChecked ->
            settings.showTranslation = isChecked
        }

        b.btnSelectTranslation.text = "Translation: ${translationLabel(settings.translationId)}"
        b.btnSelectTranslation.setOnClickListener { showTranslationPicker() }

        b.btnSelectTafsir.text = "Tafsir: ${tafsirLabel(settings.tafsirId)}"
        b.btnSelectTafsir.setOnClickListener { showTafsirPicker() }

        b.btnQuranIdSync.setOnClickListener { showQuranIdSyncInfo() }

        b.switchWordByWord.isChecked = settings.showWordByWord
        b.switchWordByWord.setOnCheckedChangeListener { _, isChecked ->
            settings.showWordByWord = isChecked
        }

        b.switchTajweed.isChecked = settings.showTajweed
        b.switchTajweed.setOnCheckedChangeListener { _, isChecked ->
            settings.showTajweed = isChecked
        }

        b.switchWordSync.isChecked = settings.wordByWordSync
        b.switchWordSync.setOnCheckedChangeListener { _, isChecked ->
            settings.wordByWordSync = isChecked
        }

        b.switchAutoScroll.isChecked = settings.autoScroll
        b.switchAutoScroll.setOnCheckedChangeListener { _, isChecked ->
            settings.autoScroll = isChecked
        }

        b.switchAutoPlayNext.isChecked = settings.autoPlayNextSurah
        b.switchAutoPlayNext.setOnCheckedChangeListener { _, isChecked ->
            settings.autoPlayNextSurah = isChecked
        }

        b.switchBatterySaver.isChecked = settings.batterySaverAudioOnly
        b.switchBatterySaver.setOnCheckedChangeListener { _, isChecked ->
            settings.batterySaverAudioOnly = isChecked
            Toast.makeText(
                this,
                if (isChecked) "Battery Saver ON: Audio-only background playback" else "Battery Saver OFF: Full Mushaf sync",
                Toast.LENGTH_SHORT
            ).show()
        }

        b.btnCarSettings.setOnClickListener {
            startActivity(Intent(this, com.quransync.app.ui.car.CarSettingsActivity::class.java))
        }

        b.btnDownloadFullQuran.setOnClickListener { showFullQuranDownloadDialog() }
    }

    private fun observePlayerState() {
        lifecycleScope.launch {
            playerManager.state.collectLatest { state ->
                updateMiniPlayerUI(state)
            }
        }
    }

    private fun updateMiniPlayerUI(state: PlayerState) {
        val surah = state.surah
        if (surah != null) {
            b.miniPlayer.miniSurahNumber.text = surah.number.toString()
            b.miniPlayer.miniSurahTitle.text = surah.nameEnglish
            b.miniPlayer.miniAyahBadge.text = "Ayah ${state.currentAyah}"
            b.miniPlayer.miniReciterSubtitle.text = state.reciter?.name ?: "Holy Quran"
        } else {
            b.miniPlayer.miniSurahNumber.text = "1"
            b.miniPlayer.miniSurahTitle.text = "Al-Fatihah"
            b.miniPlayer.miniAyahBadge.text = "Ayah 1"
            b.miniPlayer.miniReciterSubtitle.text = state.reciter?.name ?: "Holy Quran"
        }

        b.miniPlayer.miniBtnPlayPause.setImageResource(
            if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        )
        b.miniPlayer.miniProgressBar.progress = state.progressPercent

        if (state.reciter != null) {
            b.headerActiveReciter.text = state.reciter.name
        }
    }

    private fun loadData() {
        val shimmer = findViewById<com.facebook.shimmer.ShimmerFrameLayout>(R.id.shimmerReciters)
        val swipeSurahs = findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefreshSurahs)
        val swipeReciters = findViewById<androidx.swiperefreshlayout.widget.SwipeRefreshLayout>(R.id.swipeRefreshReciters)
        if (allReciters.isEmpty()) {
            shimmer?.visibility = View.VISIBLE
            shimmer?.startShimmer()
        }
        lifecycleScope.launch {
            try {
                allSurahs = repo.surahs()
                downloadedSurahIds = repo.downloadedSurahs(settings.activeMoshafId)
                applyFilters()

                allReciters = repo.reciters()
                refreshRecitersList()
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Data load note: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                shimmer?.stopShimmer()
                shimmer?.visibility = View.GONE
                swipeSurahs?.isRefreshing = false
                swipeReciters?.isRefreshing = false
            }
        }
    }

    private fun applyFilters() {
        // Filter Surahs
        val q = searchQuery.lowercase()
        var filteredSurahs = allSurahs.filter { s ->
            if (q.isBlank()) true
            else s.nameEnglish.lowercase().contains(q) ||
                    s.nameArabic.contains(q) ||
                    s.number.toString() == q ||
                    s.translatedName.lowercase().contains(q)
        }

        filteredSurahs = when (surahFilter) {
            SurahFilter.ALL -> filteredSurahs
            SurahFilter.MAKKI -> filteredSurahs.filter { it.revelationPlace.equals("makkah", ignoreCase = true) }
            SurahFilter.MADANI -> filteredSurahs.filter { it.revelationPlace.equals("madinah", ignoreCase = true) }
            SurahFilter.DOWNLOADED -> filteredSurahs.filter { downloadedSurahIds.contains(it.number) }
        }

        surahAdapter.submit(filteredSurahs, downloadedSurahIds)

        // Filter Reciters
        refreshRecitersList()
    }

    private fun refreshRecitersList() {
        val q = searchQuery.lowercase()
        val favs = settings.favoriteReciters
        val downloadedMoshafIds = repo.downloadedMoshafIds()

        val pairs = mutableListOf<Pair<Reciter, Moshaf>>()
        for (r in allReciters) {
            for (m in r.moshafs) {
                pairs.add(r to m)
            }
        }

        var filtered = pairs.filter { (r, m) ->
            if (q.isBlank()) true
            else r.name.lowercase().contains(q) || m.name.lowercase().contains(q)
        }

        filtered = when (reciterFilter) {
            ReciterFilter.ALL -> filtered
            ReciterFilter.FAVORITES -> filtered.filter { (r, _) -> favs.contains(r.id) }
            ReciterFilter.QUA_SYNC -> filtered.filter { (_, m) -> m.hasWordSync || !m.quaSlug.isNullOrBlank() }
            ReciterFilter.DOWNLOADED -> filtered.filter { (_, m) -> downloadedMoshafIds.contains(m.id) }
            ReciterFilter.CUSTOM -> filtered.filter { (r, _) -> repo.isCustomReciter(r.id) }
        }

        // Sort: active first, then favorites, then alphabetical
        val sorted = filtered.sortedWith(compareByDescending<Pair<Reciter, Moshaf>> { (_, m) ->
            m.id == settings.activeMoshafId
        }.thenByDescending { (r, _) ->
            favs.contains(r.id)
        }.thenBy { (r, _) -> r.name })

        reciterAdapter.submit(sorted, favs, settings.activeMoshafId)
    }

    private fun loadSavedAndDownloads() {
        lifecycleScope.launch {
            val history = repo.lastHistory()
            if (history != null) {
                b.cardResumeHero.visibility = View.VISIBLE
                val s = allSurahs.firstOrNull { it.number == history.surah }
                b.resumeSurahTitle.text = "${history.surah}. ${s?.nameEnglish ?: "Surah"} • Ayah ${history.ayah}"
                b.cardResumeHero.setOnClickListener {
                    playerManager.playSurah(history.surah, history.ayah)
                    openPlayerScreen()
                }
            } else {
                b.cardResumeHero.visibility = View.GONE
            }

            // Bookmarks
            val bms = repo.bookmarks()
            val map = allSurahs.associateBy { it.number }
            bookmarkAdapter = BookmarkAdapter(
                surahsMap = map,
                onClick = { bm ->
                    playerManager.playSurah(bm.surah, bm.ayah)
                    openPlayerScreen()
                },
                onDelete = { bm ->
                    lifecycleScope.launch {
                        repo.toggleBookmark(bm.surah, bm.ayah)
                        loadSavedAndDownloads()
                    }
                }
            )
            b.recyclerBookmarks.adapter = bookmarkAdapter
            bookmarkAdapter.submit(bms)
            b.emptyBookmarksText.visibility = if (bms.isEmpty()) View.VISIBLE else View.GONE

            // Downloads
            val mId = settings.activeMoshafId
            val downloadedSet = repo.downloadedSurahs(mId)
            val currentReciter = allReciters.firstOrNull { it.id == settings.activeReciterId }
            b.downloadReciterName.text = "For ${currentReciter?.name ?: "Active Reciter"}"

            val usedMb = repo.totalStorageUsedBytes() / (1024 * 1024)
            b.storageUsedText.text = "Storage Used: $usedMb MB"

            val dlItems = allSurahs.map { s ->
                val isDl = downloadedSet.contains(s.number)
                val f = repo.localAudioFile(Moshaf(mId, "", "", emptySet()), s.number)
                val sizeStr = if (isDl && f.exists()) "(${f.length() / (1024 * 1024)} MB)" else null
                DownloadSurahItem(s, isDl, sizeStr)
            }
            downloadAdapter.submit(dlItems)
        }
    }

    private fun handleDownloadAction(item: DownloadSurahItem) {
        val mId = settings.activeMoshafId
        val moshaf = Moshaf(mId, "", "", emptySet())
        if (item.isDownloaded) {
            AlertDialog.Builder(this)
                .setTitle("Delete Surah Audio?")
                .setMessage("Remove downloaded audio for ${item.surah.nameEnglish}?")
                .setPositiveButton("Delete") { _, _ ->
                    repo.deleteDownload(moshaf, item.surah.number)
                    loadSavedAndDownloads()
                    Toast.makeText(this, "Deleted audio", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            lifecycleScope.launch {
                try {
                    Toast.makeText(this@MainActivity, "Downloading ${item.surah.nameEnglish}…", Toast.LENGTH_SHORT).show()
                    val targetMoshaf = allReciters.flatMap { it.moshafs }.firstOrNull { it.id == mId }
                        ?: Moshaf(mId, "Hafs", "https://server8.mp3quran.net/afs/", emptySet())
                    repo.downloadAudio(targetMoshaf, item.surah.number) { pct -> }
                    Toast.makeText(this@MainActivity, "Downloaded ${item.surah.nameEnglish}!", Toast.LENGTH_SHORT).show()
                    loadSavedAndDownloads()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openPlayerScreen() {
        startActivity(Intent(this, PlayerActivity::class.java))
    }

    private fun showSurahQuickDialog(surah: Surah) {
        AlertDialog.Builder(this)
            .setTitle("${surah.number}. ${surah.nameEnglish} (${surah.nameArabic})")
            .setMessage("Meaning: ${surah.translatedName}\nVerses: ${surah.ayahCount}\nRevelation: ${surah.revelationPlace}")
            .setPositiveButton("Recite") { _, _ ->
                playerManager.playSurah(surah.number, 1)
                openPlayerScreen()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun translationLabel(id: String): String = when (id) {
        "54" -> "Urdu (Maulana Junagarhi - Salafi)"
        "203" -> "English (Al-Hilali & Khan - Salafi)"
        else -> "English (Saheeh International)"
    }

    private fun tafsirLabel(id: String): String = when (id) {
        "160" -> "Ibn Kathir (Urdu)"
        "16" -> "Tafsir Muyassar (Arabic)"
        "91" -> "Tafsir Al-Sa'di (Arabic)"
        "168" -> "Ma'arif al-Qur'an (English)"
        else -> "Ibn Kathir (English)"
    }

    private fun showTafsirPicker() {
        val ids = arrayOf("169", "160", "168", "16", "91")
        val names = arrayOf(
            "Ibn Kathir (Abridged) — English",
            "Tafsir Ibn Kathir — Urdu",
            "Ma'arif al-Qur'an — English",
            "Tafsir Muyassar — Arabic",
            "Tafsir Al-Sa'di — Arabic"
        )
        val currentIdx = ids.indexOf(settings.tafsirId).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Choose Quran Tafsir")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                settings.tafsirId = ids[which]
                b.btnSelectTafsir.text = "Tafsir: ${tafsirLabel(ids[which])}"
                dialog.dismiss()
                Toast.makeText(this, "Selected: ${names[which]}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showJuzPickerDialog() {
        val juzList = repo.standardJuzs()
        val labels = juzList.map { j ->
            val sName = allSurahs.firstOrNull { it.number == j.startSurah }?.nameEnglish ?: "Surah ${j.startSurah}"
            "Juz ${j.juzNumber}  •  Starts at $sName (${j.startSurah}:${j.startAyah})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Jump to Juz (1–30)")
            .setItems(labels) { _, which ->
                val chosen = juzList[which]
                playerManager.playSurah(chosen.startSurah, chosen.startAyah)
                openPlayerScreen()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showVerseSearchDialog() {
        val input = android.widget.EditText(this).apply {
            hint = "Search Quran text or translation (e.g. mercy, sabr, 2:255)"
            setText(searchQuery)
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Search Holy Quran")
            .setView(box)
            .setPositiveButton("Search") { _, _ ->
                val q = input.text.toString().trim()
                if (q.isNotBlank()) runVerseSearch(q)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun runVerseSearch(query: String) {
        // Support direct verse key like "2:255"
        val keyMatch = Regex("^(\\d{1,3}):(\\d{1,3})$").matchEntire(query)
        if (keyMatch != null) {
            val s = keyMatch.groupValues[1].toIntOrNull() ?: 1
            val a = keyMatch.groupValues[2].toIntOrNull() ?: 1
            if (s in 1..114) {
                playerManager.playSurah(s, a)
                openPlayerScreen()
                return
            }
        }
        Toast.makeText(this, "Searching \"$query\"…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val results = repo.searchVerses(query)
            if (results.isEmpty()) {
                Toast.makeText(this@MainActivity, "No verses found for \"$query\"", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val labels = results.map { r ->
                val preview = (r.translationText.ifBlank { r.arabicText }).take(110)
                "${r.verseKey} — $preview"
            }.toTypedArray()
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Search Results (${results.size})")
                .setItems(labels) { _, which ->
                    val chosen = results[which]
                    playerManager.playSurah(chosen.surah, chosen.ayah)
                    openPlayerScreen()
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun showQuranIdSyncInfo() {
        AlertDialog.Builder(this)
            .setTitle("Quran.com Cloud Sync (Quran ID)")
            .setMessage(
                "Content API v4 (Chapters, Verses, Translations, Tafsir, Search, Word-by-Word) is active using your Quran Foundation Client ID.\n\n" +
                "To enable Quran ID Cloud Sync (syncing Bookmarks, Notes & Reading Streaks with quran.com), register the OAuth2 Redirect URI below in your Quran Foundation Developer Console app:\n\n" +
                "quransync://oauth2/callback"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun showTranslationPicker() {
        val ids = arrayOf("20", "54", "203")
        val names = arrayOf(
            "English — Saheeh International",
            "Urdu — Maulana Muhammad Junagarhi (Salafi)",
            "English — Al-Hilali & Muhsin Khan (Salafi)"
        )
        val currentIdx = ids.indexOf(settings.translationId).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Choose Quran Translation")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosenId = ids[which]
                settings.translationId = chosenId
                b.btnSelectTranslation.text = "Translation: ${translationLabel(chosenId)}"
                dialog.dismiss()
                Toast.makeText(this, "Selected: ${names[which]}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showScriptFontPicker() {
        val fonts = QuranScriptFont.values()
        val names = fonts.map { it.displayName }.toTypedArray()
        val currentIdx = fonts.indexOfFirst { it.key.equals(settings.quranScriptFont, ignoreCase = true) }.coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Choose Quran Script Font")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = fonts[which]
                settings.quranScriptFont = chosen.key
                b.btnSelectScriptFont.text = "Font: ${chosen.displayName}"
                dialog.dismiss()
                Toast.makeText(this, "Selected ${chosen.displayName}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyAppTheme() {
        val theme = AppUiTheme.fromKey(settings.appTheme)
        val c = theme.resolveColors(this, settings.darkMode)

        b.root.setBackgroundColor(c.bg)
        b.topBar.setBackgroundColor(c.surface)
        b.searchCard.setCardBackgroundColor(c.card)
        b.searchEditText.setTextColor(c.textPrimary)
        b.searchEditText.setHintTextColor(c.textSecondary)

        val navBg = if (c.isLight) c.surface else c.surface
        b.bottomNav.setBackgroundColor(navBg)
        val navStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val navIconColors = android.content.res.ColorStateList(navStates, intArrayOf(c.accent, c.textSecondary))
        val navTextColors = android.content.res.ColorStateList(navStates, intArrayOf(c.accent, c.textSecondary))
        b.bottomNav.itemIconTintList = navIconColors
        b.bottomNav.itemTextColor = navTextColors
        b.bottomNav.itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf((c.accent and 0x00FFFFFF) or 0x22000000)

        b.miniPlayer.miniPlayerRoot.setCardBackgroundColor(c.cardElevated)
        b.miniPlayer.miniSurahTitle.setTextColor(c.textPrimary)
        b.miniPlayer.miniReciterSubtitle.setTextColor(c.textSecondary)
        b.miniPlayer.miniSurahNumber.setTextColor(c.accent)
        b.miniPlayer.miniBtnPlayPause.setColorFilter(c.accent)
        b.miniPlayer.miniBtnNext.setColorFilter(c.textPrimary)

        b.appTitle.setTextColor(c.accent)
        b.headerActiveReciter.setTextColor(c.textSecondary)
        b.btnCarMode.setColorFilter(c.accent)
        window.statusBarColor = if (c.isLight) c.surface else c.bg
        window.navigationBarColor = navBg
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = c.isLight
            isAppearanceLightNavigationBars = c.isLight
        }

        // Theme Surah & Reciter filter chips so they never stay dark in Light mode
        val chipStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val chipBgList = android.content.res.ColorStateList(
            chipStates,
            intArrayOf((c.accent and 0x00FFFFFF) or 0x26000000, if (c.isLight) c.cardElevated else c.surface)
        )
        val chipTextList = android.content.res.ColorStateList(
            chipStates,
            intArrayOf(c.accent, c.textPrimary)
        )
        for (group in listOf(b.chipGroupSurahFilters, b.chipGroupReciters)) {
            for (i in 0 until group.childCount) {
                val chip = group.getChildAt(i) as? com.google.android.material.chip.Chip ?: continue
                chip.chipBackgroundColor = chipBgList
                chip.setTextColor(chipTextList)
            }
        }

        // Update Settings controls text colors
        b.btnSelectScriptFont.setTextColor(c.textPrimary)
        b.btnSelectAppTheme.setTextColor(c.textPrimary)
        b.btnSelectDarkMode.setTextColor(c.textPrimary)
        b.btnSelectBackgroundTheme.setTextColor(c.textPrimary)
        b.btnSelectTranslation.setTextColor(c.textPrimary)
        b.btnSelectTafsir.setTextColor(c.textPrimary)
        b.btnQuranIdSync.setTextColor(c.accent)
        b.textArabicFontSizeLabel.setTextColor(c.textSecondary)
        b.switchDarkMode.setTextColor(c.textPrimary)
        b.switchShowTranslation.setTextColor(c.textPrimary)
        b.switchWordByWord.setTextColor(c.textPrimary)
        b.switchTajweed.setTextColor(c.textPrimary)
        b.switchWordSync.setTextColor(c.textPrimary)
        b.switchAutoScroll.setTextColor(c.textPrimary)
        b.switchAutoPlayNext.setTextColor(c.textPrimary)
        b.switchBatterySaver.setTextColor(c.accent)

        // Update RecyclerView adapters
        surahAdapter.applyTheme(c)
        reciterAdapter.applyTheme(c)
        bookmarkAdapter.applyTheme(c)
        downloadAdapter.applyTheme(c)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            val flags = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (c.isLight && c.surface == 0xFFFFFFFF.toInt()) {
                flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
        }
    }

    private fun showAppThemePicker() {
        val themes = AppUiTheme.values()
        val names = themes.map { "${it.displayName}\n${it.description}" }.toTypedArray()
        val current = AppUiTheme.fromKey(settings.appTheme)
        val currentIdx = themes.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Choose App Theme")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = themes[which]
                settings.appTheme = chosen.key
                b.btnSelectAppTheme.text = "App Theme: ${chosen.displayName}"
                applyAppTheme()
                dialog.dismiss()
                Toast.makeText(this, "Theme: ${chosen.displayName}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDarkModePicker() {
        val options = DarkModeOption.values()
        val names = options.map { it.displayName }.toTypedArray()
        val current = DarkModeOption.fromKey(settings.darkMode)
        val currentIdx = options.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle("Appearance & Dark Mode")
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = options[which]
                settings.darkMode = chosen.key
                AppThemeHelper.applyNightMode(chosen.key)
                b.btnSelectDarkMode.text = "Appearance: ${chosen.displayName}"
                b.switchDarkMode.isChecked = chosen != DarkModeOption.LIGHT
                applyAppTheme()
                dialog.dismiss()
                Toast.makeText(this, "Appearance: ${chosen.displayName}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBackgroundThemePicker() {
        val themes = QuranBackgroundHelper.allThemes
        val names = themes.map { "${it.displayName}\n${it.subtitle}" }.toTypedArray()
        val current = QuranBackgroundHelper.getTheme(settings.backgroundTheme)
        val currentIdx = themes.indexOf(current).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.choose_background))
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = themes[which]
                settings.backgroundTheme = chosen.key
                b.btnSelectBackgroundTheme.text = "Artwork: ${chosen.displayName}"
                dialog.dismiss()
                Toast.makeText(this, "Active: ${chosen.displayName}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddCustomReciterDialog() {
        val inputName = android.widget.EditText(this).apply { hint = "Reciter Name (e.g. Local Voice)" }
        val inputMoshaf = android.widget.EditText(this).apply { hint = "Riwayah / Style (e.g. Warsh, Hafs)" }
        val inputPath = android.widget.EditText(this).apply { hint = "Local Folder Path (optional)" }

        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(50, 40, 50, 20)
            addView(inputName)
            addView(inputMoshaf)
            addView(inputPath)
        }

        AlertDialog.Builder(this)
            .setTitle("Add Custom Reciter")
            .setMessage("Add your own local Quran recordings or custom voice")
            .setView(container)
            .setPositiveButton("Add") { _, _ ->
                val name = inputName.text.toString().trim()
                val moshaf = inputMoshaf.text.toString().trim()
                val path = inputPath.text.toString().trim()
                if (name.isNotBlank()) {
                    repo.addCustomReciter(name, moshaf, path.ifBlank { null })
                    Toast.makeText(this, "Added custom reciter: $name", Toast.LENGTH_SHORT).show()
                    loadData()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showFullQuranDownloadDialog() {
        val mId = settings.activeMoshafId
        val moshaf = allReciters.flatMap { it.moshafs }.firstOrNull { it.id == mId }
            ?: Moshaf(mId, "Hafs", "https://server8.mp3quran.net/afs/", (1..114).toSet())

        AlertDialog.Builder(this)
            .setTitle("Download Full Quran?")
            .setMessage("Download all 114 surahs and timings for offline playback?\n\nReciter: ${b.headerActiveReciter.text}")
            .setPositiveButton("Start Download") { _, _ ->
                Toast.makeText(this, "Starting full Quran download in background…", Toast.LENGTH_LONG).show()
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        repo.downloadFullQuran(
                            moshaf = moshaf,
                            onProgress = { cur, tot, _, overall -> }
                        )
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Full Quran Download complete!", Toast.LENGTH_LONG).show()
                            loadSavedAndDownloads()
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@MainActivity, "Download error: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
