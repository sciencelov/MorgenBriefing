# 🌅 MorgenBriefing

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Design-Material%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)

**MorgenBriefing** is an open-source Android application designed to deliver an instant, elegant daily summary every morning. Built with 100% **Jetpack Compose** and **Material 3**, it consolidates live weather forecasts and your personal daily schedule into a clean, intuitive dashboard.

---

## ✨ Features

- ☀️ **Live Weather Forecast**: Fetches real-time weather metrics—current temperature, daily high/low, condition codes, and precipitation risk—via the lightweight [Open-Meteo REST API](https://open-meteo.com/).
- 📅 **Native Calendar Integration**: Reads today's agenda directly from the device using Android's native `CalendarContract.Instances` ContentProvider. Supports all-day events, timed schedules, and locations.
- 🔒 **Privacy First & Permission Aware**: Gracefully requests `READ_CALENDAR` runtime permissions on demand with informative UI fallbacks when permission is denied.
- ⚡ **Asynchronous & Reactive**: Powered by **Kotlin Coroutines** (`Dispatchers.IO`) and Jetpack Compose state management (`mutableStateOf`, `LaunchedEffect`) for smooth, non-blocking UI updates.
- 🎨 **Modern Material 3 Design**: Features elevated cards, rounded surfaces, clean typography, and full dark/light theme support.

---

## 🏗️ Architecture & Tech Stack

The application follows Google's recommended modern Android development practices:

- **Language**: [Kotlin](https://kotlinlang.org/) 2.0+
- **UI Framework**: [Jetpack Compose](https://developer.android.com/jetpack/compose) with [Material 3](https://m3.material.io/)
- **Asynchronous Execution**: [Kotlin Coroutines](https://kotlinlang.org/docs/coroutines-overview.html) (`withContext(Dispatchers.IO)`)
- **System Services**: Android `CalendarContract` ContentResolver API
- **Networking**: HTTPURLConnection & JSON parsing for Open-Meteo API queries
- **Build System**: Gradle Version Catalog (`libs.versions.toml`) with Kotlin DSL

```mermaid
flowchart TD
    UI[MainActivity / Briefing Composable] -->|Launches Effects| State[Compose State Management]
    State -->|Dispatchers.IO| WeatherEngine[Wetter.kt - Open-Meteo REST API]
    State -->|Dispatchers.IO| CalendarEngine[Kalender.kt - Calendar Provider]
    WeatherEngine -->|Data Models| UI
    CalendarEngine -->|Data Models| UI
```

---

## 📂 Project Structure

```
app/src/main/java/com/example/morgenbriefing/
├── MainActivity.kt        # Application Entry point & UI Screen Layout
├── Wetter.kt              # Open-Meteo API Client & Weather Data Models
├── Kalender.kt            # Android Calendar ContentProvider Query Logic
└── ui/theme/
    ├── Color.kt           # Color Palette Definitions
    ├── Theme.kt           # Material 3 Theme Configuration
    └── Type.kt            # Typography Styles
```

---

## 🚀 Getting Started

### Prerequisites

- **Android Studio**: Ladybug (2024.2) or newer recommended
- **JDK**: Version 17 or higher
- **Android SDK**: Compile SDK 37, Minimum SDK 24 (Android 7.0 Nougat+)

### Installation & Build

1. **Clone the repository**:
   ```bash
   git clone https://github.com/sciencelov/MorgenBriefing.git
   cd MorgenBriefing
   ```

2. **Open in Android Studio** or build from command line:
   ```bash
   ./gradlew :app:assembleDebug
   ```

3. **Install & Run on Device/Emulator**:
   ```bash
   ./gradlew :app:installDebug
   ```

---

## 🗺️ Roadmap

- [ ] 🌤️ **Weather Visual Icons**: Add custom vector weather icons for each condition code.
- [ ] 🔄 **Pull-to-Refresh**: Replace refresh button with Compose native `PullToRefreshBox`.
- [ ] ⏳ **Shimmer Loading**: Add skeleton loading animations for initial data fetching.
- [ ] 📍 **Dynamic Geolocation**: Fetch weather based on the user's current GPS location.
- [ ] 🔔 **Morning Notification**: Option to receive a daily briefing notification at a custom time.

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).

---

Made with ❤️ by [Abraham](https://github.com/sciencelov)
