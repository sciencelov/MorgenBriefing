# 🌅 MorgenBriefing

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Material 3](https://img.shields.io/badge/Design-Material%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white)](https://m3.material.io/)
[![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)](LICENSE)

**MorgenBriefing** is a comprehensive, open-source Android daily dashboard application built with 100% **Jetpack Compose** and **Material 3**. It consolidates live weather forecasts, daily calendar agenda, medication reminders with exact hardware alarms, shopping lists, traffic routes, personal journaling, and email digests into an intuitive, animated tile grid interface.

---

## ✨ Features Overview

- ☀️ **Live Weather Forecast**: Fetches real-time weather metrics—current temperature, daily high/low, condition descriptions, and precipitation risk—via the lightweight [Open-Meteo REST API](https://open-meteo.com/). Includes condition-to-icon mapping (`WbSunny`, `Cloud`, `WaterDrop`, `AcUnit`, `Thunderstorm`).
- 📅 **Native Calendar Integration**: Reads today's agenda directly from the device using Android's native `CalendarContract.Instances` ContentProvider. Supports timed appointments, all-day events, and location tags.
- 💊 **Medication Tracker & Audible Reminders**: Schedules daily exact alarms, lets users choose an alarm tone from the device, and restores reminders after reboot or time changes. Android's exact-alarm and notification permissions are surfaced in the UI.
- 🛒 **Smart Shopping List (`EinkaufViewModel`)**: Interactive shopping checklist supporting active, completed, and inactive items with atomic JSON file storage.
- 🚗 **Commute Routes (`VerkehrViewModel`)**: Saves regular routes locally and opens them in Google Maps for optional navigation and live traffic.
- ✉️ **Email Digest Inbox (`EmailViewModel`)**: Manages important email summaries and unread flags.
- 📓 **Daily Journal (`TagebuchViewModel`)**: Daily diary recording mood indicators (*"😊 Gut"*, *"😐 Ok"*, *"😔 Schlecht"*) and notes.
- 🔄 **Pull-To-Refresh & Animations**: Built-in `PullToRefreshBox` gesture support and fluid tile expand/collapse state transitions (`AnimatedContent`, `animateFloatAsState`, `animateDpAsState`).
- 📧 **Google Apps Script Email Automation**: Includes a standalone Apps Script (`scripts/MorgenBriefingScript.gs`) that delivers an automated HTML briefing email to your Gmail every morning at 7:00 AM.

---

## 🏗️ Application Architecture

The project adheres to Google's **Modern Android Architecture (MVVM)** guidelines:

```mermaid
flowchart TD
    Activity[MainActivity.kt] -->|Owns ViewModels| ViewModels
    subgraph ViewModels [ViewModels Layer]
        BVM[BriefingViewModel]
        EVM[EinkaufViewModel]
        TVM[TablettenViewModel]
        EMVM[EmailViewModel]
        VVM[VerkehrViewModel]
        TGVM[TagebuchViewModel]
    end
    
    ViewModels -->|Exposes State| UI[ui/DashboardScreen.kt Compose UI]
    
    subgraph Data Layer [Data Layer & Persistence]
        JSON[Atomic JSON Files]
        CP[Android Calendar Provider]
        API[Open-Meteo REST API]
        AM[AlarmManager & BroadcastReceiver]
    end
    
    BVM --> API
    BVM --> CP
    EVM --> JSON
    TVM --> JSON
    TVM --> AM
    EMVM --> JSON
    VVM --> JSON
    TGVM --> JSON
```

### Architectural Highlights:
1. **Unidirectional Data Flow (UDF)**: ViewModels hold observable UI state; Compose surfaces it and sends user actions back to the corresponding ViewModel.
2. **JSON Persistence**: `AtomicJsonStore` serializes writes with a coroutine `Mutex`, writes through a `.tmp` file, and can back up corrupted list files before returning a default value.
3. **Alarm Notifications**: `TablettenAlarmPlaner` uses `AlarmManager.setExactAndAllowWhileIdle` when exact-alarm access is allowed. Sound is delivered through Android's notification channel and remains subject to device and channel settings.

---

## 📂 Detailed Codebase Structure & File Documentation

For the complete, current file-by-file guide—including data flows, persistence formats, permissions, alarms, IMAP/MIME processing, and tests—see [CODEBASE.md](CODEBASE.md).

```
app/src/main/java/com/example/morgenbriefing/
├── MainActivity.kt               # Main Activity host, permission launchers & lifecycle
├── DashboardViewModel.kt         # Persists the open tile in SavedStateHandle
├── ui/DashboardScreen.kt         # Compose grid, tile navigation & detail dispatch
├── BriefingViewModel.kt          # Asynchronous Weather & Calendar orchestrator
├── EinkaufViewModel.kt           # Shopping list store & JSON persistence
├── EmailViewModel.kt             # Email inbox digest store
├── Kalender.kt                   # Calendar ContentResolver query & UTC timezone parser
├── TablettenAlarmReceiver.kt     # BroadcastReceiver for medication alarm notifications
├── TablettenAlarmNeuplanenReceiver.kt # Restores medication alarms after system changes
├── TablettenViewModel.kt         # Medication state manager & AlarmManager scheduler
├── TagebuchViewModel.kt          # Diary journal state store & mood tracker
├── VerkehrViewModel.kt           # Local route persistence; no in-app traffic estimates
├── Wetter.kt                     # Open-Meteo REST client, condition code & icon mappers
└── ui/theme/
    ├── Color.kt                  # Custom Material 3 color palette (Paper, Ink, Indigo, etc.)
    ├── Theme.kt                  # Light & Dark color scheme configurations
    └── Type.kt                   # Typography definitions
scripts/
└── MorgenBriefingScript.gs       # Google Apps Script daily morning email automation
```

### File-by-File Technical Breakdown

#### `MainActivity.kt`
- Serves as the single Activity entry point (`ComponentActivity`).
- Instantiates ViewModels via `by viewModels()`.
- Manages runtime permission requests for `READ_CALENDAR` and `POST_NOTIFICATIONS` (Android 13+).
- Triggers data refresh inside `onResume()`.

#### `ui/DashboardScreen.kt`
- Implements the main dashboard grid containing `Kachel` tiles (`EMAIL`, `TERMINE`, `WETTER`, `VERKEHR`, `EINKAUF`, `TABLETTEN`, `TAGEBUCH`).
- Uses `AnimatedContent` for smooth transitions between the overview grid and expanded full-screen details.
- Wraps the layout in `PullToRefreshBox` for pull-down content updates.

#### `Wetter.kt` & `Kalender.kt`
- `Wetter.kt`: Connects to Open-Meteo API using `HttpURLConnection` on `Dispatchers.IO`. Converts weather codes into German text (`wetterText`) and Compose vector icons (`wetterIcon`).
- `Kalender.kt`: Queries `CalendarContract.Instances` for today's events, returning a sorted list of `Termin` objects with support for all-day UTC events.

#### `TablettenViewModel.kt`, `TablettenAlarmPlaner.kt` & alarm receivers
- `TablettenViewModel`: Maintains medication schedules and refreshes Android alarm/notification permission state.
- `TablettenAlarmPlaner`: Schedules exact wake-up alarms and persists the selected device alarm tone.
- `TablettenAlarmReceiver`: Posts an audible alarm notification and schedules the next daily reminder.
- `TablettenAlarmNeuplanenReceiver`: Restores active reminders after reboot, time changes, or exact-alarm permission changes.

#### Persistence ViewModels (`EinkaufViewModel`, `EmailViewModel`, `VerkehrViewModel`, `TagebuchViewModel`)
- Persist module lists through `AtomicJsonStore`, which serializes writes with a `Mutex`, writes via a temporary file, and can back up corrupted list data. See [CODEBASE.md](CODEBASE.md) for the formats and per-module behavior.

---

## 📬 Google Apps Script Email Setup (`MorgenBriefingScript.gs`)

To receive a daily morning email with your weather and calendar schedule:

1. Open [Google Apps Script](https://script.google.com/) and create a **New Project**.
2. Replace `Code.gs` with the contents of [`scripts/MorgenBriefingScript.gs`](file:///home/abraham/AndroidStudioProjects/MorgenBriefing3/scripts/MorgenBriefingScript.gs).
3. Set your latitude (`LAT`) and longitude (`LON`) at the top of the file.
4. Select `setupDailyTrigger` from the function dropdown and click **Run**.
5. Grant Calendar and Email permissions. Your daily email will arrive every morning at 7:00 AM!

---

## 🚀 Getting Started

### Prerequisites
- **Android Studio**: Ladybug (2024.2) or newer
- **JDK**: 17+
- **Android SDK**: Compile SDK 37, Min SDK 26 (Android 8.0+)

### Building & Running
```bash
# Clone the repository
git clone https://github.com/sciencelov/MorgenBriefing.git
cd MorgenBriefing

# Compile debug Kotlin sources
./gradlew :app:compileDebugKotlin

# Assemble debug APK
./gradlew :app:assembleDebug
```

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).

---

Made with ❤️ by [Abraham](https://github.com/sciencelov)
