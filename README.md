# 📖 Quranku

A mobile Android app for reading the Al-Quran with Indonesian (Kemenag) translation.

## ✨ Features

### 🕌 Mushaf Reader

- Page-by-page Quran display using Madinah mushaf images (604 pages)
- ⬅️ Right-to-left swipe navigation (matching Quran reading direction)
- 🌙 Dark reading mode with color-inverted page images
- 👆 Tap content area to toggle the top bar for immersive reading
- 🔄 Portrait and landscape orientation support

### 🌐 Translation

- 🇮🇩 Indonesian Kemenag translation displayed inline (replaces page image)
- 🔀 Toggle between mushaf page and translation with the globe icon
- 📝 Per-ayat translation with header format: Arabic surah name + ayat number (e.g., "Al-Baqara 5")
- 🌙 Dark mode support for translation text

### 🧭 Navigation

- **🔢 Go to** — Unified navigation with synced Page / Surat / Ayat fields
  - Enter a page number to auto-fill surat and ayat
  - Enter surat + ayat to auto-fill page number
  - ✅ Validates ayat range per surah
- **📋 Surat / Juz browser** — Interleaved list for quick navigation
- **🔍 Search** — Full-text search across Indonesian translations

### 🔖 Bookmarks

- 📌 Dynamic bookmark (reading progress marker)
- 📑 Static bookmarks (named, multiple)
- 🎧 Tilawah bookmark (recitation tracker)

### ⚙️ Settings

- 🔒 Lock screen orientation (prevent auto-rotation)
- 📐 Landscape orientation mode
- 🌙 Dark reading mode toggle
- 📚 Mushaf edition selector

### 💡 Other

- 📊 Reading statistics
- ℹ️ Page/Juz/Surat info in top bar
- 🔔 Snackbar notifications for page boundaries and errors

## 🛠️ Tech Stack

- **💻 Language**: Kotlin
- **🎨 UI**: Jetpack Compose + Material 3
- **🏗️ Architecture**: MVVM with manual DI
- **💾 Persistence**: Room (bookmarks, statistics), DataStore Preferences (settings)
- **🖼️ Image loading**: Coil
- **⚡ Async**: Kotlin Coroutines + Flow
- **🧪 Testing**: JUnit 5, Kotest (property-based testing)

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
│   ├── files/mushaf/           # Mushaf page images (copied at build)
│   └── terjemahan/kemenag/     # Translation text files (copied at build)
└── res/                        # Resources (icons, strings, themes)

files/                  # Source assets (mushaf images, translations)
```

## 🚀 Build

The project uses Gradle with Kotlin DSL. Mushaf images and translation files are copied from `files/` into the app assets during the `preBuild` phase.

```bash
./gradlew assembleDebug
```

📋 Requires:

- ☕ JDK 17
- 📱 Android SDK (compileSdk 35, minSdk 26)
- 📲 Minimum Android version: **Android 8.0 (Oreo)** — API level 26
