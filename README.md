# 📖 Quranku

A mobile Android app for reading the Al-Quran with Indonesian and English translation.

## ✨ Features

### 🏠 Home Screen

- Dashboard with quick-access navigation grid (9 buttons)
- "Lanjut baca" hero card — shows last read surah, ayah range, and page; tap to resume
- Tilawah progress section — daily, weekly, and monthly reading stats with progress bars
- Dark mode support throughout

### 🕌 Mushaf Reader

- Page-by-page Quran display using Madinah mushaf images (604 pages)
- ⬅️ Right-to-left swipe navigation (matching Quran reading direction)
- 🌙 Dark reading mode with color-inverted page images
- 👆 Tap content area to toggle the top bar for immersive reading
- 🔄 Portrait and landscape orientation support with scroll for landscape

### 🌐 Translation

- 🇮🇩 Indonesian (Kemenag) translation
- 🇬🇧 English (Yusuf Ali) translation
- Toggle between mushaf page and inline translation with the globe icon
- Per-ayat display with Arabic Uthmani text + translation text
- Adjustable Arabic and translation font sizes
- Copy all translations for a page to clipboard
- Dark mode support for translation text

### 🎧 Audio Recitation

- **Single-ayat playback** — tap an ayat from the long-press context menu to play/stop
- **Range playback** — play a configurable range (from surat/ayat to surat/ayat)
  - Pre-filled with the current page's first and last ayat
  - Loop count selector (1–10×)
  - Live status banner showing current surat:ayat and loop progress
- **Multiple reciters** available:
  - Mishary Rashid Alafasy
  - Mahmoud K. Al-Hussary
  - Muhammad S. Al-Minshawi
  - Saad al-Ghamdi
- Audio clips downloaded and cached from everyayah.com
- Ayat highlight overlay on the mushaf page during playback

### 👆 Long-press Ayat Context Menu

- Long-press any ayat to reveal a floating action menu
- Actions: Play audio · View translation · Add/remove favorite · Ask ChatGPT
- ChatGPT integration: sends a tafsir prompt for the selected ayat
- Ayat highlighted on the page while the menu is open

### 🧭 Navigation

- **🔢 Go to** — synced Page / Surat / Ayat fields; entering any field auto-fills the others
  - Surat name autocomplete with inline suggestion list (keyboard stays visible)
  - Validates ayat range per surah
- **📋 Surat / Juz browser** — interleaved list for quick navigation
- **🔍 Search** — full-text search across translations (Indonesian or English)
- **🕐 Last Read** — history of recently visited pages with timestamps

### 🔖 Bookmarks

- **Tilawah bookmark** — tracks recitation progress; moving forward records a reading event
- **User bookmarks** — up to 4 named bookmarks per user
- Bookmark checklist sheet — quickly set or move bookmarks to the current page
- Bookmarks list screen — navigate, rename, or delete bookmarks
- Reading statistics integration — Tilawah forward advances drive daily/weekly/monthly stats

### ⭐ Favorites

- Save individual ayats as favorites with a custom label
- Favorites list screen — tap to navigate to the ayat, rename or delete entries
- Add from long-press context menu on any ayat

### ⚙️ Settings

- **Translation**: Indonesian (Kemenag) or English (Yusuf Ali)
- **Appearance**: dark mode toggle
- **Font size**: independent sliders for Arabic text (10–36 sp) and translation text (10–36 sp)
- **Audio**: reciter selection dropdown
- **Progres Tilawah**: configurable daily page target
- **Orientation**: lock screen orientation, toggle portrait/landscape

### ℹ️ About

- App version info and description
- Contact email
- Clickable attribution links for data sources (Arabic text, translations, audio, icons)

### 💡 Other

- 📊 Reading statistics (daily / weekly / monthly pages read vs target)
- Mushaf edition selector
- Snackbar notifications for page boundaries, load errors, and actions
- Persistent last-read page restored on next launch

---

## 🛠️ Tech Stack

- **💻 Language**: Kotlin
- **🎨 UI**: Jetpack Compose + Material 3
- **🏗️ Architecture**: MVVM with manual DI
- **💾 Persistence**: Room (bookmarks, favorites, statistics, last-read history), DataStore Preferences (settings)
- **🖼️ Image loading**: Coil
- **⚡ Async**: Kotlin Coroutines + Flow
- **🧪 Testing**: JUnit 5, Kotest (property-based testing)

---

## 📁 Project Structure

```
app/src/main/
├── java/com/quranku/app/
│   ├── data/           # Repository implementations, Room DAOs, DataStore
│   ├── domain/         # Models, repository interfaces, business logic
│   ├── ui/
│   │   ├── screens/    # Compose screens and sheets
│   │   └── theme/      # Material theme, dark reading mode
│   └── viewmodel/      # ViewModels and UI state models
├── assets/
│   ├── quran_index.json        # Surat/ayat/page index
│   ├── arabic.json             # Arabic Uthmani text
│   ├── translations.db         # Bundled translation database
│   ├── files/mushaf/           # Mushaf page images (copied at build)
│   └── files/bbox/             # Ayat bounding-box data for long-press detection
└── res/                        # Resources (icons, strings, themes)

files/                  # Source assets (mushaf images, translations, designs)
```

---

## 🚀 Build

The project uses Gradle with Kotlin DSL. Mushaf images and translation files are copied from `files/` into the app assets during the `preBuild` phase.

```bash
./gradlew assembleDebug
```

📋 Requires:

- ☕ JDK 17
- 📱 Android SDK (compileSdk 35, minSdk 26)
- 📲 Minimum Android version: **Android 8.0 (Oreo)** — API level 26
