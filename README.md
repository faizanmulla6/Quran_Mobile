# QuranSync (Mobile, Tablet & Car Stereo)

**QuranSync** is a standalone, modern Quran reader and synchronized audio recitation app built with Kotlin, Material 3, AndroidX Media3 (ExoPlayer), Room Database, and Retrofit.

Optimized for **Android Mobile Smartphones**, **Android Tablets (Adaptive Two-Pane)**, and **Android Car Stereo Head Units (Android Automotive & In-Dash Units)**.

---

## Key Highlights & Improvements

- **100% Standalone App:** No separate mobile remote app needed. The phone, tablet, or car stereo is the primary reader, player, and downloader.
- **Modern Material 3 Interface:**
  - Modern bottom navigation bar with fluid tab transitions.
  - Emerald & Gold Islamic aesthetic, subtle card elevations, and custom Uthmani font typography.
  - Persistent bottom **Mini-Player** across all screens with progress bar, play/pause, next/prev, and 1-tap expansion to the full Mushaf player.
- **Adaptive Screen Form Factors:**
  - **Smartphones:** Vertical, one-handed friendly layout with bottom navigation, fast search, chip filters, and floating mini-player.
  - **Tablets (Two-Pane Layout):** Dual-pane master-detail layout (`layout-sw600dp`) featuring the Surah & Reciter index on the left, and the full interactive Mushaf reader on the right.
  - **Android Car Stereo / Head Units:** Dedicated **Car Stereo Mode** (`CarModeActivity`) with high-contrast AMOLED black theme, giant touch targets (70dp–92dp), glanceable Ayah text, and hardware steering wheel key controls.
    - **Full Screen Car Mode:** Immersive edge-to-edge fullscreen view with 52sp enlarged Quranic typography, floating driving-safe HUD overlay (auto-hides in 4s), tap-to-reveal gesture, and seamless back-navigation.
- **6 Inbuilt High-Resolution Vector Background Artworks:**
  - 🕋 **Holy Kaaba Night (Makkah Al-Mukarramah)** (`bg_img_kaaba_night.xml`) — Midnight atmosphere, gilded Kiswah belt, golden door, and glowing crescent.
  - 🕌 **Serene Madinah Green Dome (Al-Masjid an-Nabawi)** (`bg_img_madinah_dome.xml`) — Deep emerald dusk with the iconic Green Dome and Ottoman minarets.
  - 📜 **Antique Illuminated Mushaf (Light Manuscript Theme)** (`bg_img_mushaf_manuscript.xml`) — Warm antique ivory parchment with gilded gold borders; automatically shifts typography to deep charcoal and emerald.
  - 🌙 **Al-Quds Twilight Dome (Dome of the Rock)** (`bg_img_alquds_twilight.xml`) — Twilight sapphire blue with the Golden Octagonal Dome and arched colonnades.
  - 💠 **Celestial Arabesque Geometry (Girih Tiles)** (`bg_img_islamic_geometric.xml`) — Midnight teal/navy with intricate 8-pointed Islamic stars.
  - 🌌 **Celestial Night Sky & Stars (Surah Al-Mulk)** (`bg_img_celestial_dusk.xml`) — Cosmic midnight sky with constellations and luminous golden crescent.
- **Synchronized Ayah Recitation:**
  - Real-time ayah-by-ayah synchronized playback & highlighting with smooth auto-scroll.
  - Exact millisecond timestamps from MP3Quran API with smart estimation fallback.
  - Tap any verse in the reader to jump audio directly to that Ayah.
- **Background Playback & Car Steering Wheel Support:**
  - `QuranPlaybackService` runs as a foreground service with rich Media Notification and lockscreen controls.
  - Integrated `MediaSessionCompat` and `MediaButtonReceiver` catching car steering wheel buttons (`Next`, `Prev`, `Play/Pause`).
  - Audio focus management: automatically pauses or ducks volume during GPS voice navigation (Google Maps, Waze) or phone calls, then resumes smoothly.
  - Bluetooth AVRCP: broadcasts Surah Name, Reciter, and Album to car dashboards and digital instrument clusters.
- **Word-by-Word & Surah Context:**
  - Word-by-word Arabic vocabulary, English translation, and transliteration (powered by Quran Foundation).
  - Surah revelation background, historical context, and thematic summaries.
- **Offline Mode & Storage Manager:**
  - Download individual Surahs or the complete Quran (all 114 Surahs).
  - Offline Mode toggle disables all network requests and plays purely from local storage.
- **Custom Reciters & Audio Import:**
  - World-class reciters (Mishary Alafasy, Abdul Basit, Al-Sudais, Al-Shuraim, Al-Husary, Al-Ghamdi, Al-Muaiqly, Minshawi, etc.).
  - Add your own custom reciter with local audio folders or local MP3 files.

---

## Project Structure

```
QuranSync/
├── core/                         # Shared Data Layer & Sync Engine
│   ├── src/main/java/
│   │   └── com/quransync/core/
│   │       ├── api/             # Retrofit clients (MP3Quran, Quran.com, Quran Foundation)
│   │       ├── data/            # Room Database, DAOs, AppSettings, QuranRepository
│   │       ├── model/           # Surah, Ayah, Moshaf, Reciter, Timing, Bookmark, History
│   │       ├── sync/            # AyahSyncEngine (binary search) & TimingTools
│   │       └── ui/              # QuranFontHelper (Uthmani Hafs, Indo-Pak, Amiri Naskh)
│   └── src/main/res/            # Font (uthmanic_hafs.ttf), vector Islamic backgrounds, themes
│
└── app/                          # Mobile, Tablet & Car Stereo Application
    ├── src/main/java/
    │   └── com/quransync/app/
    │       ├── QuranApplication.kt
    │       ├── player/          # QuranPlayerManager & PlayerState
    │       ├── service/         # QuranPlaybackService & MediaNotificationHelper
    │       ├── ui/
    │       │   ├── main/        # MainActivity (5-tab navigation & mini-player)
    │       │   ├── player/      # PlayerActivity (Synchronized Mushaf reader)
    │       │   ├── car/         # CarModeActivity (Car stereo driver layout)
    │       │   └── adapters/    # SurahAdapter, ReciterAdapter, AyahAdapter, etc.
    └── src/main/res/
        ├── layout/              # Mobile layouts
        ├── layout-sw600dp/      # Tablet adaptive two-pane layouts
        └── menu/                # Bottom navigation menu
```

---

## How to Build & Run

1. Open **Android Studio** (Koala 2024.1+ or Ladybug).
2. Choose **Open** and select `D:\Android projects\Quransync`.
3. Let Gradle sync and download dependencies.
4. Run on:
   - Any Android phone or tablet (API 23+).
   - Any Android Car Stereo head unit or Android Automotive emulator.
