# MorgenBriefing

A personal daily dashboard for Android. A single screen shows the day's
weather, calendar, email, commute, shopping list, medication reminders,
and journal as a grid of tiles.

![MorgenBriefing dashboard](docs/screenshot-dashboard.png)

## Features

| Tile | What it does |
|---|---|
| Weather | Current temperature, daily high/low, conditions, and precipitation risk from the Open-Meteo REST API |
| Calendar | Today's agenda read from the device's calendar provider, including all-day events and locations |
| Email | Unread count and message summaries from an IMAP account |
| Commute | Saved routes, opened in Google Maps for live traffic |
| Medication | Daily reminders using exact alarms, restored after reboot or time changes |
| Shopping list | Checklist with active, completed, and inactive items |
| Journal | Daily entries with a mood indicator |

## Technical notes

- **Architecture:** MVVM with unidirectional data flow. ViewModels expose
  UI state, and Jetpack Compose renders it.
- **Persistence:** Lists are stored as JSON through `AtomicJsonStore`.
  Writes are serialized with a coroutine `Mutex`, go through a temporary
  file, and a corrupted file is backed up before falling back to defaults.
- **Alarms:** `AlarmManager.setExactAndAllowWhileIdle` schedules reminders
  when exact-alarm access is granted. Broadcast receivers reschedule them
  after reboot, time changes, and permission changes.
- **Calendar:** Events are queried from `CalendarContract.Instances`, with
  handling for all-day events stored in UTC.
- **Networking:** Weather is fetched with `HttpURLConnection` on
  `Dispatchers.IO`.

A file-by-file reference is in [CODEBASE.md](CODEBASE.md).

## Stack

Kotlin, Jetpack Compose, Material 3. Min SDK 26, compile SDK 37.

## Build

Requires Android Studio Ladybug (2024.2) or newer and JDK 17+.

    git clone https://github.com/sciencelov/MorgenBriefing.git
    cd MorgenBriefing
    ./gradlew :app:assembleDebug

## Optional: daily email briefing

`scripts/MorgenBriefingScript.gs` is a Google Apps Script that sends an
HTML briefing (weather and calendar) to your Gmail at 7:00 every morning.
Create a project at script.google.com, paste in the script, set `LAT` and
`LON`, and run `setupDailyTrigger`.

## License

MIT. See [LICENSE](LICENSE).
