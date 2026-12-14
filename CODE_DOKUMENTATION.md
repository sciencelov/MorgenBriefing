# MorgenBriefing – Vollständige Architektur- & Code-Dokumentation

Dieses Dokument befindet sich im Projektstamm unter `CODE_DOKUMENTATION.md` (`/home/abraham/AndroidStudioProjects/MorgenBriefing3/CODE_DOKUMENTATION.md`) und dokumentiert die vollständige, überarbeitete Architektur sowie **jede einzelne Zeile des aktuell geschriebenen Codes** des Projekts **MorgenBriefing** (`com.example.morgenbriefing`).

---

## Inhaltsverzeichnis

1. [System- und Architekturübersicht](#1-system--und-architekturübersicht)
   - [1.1 Architekturdiagramm](#11-architekturdiagramm)
   - [1.2 Schichtenmodell & Verantwortlichkeiten](#12-schichtenmodell--verantwortlichkeiten)
   - [1.3 Rotation, Prozess-Wiederherstellung & State-Management](#13-rotation-prozess-wiederherstellung--state-management)
   - [1.4 Direkter IMAP-Zugriff & Sicherheit](#14-direkter-imap-zugriff--sicherheit)
   - [1.5 Intelligente Routen- & Verkehrsanalyse mit Google Maps](#15-intelligente-routen---verkehrsanalyse-mit-google-maps)
   - [1.6 Verzeichnisstruktur](#16-verzeichnisstruktur)
2. [Build-, Gradle- & Projektkonfiguration](#2-build--gradle---projektkonfiguration)
3. [Android Manifest & Ressourcen](#3-android-manifest--ressourcen)
4. [Gemeinsame Infrastruktur (`data/storage` & `data/security`)](#4-gemeinsame-infrastruktur-datastorage--datasecurity)
5. [E-Mail / Direct IMAP (`data/email`)](#5-e-mail--direct-imap-dataemail)
6. [Verkehr, Routing & RouteAdvisor (`data/traffic`)](#6-verkehr-routing--routeadvisor-datatraffic)
7. [Wetter, Kalender, Theme & Einstiegspunkt](#7-wetter-kalender-theme--einstiegspunkt)
8. [ViewModels & Alarm-Empfänger](#8-viewmodels--alarm-empfänger)
9. [Modulare Compose-UI (`ui/`)](#9-modulare-compose-ui-ui)
10. [Tests (`app/src/test` & `app/src/androidTest`)](#10-tests-appsrctest--appsrcandroidtest)
11. [Google Apps Script (`scripts/MorgenBriefingScript.gs`)](#11-google-apps-script-scriptsmorgenbriefingscriptgs)

---

## 1. System- und Architekturübersicht

**MorgenBriefing** ist eine native Android-Anwendung in **Kotlin** mit **100 % Jetpack Compose** und **Material 3**, ergänzt durch ein eigenständiges **Google Apps Script** für automatisierte Morgen-E-Mails. Die App bündelt sieben Tagesmodule in einer adaptiven, rotationssicheren Kachel-Oberfläche:

1. **E-Mail** (`EmailViewModel` + `ImapClient` + `MimeDecoder` + `ImapAccountStore`) – Direkter IMAPS-Abruf (RFC 3501 über TLS) mit `\Seen`-Synchronisierung, Android-Keystore-Verschlüsselung für das Passwort und optionalen lokalen Merk-Notizen.
2. **Termine** (`BriefingViewModel` + `Kalender.kt`) – Tagestermine aus dem nativen Android-Kalender (`CalendarContract.Instances`) inkl. korrekter UTC-Behandlung für ganztägige Ereignisse.
3. **Wetter** (`BriefingViewModel` + `Wetter.kt`) – Aktuelle Temperatur, Min/Max, WMO-Wettercode und Regenrisiko über die Open-Meteo REST-API; speist zugleich die Verkehrsinterpretation.
4. **Verkehr** (`VerkehrViewModel` + `RoutingService` + `RouteAdvisor`) – Geocoding via Nominatim, echte Haupt- und Alternativrouten via OSRM, wetter- und tageszeitabhängige Risiko-/Verzögerungsinterpretation mit konkreter Ausweichrouten-Empfehlung und direktem Google-Maps-Start.
5. **Tabletten** (`TablettenViewModel` + `TablettenAlarmReceiver`) – Medikamentenplan mit exakten System-Alarmen (`AlarmManager`), `NotificationChannel` (`USAGE_ALARM`) und rotationssicherem Material-3-`TimePicker`.
6. **Einkauf** (`EinkaufViewModel`) – Dreistufige Einkaufsliste (`AKTIV`, `ERLEDIGT`, `INAKTIV`) zur Wiederverwendung häufiger Artikel.
7. **Tagebuch** (`TagebuchViewModel`) – Tägliche Stimmungserfassung und Notizen mit rotationssicherem Entwurfserhalt.

### 1.1 Architekturdiagramm

```mermaid
flowchart TD
    subgraph Entry["Entry, Navigation & System Events"]
        MA["MainActivity.kt<br/>(Single Activity, Permissions, onResume)"]
        DVM["DashboardViewModel<br/>(SavedStateHandle: open_tile)"]
        AR["TablettenAlarmReceiver.kt<br/>(BroadcastReceiver)"]
    end

    subgraph UI["Modular Compose UI (ui/)"]
        DS["DashboardScreen.kt<br/>(Adaptives 2-/3-Spalten-Grid & AnimatedContent)"]
        TC["TileComponents.kt<br/>(KachelRahmen, DetailRahmen, ErrorBanner)"]
        DET["ui/details/*<br/>(EmailDetail, TrafficDetail, MedicationDetail,<br/>ShoppingDetail, DiaryDetail, WeatherAndCalendarDetail)"]
        TH["ui/theme/*<br/>(Color, Theme, Type)"]
    end

    subgraph VM["ViewModel Layer"]
        BVM["BriefingViewModel"]
        EMVM["EmailViewModel"]
        VVM["VerkehrViewModel"]
        EVM["EinkaufViewModel"]
        TVM["TablettenViewModel"]
        TGVM["TagebuchViewModel"]
    end

    subgraph Data["Data, Security & Domain Layer"]
        STORE["AtomicJsonStore&lt;T&gt;<br/>(Mutex + .tmp -> renameTo + .defekt.json)"]
        CRYPTO["AndroidKeyStoreCipher<br/>(AES-256-GCM)"]
        IMAP["ImapClient + MimeDecoder + ImapAccountStore"]
        TRAFFIC["RoutingService (Nominatim + OSRM) + RouteAdvisor"]
        WK["Wetter.kt (Open-Meteo) & Kalender.kt (CalendarContract)"]
        AM["AlarmManager & NotificationManager"]
    end

    MA -->|by viewModels| DVM & BVM & EMVM & VVM & EVM & TVM & TGVM
    MA --> DS
    TH --> DS
    DS --> TC & DET
    DVM --> DS
    BVM & EMVM & VVM & EVM & TVM & TGVM --> DET

    EMVM --> IMAP --> CRYPTO
    EMVM & VVM & EVM & TVM & TGVM --> STORE
    VVM --> TRAFFIC
    BVM --> WK
    TVM --> AM --> AR
```

### 1.2 Schichtenmodell & Verantwortlichkeiten

| Schicht | Pakete / Dateien | Aufgabe |
| :--- | :--- | :--- |
| **Persistenz & Sicherheit** | `data/storage/AtomicJsonStore.kt`, `data/security/SecretCipher.kt` | Generisches, threadsicheres atomares JSON-Lesen/-Schreiben mit Korruptions-Backup sowie hardwaregestützte AES-256-GCM-Verschlüsselung im Android Keystore. |
| **E-Mail / IMAP** | `data/email/*` | Eigenständiger RFC-3501-IMAPS-Client (`ImapClient`), RFC-2047/MIME-Decoder (`MimeDecoder`), verschlüsselter Account-Speicher (`ImapAccountStore`) und Modelle (`EmailModels`). |
| **Verkehr & Routing** | `data/traffic/*` | Keyless Geocoding & Alternativrouten via Nominatim/OSRM (`RoutingService`), regel- und kontextbasierte Empfehlungs-Engine (`RouteAdvisor`) und Datenmodelle (`TrafficModels`). |
| **ViewModels** | `*ViewModel.kt` | Halten UI- und Navigationszustand, koordinieren I/O auf `Dispatchers.IO` und trennen Geschäftslogik strikt von der Compose-UI. |
| **Compose UI** | `ui/*`, `ui/components/*`, `ui/details/*`, `ui/theme/*` | Modulare Screens & Komponenten mit `rememberSaveable` für Eingaben/Dialoge, `BoxWithConstraints` für adaptive Spalten und Material 3. |

### 1.3 Rotation, Prozess-Wiederherstellung & State-Management

- **Keine Unterdrückung von Konfigurationsänderungen**: Im Manifest wird bewusst *kein* `android:configChanges` gesetzt; stattdessen werden alle Zustände sauber überleben gelassen.
- **Geöffnete Kachel**: `DashboardViewModel` hält `offen` als `StateFlow<String?>` im `SavedStateHandle`.
- **Eingabefelder & Dialoge**: Alle Eingabe-Entwürfe (`eingabe`, `notizEingabe`, `text`, `gewaehlteStimmung`, `von`/`nach`/`dauer`, `imapHost`/`imapPort`/`imapUser`/`imapPass`), offene Dialoge (`showImapDialog`, `showTimePicker`, `editingTargetId`) sowie Einblendzustände in `KachelRahmen` verwenden `rememberSaveable`.

### 1.4 Direkter IMAP-Zugriff & Sicherheit

- `ImapClient` spricht direkt IMAPS (TLS auf Port 993 oder konfigurierbar) über `SSLSocketFactory` mit injizierbarem `ImapTransportFactory`-Interface für deterministische Unit-Tests.
- Nachrichten werden per `BODY.PEEK[HEADER.FIELDS ...]` und `BODY.PEEK[TEXT]<0.8192>` geladen, sodass ungelesene E-Mails auf dem Server nicht automatisch als gelesen markiert werden.
- Das Umschalten des Gelesen-Status in der App sendet `UID STORE <uid> +/-FLAGS.SILENT (\Seen)` direkt an den IMAP-Server (mit lokalem Rollback bei Netzwerkfehler).
- Das IMAP-Passwort wird nie im Klartext gespeichert, sondern über `AndroidKeyStoreCipher` verschlüsselt (`<iv>:<ciphertext>`).

### 1.5 Intelligente Routen- & Verkehrsanalyse mit Google Maps

- `RoutingService` löst Start und Ziel via Nominatim (inkl. In-Memory-Cache und direkter `lat,lon`-Erkennung) auf und fragt bis zu 3 echte Fahrrouten bei OSRM (`alternatives=3`, `steps=true`) an – inklusive Straßen-Zusammenfassung und Mittelpunkts-Koordinate (`waypointLat`/`waypointLon`) jeder Alternative.
- `RouteAdvisor` kombiniert OSRM-Routendaten mit:
  - Straßentyp-Erkennung (Autobahnen/Bundesstraßen/Tangenten vs. Nebenstrecken),
  - aktuellem Wetter (`Wetter` aus `BriefingViewModel`: Regen, Nieselregen, Nebel, Schnee, Gewitter),
  - Tageszeit & Wochentag (morgendlicher/abendlicher Berufsverkehr),
  - gemeldeter Verkehrslage (`Freie Fahrt 🟢`, `Leichter Stau 🟡`, `Zähflüssig 🔴`).
- Ergebnis ist ein konkretes `RouteAdvice`-Objekt mit geschätzter Fahrzeit, Risikostufe, Zeitersparnis, optionaler Ausweichroute und verständlicher Erklärung sowie direktem Google-Maps-Directions-Intent (wahlweise für Haupt- oder Alternativroute mit Waypoint).

### 1.6 Verzeichnisstruktur

```text
MorgenBriefing3/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── README.md
├── CODE_DOKUMENTATION.md
├── gradle/
│   ├── gradle-daemon-jvm.properties
│   └── libs.versions.toml
├── scripts/
│   └── MorgenBriefingScript.gs
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── keepRules/rules.keep
        │   ├── java/com/example/morgenbriefing/
        │   │   ├── BriefingViewModel.kt
        │   │   ├── DashboardViewModel.kt
        │   │   ├── EinkaufViewModel.kt
        │   │   ├── EmailViewModel.kt
        │   │   ├── Kalender.kt
        │   │   ├── MainActivity.kt
        │   │   ├── TablettenAlarmReceiver.kt
        │   │   ├── TablettenViewModel.kt
        │   │   ├── TagebuchViewModel.kt
        │   │   ├── VerkehrViewModel.kt
        │   │   ├── Wetter.kt
        │   │   ├── data/
        │   │   │   ├── email/{EmailModels.kt, ImapAccountStore.kt, ImapClient.kt, MimeDecoder.kt}
        │   │   │   ├── security/SecretCipher.kt
        │   │   │   ├── storage/AtomicJsonStore.kt
        │   │   │   └── traffic/{RouteAdvisor.kt, RoutingService.kt, TrafficModels.kt}
        │   │   └── ui/
        │   │       ├── DashboardScreen.kt
        │   │       ├── components/TileComponents.kt
        │   │       ├── details/{DiaryDetail.kt, EmailDetail.kt, MedicationDetail.kt, ShoppingDetail.kt, TrafficDetail.kt, WeatherAndCalendarDetail.kt}
        │   │       └── theme/{Color.kt, Theme.kt, Type.kt}
        │   └── res/...
        ├── test/java/com/example/morgenbriefing/
        │   ├── AtomicJsonStoreTest.kt
        │   ├── ExampleUnitTest.kt
        │   ├── ImapClientTest.kt
        │   ├── MimeDecoderTest.kt
        │   └── RouteAdvisorAndRoutingTest.kt
        └── androidTest/java/com/example/morgenbriefing/
            └── ExampleInstrumentedTest.kt
```

---

## 2. Build-, Gradle- & Projektkonfiguration

### `settings.gradle.kts`

Plugin-Repositories, Dependency-Resolution-Management und Moduldefinition (`:app`).

```kotlin
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MorgenBriefing"
include(":app")
```

### `build.gradle.kts`

Top-Level-Gradle-Konfiguration mit Plugin-Deklarationen (`apply false`).

```kotlin
// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
```

### `gradle/libs.versions.toml`

Zentraler Version Catalog für AGP, Kotlin, Compose BOM, AndroidX und Testabhängigkeiten.

```toml
[versions]
agp = "9.5.3"
coreKtx = "1.19.1"
junit = "4.13.2"
junitVersion = "1.3.0"
espressoCore = "3.7.0"
lifecycleRuntimeKtx = "2.11.1"
activityCompose = "1.13.0"
kotlin = "2.2.10"
composeBom = "2026.02.01"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
junit = { group = "junit", name = "junit", version.ref = "junit" }
androidx-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }
androidx-espresso-core = { group = "androidx.test.espresso", name = "espresso-core", version.ref = "espressoCore" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycleRuntimeKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-ui-test-manifest = { group = "androidx.compose.ui", name = "ui-test-manifest" }
androidx-compose-ui-test-junit4 = { group = "androidx.compose.ui", name = "ui-test-junit4" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
```

### `gradle.properties`

Gradle-Daemon-, Cache- und Kotlin-Style-Einstellungen.

```properties
# Project-wide Gradle settings.
# IDE (e.g. Android Studio) users:
# Gradle settings configured through the IDE *will override*
# any settings specified in this file.
# For more details on how to configure your build environment visit
# http://www.gradle.org/docs/current/userguide/build_environment.html
# Specifies the JVM arguments used for the daemon process.
# The setting is particularly useful for tweaking memory settings.
org.gradle.jvmargs=-Xmx2048m -XX:+UseParallelGC -Dfile.encoding=UTF-8
# Enables parallel execution of tasks across decoupled projects. For more details, visit
# https://developer.android.com/r/tools/gradle-multi-project-decoupled-projects
org.gradle.parallel=true
# Enables parallel model fetching during Gradle Sync in Android Studio.
org.gradle.tooling.parallel=true
# When enabled, the Configuration Cache allows Gradle to skip the configuration
# phase entirely if nothing that affects the build configuration (such as build scripts)
# has changed. Additionally, Gradle applies performance optimizations to task execution.
org.gradle.configuration-cache=true
# When enabled, the Gradle build cache saves and reuses task outputs to speed up builds.
org.gradle.caching=true
# Kotlin code style for this project: "official" or "obsolete":
kotlin.code.style=official
```

### `app/build.gradle.kts`

Modul-Build-Konfiguration (`compileSdk` 37, `minSdk` 26, `targetSdk` 37, Compose, R8-Optimierung, `org.json:json` für JVM-Tests).

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example.morgenbriefing"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.morgenbriefing"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
```

### `app/src/main/keepRules/rules.keep`

Projektspezifische R8-Keep-Regeln.

```text
# Add project specific R8 rules here.
# AGP will combine all keep rule files in src/main/keepRules to pass to R8
#
# For more details, see
#   https://d.android.com/r/tools/r8/keep-rules

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}
```

---

## 3. Android Manifest & Ressourcen

### `app/src/main/AndroidManifest.xml`

Deklariert Berechtigungen (`INTERNET`, `READ_CALENDAR`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`), `MainActivity` und den nicht-exportierten `TablettenAlarmReceiver`.

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.READ_CALENDAR" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />

    <application
        android:allowBackup="true"
        android:dataExtractionRules="@xml/data_extraction_rules"
        android:fullBackupContent="@xml/backup_rules"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:roundIcon="@mipmap/ic_launcher_round"
        android:supportsRtl="true"
        android:theme="@style/Theme.MorgenBriefing">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:label="@string/app_name"
            android:theme="@style/Theme.MorgenBriefing"
            android:windowSoftInputMode="adjustResize">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />

                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <receiver
            android:name=".TablettenAlarmReceiver"
            android:exported="false" />
    </application>

</manifest>
```

### `app/src/main/res/values/strings.xml`

```xml
<resources>
    <string name="app_name">MorgenBriefing</string>
</resources>
```

### `app/src/main/res/values/colors.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="purple_200">#FFBB86FC</color>
    <color name="purple_500">#FF6200EE</color>
    <color name="purple_700">#FF3700B3</color>
    <color name="teal_200">#FF03DAC5</color>
    <color name="teal_700">#FF018786</color>
    <color name="black">#FF000000</color>
    <color name="white">#FFFFFFFF</color>
</resources>
```

### `app/src/main/res/values/themes.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>

    <style name="Theme.MorgenBriefing" parent="android:Theme.Material.Light.NoActionBar" />
</resources>
```

### `app/src/main/res/xml/backup_rules.xml`

```xml
<?xml version="1.0" encoding="utf-8"?><!--
   Sample backup rules file; uncomment and customize as necessary.
   See https://developer.android.com/guide/topics/data/autobackup
   for details.
   Note: This file is ignored for devices older than API 31
   See https://developer.android.com/about/versions/12/backup-restore
-->
<full-backup-content>
    <!--
   <include domain="sharedpref" path="."/>
   <exclude domain="sharedpref" path="device.xml"/>
-->
</full-backup-content>
```

### `app/src/main/res/xml/data_extraction_rules.xml`

```xml
<?xml version="1.0" encoding="utf-8"?><!--
   Sample data extraction rules file; uncomment and customize as necessary.
   See https://developer.android.com/about/versions/12/backup-restore#xml-changes
   for details.
-->
<data-extraction-rules>
    <cloud-backup>
        <!-- TODO: Use <include> and <exclude> to control what is backed up.
        <include .../>
        <exclude .../>
        -->
    </cloud-backup>
    <!--
    <device-transfer>
        <include .../>
        <exclude .../>
    </device-transfer>
    -->
</data-extraction-rules>
```

### `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

### `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

### `app/src/main/res/drawable/ic_launcher_background.xml`

```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#3DDC84"
        android:pathData="M0,0h108v108h-108z" />
    <path
        android:fillColor="#00000000"
        android:pathData="M9,0L9,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,0L19,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M29,0L29,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M39,0L39,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M49,0L49,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M59,0L59,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M69,0L69,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M79,0L79,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M89,0L89,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M99,0L99,108"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,9L108,9"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,19L108,19"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,29L108,29"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,39L108,39"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,49L108,49"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,59L108,59"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,69L108,69"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,79L108,79"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,89L108,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M0,99L108,99"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,29L89,29"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,39L89,39"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,49L89,49"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,59L89,59"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,69L89,69"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M19,79L89,79"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M29,19L29,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M39,19L39,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M49,19L49,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M59,19L59,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M69,19L69,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
    <path
        android:fillColor="#00000000"
        android:pathData="M79,19L79,89"
        android:strokeWidth="0.8"
        android:strokeColor="#33FFFFFF" />
</vector>
```

### `app/src/main/res/drawable/ic_launcher_foreground.xml`

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M31,63.928c0,0 6.4,-11 12.1,-13.1c7.2,-2.6 26,-1.4 26,-1.4l38.1,38.1L107,108.928l-32,-1L31,63.928z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:endX="85.84757"
                android:endY="92.4963"
                android:startX="42.9492"
                android:startY="49.59793"
                android:type="linear">
                <item
                    android:color="#44000000"
                    android:offset="0.0" />
                <item
                    android:color="#00000000"
                    android:offset="1.0" />
            </gradient>
        </aapt:attr>
    </path>
    <path
        android:fillColor="#FFFFFF"
        android:fillType="nonZero"
        android:pathData="M65.3,45.828l3.8,-6.6c0.2,-0.4 0.1,-0.9 -0.3,-1.1c-0.4,-0.2 -0.9,-0.1 -1.1,0.3l-3.9,6.7c-6.3,-2.8 -13.4,-2.8 -19.7,0l-3.9,-6.7c-0.2,-0.4 -0.7,-0.5 -1.1,-0.3C38.8,38.328 38.7,38.828 38.9,39.228l3.8,6.6C36.2,49.428 31.7,56.028 31,63.928h46C76.3,56.028 71.8,49.428 65.3,45.828zM43.4,57.328c-0.8,0 -1.5,-0.5 -1.8,-1.2c-0.3,-0.7 -0.1,-1.5 0.4,-2.1c0.5,-0.5 1.4,-0.7 2.1,-0.4c0.7,0.3 1.2,1 1.2,1.8C45.3,56.528 44.5,57.328 43.4,57.328L43.4,57.328zM64.6,57.328c-0.8,0 -1.5,-0.5 -1.8,-1.2s-0.1,-1.5 0.4,-2.1c0.5,-0.5 1.4,-0.7 2.1,-0.4c0.7,0.3 1.2,1 1.2,1.8C66.5,56.528 65.6,57.328 64.6,57.328L64.6,57.328z"
        android:strokeWidth="1"
        android:strokeColor="#00000000" />
</vector>
```

---

## 4. Gemeinsame Infrastruktur (`data/storage` & `data/security`)

### `app/src/main/java/com/example/morgenbriefing/data/storage/AtomicJsonStore.kt`

Generischer, threadsicherer JSON-Speicher mit `Mutex`, atomarem `.tmp`-Rename und automatischem `.defekt.json`-Backup.

```kotlin
package com.example.morgenbriefing.data.storage

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Thread-safe, atomic JSON persistence for lists and single objects.
 * Writes first to a `.tmp` file under a [Mutex] lock before replacing the target file,
 * and backs up corrupted files to `.defekt.json` instead of silently discarding them.
 */
class AtomicJsonStore<T>(
    private val file: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val backupCorruptFile: Boolean = true,
    private val fromJson: (JSONObject) -> T,
    private val toJson: (T) -> JSONObject
) {
    private val writeMutex = Mutex()

    fun loadList(defaultValue: () -> List<T> = { emptyList() }): List<T> {
        if (!file.exists()) return defaultValue()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            List(arr.length()) { index -> fromJson(arr.getJSONObject(index)) }
        } catch (_: Exception) {
            if (backupCorruptFile) {
                val backup = File(file.parentFile, "${file.nameWithoutExtension}.defekt.json")
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            defaultValue()
        }
    }

    suspend fun saveList(items: List<T>) = withContext(ioDispatcher) {
        writeMutex.withLock {
            file.parentFile?.mkdirs()
            val arr = JSONArray()
            items.forEach { arr.put(toJson(it)) }
            writeAtomically(arr.toString())
        }
    }

    fun loadObject(): T? {
        if (!file.exists()) return null
        return try {
            fromJson(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveObject(item: T?) = withContext(ioDispatcher) {
        writeMutex.withLock {
            if (item == null) {
                if (file.exists()) file.delete()
                return@withLock
            }
            file.parentFile?.mkdirs()
            writeAtomically(toJson(item).toString())
        }
    }

    private fun writeAtomically(payload: String) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/data/security/SecretCipher.kt`

Interface `SecretCipher` und `AndroidKeyStoreCipher` (AES-256-GCM) zur sicheren Verschlüsselung sensibler Zugangsdaten.

```kotlin
package com.example.morgenbriefing.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretCipher {
    fun encrypt(plainText: String): String
    fun decrypt(cipherPayload: String): String
}

/**
 * Encrypts sensitive strings (such as IMAP passwords) using an AES-256-GCM key
 * stored in the Android Keystore. Format: `<base64(iv)>:<base64(ciphertext)>`.
 */
class AndroidKeyStoreCipher(
    private val keyAlias: String = "morgenbriefing_imap_secret_v1"
) : SecretCipher {

    override fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(encrypted, Base64.NO_WRAP)
        return "$ivB64:$dataB64"
    }

    override fun decrypt(cipherPayload: String): String {
        if (cipherPayload.isEmpty()) return ""
        val parts = cipherPayload.split(':', limit = 2)
        if (parts.size != 2) return ""
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
```

---

## 5. E-Mail / Direct IMAP (`data/email`)

### `app/src/main/java/com/example/morgenbriefing/data/email/EmailModels.kt`

Datenmodelle für E-Mails (`EmailEintrag`, `EmailQuelle`), IMAP-Konfiguration (`ImapConfig`) und Provider-Presets (`ImapProviderPresets`).

```kotlin
package com.example.morgenbriefing.data.email

enum class EmailQuelle { LOKAL, IMAP }

data class EmailEintrag(
    val id: Long,
    val absender: String,
    val betreff: String,
    val inhalt: String,
    val datum: String,
    val gelesen: Boolean = false,
    val imapUid: Long? = null,
    val quelle: EmailQuelle = EmailQuelle.LOKAL
)

data class ImapConfig(
    val host: String,
    val port: Int = 993,
    val username: String,
    val password: String,
    val folder: String = "INBOX",
    val useTls: Boolean = true,
    val maxMessages: Int = 20
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && username.isNotBlank() && password.isNotBlank() && port in 1..65535
}

data class ImapPreset(
    val label: String,
    val host: String,
    val port: Int,
    val useTls: Boolean = true
)

val ImapProviderPresets = listOf(
    ImapPreset("GMX", "imap.gmx.net", 993, true),
    ImapPreset("Web.de", "imap.web.de", 993, true),
    ImapPreset("Gmail (App-Passwort)", "imap.gmail.com", 993, true),
    ImapPreset("iCloud", "imap.mail.me.com", 993, true),
    ImapPreset("Posteo", "posteo.de", 993, true),
    ImapPreset("Mailbox.org", "imap.mailbox.org", 993, true),
    ImapPreset("Outlook / Office 365", "outlook.office365.com", 993, true),
    ImapPreset("Benutzerdefiniert", "", 993, true)
)
```

### `app/src/main/java/com/example/morgenbriefing/data/email/MimeDecoder.kt`

Reiner Kotlin-RFC-2047- und MIME-Decoder (Header-Entfaltung, `?Q?`/`?B?`, Quoted-Printable, Base64, Multipart-Auflösung, HTML-Bereinigung).

```kotlin
package com.example.morgenbriefing.data.email

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale

data class ParsedEmailHeaders(
    val from: String,
    val subject: String,
    val date: String,
    val contentType: String,
    val transferEncoding: String
)

/**
 * Pure Kotlin RFC 2047 / MIME decoder for IMAP headers and message bodies.
 * Uses only standard JDK APIs so it is fully testable on the local JVM.
 */
object MimeDecoder {
    private val encodedWordRegex = Regex("""=\?([^?]+)\?([QqBb])\?([^?]*)\?=""")
    private val adjacentEncodedWordsRegex = Regex("""(\?=)\s+(=\?)""")
    private val charsetParamRegex = Regex("""charset\s*=\s*"?([A-Za-z0-9._-]+)"?""", RegexOption.IGNORE_CASE)
    private val boundaryParamRegex = Regex("""boundary\s*=\s*(?:"([^"]+)"|([^\s;]+))""", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val styleOrScriptRegex = Regex("""<(style|script)\b[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""[ \t]+""")
    private val multiNewlineRegex = Regex("""\n{3,}""")

    fun parseHeaders(rawHeaders: String): ParsedEmailHeaders {
        val unfolded = rawHeaders
            .replace("\r\n", "\n")
            .replace(Regex("""\n[ \t]+"""), " ")

        val map = linkedMapOf<String, String>()
        for (line in unfolded.lineSequence()) {
            val idx = line.indexOf(':')
            if (idx > 0) {
                val key = line.substring(0, idx).trim().lowercase(Locale.ROOT)
                val value = line.substring(idx + 1).trim()
                if (key !in map) {
                    map[key] = value
                }
            }
        }

        val rawFrom = decodeHeaderValue(map["from"].orEmpty())
        val rawSubject = decodeHeaderValue(map["subject"].orEmpty()).ifBlank { "(Kein Betreff)" }
        val formattedDate = formatRfcDate(map["date"].orEmpty())

        return ParsedEmailHeaders(
            from = extractDisplayNameOrAddress(rawFrom).ifBlank { "Unbekannt" },
            subject = rawSubject,
            date = formattedDate,
            contentType = map["content-type"].orEmpty(),
            transferEncoding = map["content-transfer-encoding"].orEmpty()
        )
    }

    fun decodeHeaderValue(input: String): String {
        if (!input.contains("=?")) return input.trim()
        val collapsed = adjacentEncodedWordsRegex.replace(input, "$1$2")
        return encodedWordRegex.replace(collapsed) { match ->
            val charset = resolveCharset(match.groupValues[1])
            val encoding = match.groupValues[2].uppercase(Locale.ROOT)
            val payload = match.groupValues[3]
            try {
                when (encoding) {
                    "B" -> String(Base64.getDecoder().decode(payload), charset)
                    "Q" -> decodeQuotedPrintable(payload.replace('_', ' '), charset)
                    else -> match.value
                }
            } catch (_: Exception) {
                match.value
            }
        }.trim()
    }

    fun extractDisplayNameOrAddress(rawFrom: String): String {
        val trimmed = rawFrom.trim()
        val ltIdx = trimmed.indexOf('<')
        val gtIdx = trimmed.indexOf('>')
        if (ltIdx > 0 && gtIdx > ltIdx) {
            val display = trimmed.substring(0, ltIdx).trim().trim('"', '\'')
            if (display.isNotBlank()) return display
            return trimmed.substring(ltIdx + 1, gtIdx).trim()
        }
        return trimmed.removePrefix("<").removeSuffix(">").trim()
    }

    fun formatRfcDate(rawDate: String, today: LocalDate = LocalDate.now()): String {
        if (rawDate.isBlank()) return "Heute"
        val cleaned = rawDate.trim().replace(Regex("""\s*\([^)]*\)\s*$"""), "")
        return try {
            val zdt = ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME)
                .withZoneSameInstant(ZoneId.systemDefault())
            if (zdt.toLocalDate() == today) {
                zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
            } else {
                zdt.format(DateTimeFormatter.ofPattern("dd.MM."))
            }
        } catch (_: Exception) {
            rawDate.take(16).trim().ifBlank { "Heute" }
        }
    }

    fun extractTextSnippet(
        rawBody: ByteArray,
        topContentType: String,
        topTransferEncoding: String,
        maxLength: Int = 500
    ): String {
        val text = extractBestText(rawBody, topContentType, topTransferEncoding)
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .joinToString("\n") { it.replace(multiSpaceRegex, " ").trim() }
            .replace(multiNewlineRegex, "\n\n")
            .trim()
        return if (text.length > maxLength) text.take(maxLength).trimEnd() + "…" else text
    }

    private fun extractBestText(
        rawBody: ByteArray,
        contentType: String,
        transferEncoding: String,
        depth: Int = 0
    ): String {
        if (depth > 4) return ""
        val boundary = boundaryParamRegex.find(contentType)?.let {
            it.groupValues[1].ifBlank { it.groupValues[2] }
        }

        if (boundary != null) {
            val rawString = String(rawBody, Charsets.ISO_8859_1)
            val marker = "--$boundary"
            val sections = rawString.split(marker)
            var htmlFallback: String? = null

            for (section in sections.drop(1)) {
                if (section.startsWith("--")) break
                val normalized = section.removePrefix("\r\n").removePrefix("\n")
                val separatorIdx = findHeaderBodySeparator(normalized)
                if (separatorIdx < 0) continue

                val partHeaders = normalized.substring(0, separatorIdx)
                val partBodyStr = normalized.substring(separatorIdx).removePrefix("\r\n\r\n").removePrefix("\n\n")
                val parsedPart = parseHeaders(partHeaders)
                val partCt = parsedPart.contentType.lowercase(Locale.ROOT)
                val partBytes = partBodyStr.toByteArray(Charsets.ISO_8859_1)

                if (partCt.contains("multipart/")) {
                    val nested = extractBestText(partBytes, parsedPart.contentType, parsedPart.transferEncoding, depth + 1)
                    if (nested.isNotBlank()) return nested
                } else if (partCt.isBlank() || partCt.contains("text/plain")) {
                    val decoded = decodeTransferBytes(partBytes, parsedPart.transferEncoding, parsedPart.contentType)
                    if (decoded.isNotBlank()) return decoded
                } else if (partCt.contains("text/html") && htmlFallback == null) {
                    val decodedHtml = decodeTransferBytes(partBytes, parsedPart.transferEncoding, parsedPart.contentType)
                    htmlFallback = stripHtml(decodedHtml)
                }
            }
            return htmlFallback.orEmpty()
        }

        val decoded = decodeTransferBytes(rawBody, transferEncoding, contentType)
        return if (contentType.lowercase(Locale.ROOT).contains("text/html")) {
            stripHtml(decoded)
        } else {
            decoded
        }
    }

    private fun findHeaderBodySeparator(text: String): Int {
        val crlf = text.indexOf("\r\n\r\n")
        if (crlf >= 0) return crlf
        return text.indexOf("\n\n")
    }

    private fun decodeTransferBytes(rawBytes: ByteArray, transferEncoding: String, contentType: String): String {
        val charset = charsetParamRegex.find(contentType)?.groupValues?.get(1)?.let(::resolveCharset)
            ?: Charsets.UTF_8
        val rawAscii = String(rawBytes, Charsets.ISO_8859_1)
        return when (transferEncoding.trim().lowercase(Locale.ROOT)) {
            "base64" -> {
                val cleaned = rawAscii.filterNot { it.isWhitespace() }
                try {
                    String(Base64.getMimeDecoder().decode(cleaned), charset)
                } catch (_: Exception) {
                    String(rawBytes, charset)
                }
            }
            "quoted-printable" -> decodeQuotedPrintable(rawAscii, charset)
            else -> String(rawBytes, charset)
        }
    }

    fun decodeQuotedPrintable(input: String, charset: Charset = Charsets.UTF_8): String {
        val normalized = input.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream(normalized.length)
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (ch == '=' && i + 2 < normalized.length) {
                val hex = normalized.substring(i + 1, i + 3)
                val byteVal = hex.toIntOrNull(16)
                if (byteVal != null) {
                    out.write(byteVal)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        return out.toString(charset.name())
    }

    fun stripHtml(html: String): String {
        return html
            .replace(styleOrScriptRegex, " ")
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</(?:p|div|li|tr|h[1-6])>""", RegexOption.IGNORE_CASE), "\n")
            .replace(htmlTagRegex, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&auml;", "ä")
            .replace("&ouml;", "ö")
            .replace("&uuml;", "ü")
            .replace("&Auml;", "Ä")
            .replace("&Ouml;", "Ö")
            .replace("&Uuml;", "Ü")
            .replace("&szlig;", "ß")
    }

    private fun resolveCharset(name: String): Charset = try {
        Charset.forName(name.trim())
    } catch (_: Exception) {
        Charsets.UTF_8
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/data/email/ImapClient.kt`

RFC-3501-IMAPS-Client über TLS mit Literal-Bytestream-Parser, `BODY.PEEK`, `UID SEARCH`, `UID FETCH` und `UID STORE (\Seen)`.

```kotlin
package com.example.morgenbriefing.data.email

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocketFactory

interface ImapTransport {
    val input: InputStream
    val output: OutputStream
    fun close()
}

fun interface ImapTransportFactory {
    fun connect(host: String, port: Int, useTls: Boolean, timeoutMs: Int): ImapTransport
}

class SocketImapTransportFactory : ImapTransportFactory {
    override fun connect(host: String, port: Int, useTls: Boolean, timeoutMs: Int): ImapTransport {
        val socket: Socket = if (useTls) {
            SSLSocketFactory.getDefault().createSocket()
        } else {
            Socket()
        }
        socket.connect(InetSocketAddress(host, port), timeoutMs)
        socket.soTimeout = timeoutMs
        return object : ImapTransport {
            override val input: InputStream = socket.getInputStream()
            override val output: OutputStream = socket.getOutputStream()
            override fun close() {
                runCatching { socket.close() }
            }
        }
    }
}

internal data class ImapResponseLine(
    val text: String,
    val literal: ByteArray? = null
)

internal data class ImapTaggedResult(
    val status: String,
    val message: String,
    val lines: List<ImapResponseLine>
)

/**
 * Minimal, RFC 3501 compliant IMAPS client over TLS (or plain socket with injectable transport).
 * Properly handles IMAP literal octets `{N}\r\n<N bytes>`, `\Seen` flags, and `BODY.PEEK`.
 */
class ImapClient(
    private val transportFactory: ImapTransportFactory = SocketImapTransportFactory(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeoutMs: Int = 12_000
) {
    suspend fun testConnection(config: ImapConfig): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
            }
        }
    }

    suspend fun fetchRecentEmails(config: ImapConfig): Result<List<EmailEintrag>> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
                val uids = session.searchAllUids()
                if (uids.isEmpty()) return@withSession emptyList()
                val latestUids = uids.takeLast(config.maxMessages.coerceIn(1, 50))
                session.fetchMessages(latestUids).sortedByDescending { it.imapUid ?: it.id }
            }
        }
    }

    suspend fun setSeenFlag(config: ImapConfig, uid: Long, seen: Boolean): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            withSession(config) { session ->
                session.selectFolder(config.folder)
                val op = if (seen) "+FLAGS.SILENT" else "-FLAGS.SILENT"
                session.command("UID STORE $uid $op (\\Seen)")
                Unit
            }
        }
    }

    private fun <T> withSession(config: ImapConfig, block: (ImapSession) -> T): T {
        val transport = transportFactory.connect(config.host.trim(), config.port, config.useTls, timeoutMs)
        val session = ImapSession(transport)
        return try {
            session.expectGreeting()
            session.login(config.username.trim(), config.password)
            val result = block(session)
            runCatching { session.logout() }
            result
        } finally {
            transport.close()
        }
    }

    private class ImapSession(private val transport: ImapTransport) {
        private val reader = BufferedInputStream(transport.input)
        private val writer = transport.output
        private var tagCounter = 0

        fun expectGreeting() {
            val line = readLineBytes()
            val text = String(line, Charsets.UTF_8)
            if (!text.startsWith("* OK", ignoreCase = true) && !text.startsWith("* PREAUTH", ignoreCase = true)) {
                throw IOException("Unerwartete IMAP-Begrüßung: $text")
            }
        }

        fun login(username: String, password: String) {
            try {
                command("LOGIN ${quoteImapString(username)} ${quoteImapString(password)}")
            } catch (e: ImapCommandException) {
                throw IOException("Anmeldung fehlgeschlagen: Benutzername oder App-Passwort prüfen (${e.detail})")
            }
        }

        fun selectFolder(folder: String): Int {
            val result = command("SELECT ${quoteImapString(folder)}")
            for (line in result.lines) {
                val match = existsRegex.find(line.text)
                if (match != null) {
                    return match.groupValues[1].toIntOrNull() ?: 0
                }
            }
            return 0
        }

        fun searchAllUids(): List<Long> {
            val result = command("UID SEARCH ALL")
            val uids = mutableListOf<Long>()
            for (line in result.lines) {
                if (line.text.startsWith("* SEARCH", ignoreCase = true)) {
                    line.text.removePrefix("* SEARCH").trim()
                        .split(Regex("""\s+"""))
                        .mapNotNull { it.toLongOrNull() }
                        .forEach { uids += it }
                }
            }
            return uids.sorted()
        }

        fun fetchMessages(uids: List<Long>): List<EmailEintrag> {
            val uidSet = uids.joinToString(",")
            val result = command(
                "UID FETCH $uidSet (UID FLAGS BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] BODY.PEEK[TEXT]<0.8192>)"
            )
            return parseFetchLines(result.lines)
        }

        fun logout() {
            command("LOGOUT")
        }

        fun command(rawCommand: String): ImapTaggedResult {
            tagCounter += 1
            val tag = "A%04d".format(tagCounter)
            val payload = "$tag $rawCommand\r\n".toByteArray(Charsets.UTF_8)
            writer.write(payload)
            writer.flush()

            val collected = mutableListOf<ImapResponseLine>()
            while (true) {
                val lineText = String(readLineBytes(), Charsets.ISO_8859_1)
                val literalMatch = literalSuffixRegex.find(lineText)
                if (literalMatch != null) {
                    val literalLen = literalMatch.groupValues[1].toInt()
                    val literalBytes = readExactBytes(literalLen)
                    collected += ImapResponseLine(lineText, literalBytes)
                    continue
                }
                if (lineText.startsWith("$tag ")) {
                    val remainder = lineText.removePrefix("$tag ").trim()
                    val spaceIdx = remainder.indexOf(' ')
                    val status = if (spaceIdx > 0) remainder.substring(0, spaceIdx) else remainder
                    val detail = if (spaceIdx > 0) remainder.substring(spaceIdx + 1) else ""
                    if (!status.equals("OK", ignoreCase = true)) {
                        throw ImapCommandException(status, detail)
                    }
                    return ImapTaggedResult(status, detail, collected)
                }
                collected += ImapResponseLine(lineText, null)
            }
        }

        private fun readLineBytes(): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val b = reader.read()
                if (b == -1) {
                    if (out.size() == 0) throw EOFException("Verbindung vom IMAP-Server unerwartet geschlossen")
                    break
                }
                if (b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return out.toByteArray()
        }

        private fun readExactBytes(count: Int): ByteArray {
            val buffer = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = reader.read(buffer, offset, count - offset)
                if (read == -1) throw EOFException("Unvollständiges IMAP-Literal ($offset/$count Bytes)")
                offset += read
            }
            return buffer
        }

        private fun quoteImapString(value: String): String {
            val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
            return "\"$escaped\""
        }
    }

    internal class ImapCommandException(val status: String, val detail: String) :
        IOException("IMAP $status: $detail")

    internal companion object {
        private val existsRegex = Regex("""^\*\s+(\d+)\s+EXISTS\b""", RegexOption.IGNORE_CASE)
        private val literalSuffixRegex = Regex("""\{(\d+)}$""")
        private val fetchStartRegex = Regex("""^\*\s+\d+\s+FETCH\s+\((.*)$""", RegexOption.IGNORE_CASE)
        private val uidRegex = Regex("""\bUID\s+(\d+)\b""", RegexOption.IGNORE_CASE)
        private val flagsRegex = Regex("""\bFLAGS\s+\(([^)]*)\)""", RegexOption.IGNORE_CASE)

        internal fun parseFetchLines(lines: List<ImapResponseLine>): List<EmailEintrag> {
            val result = mutableListOf<EmailEintrag>()
            var currentMeta = StringBuilder()
            var currentHeaderBytes: ByteArray? = null
            var currentBodyBytes: ByteArray? = null
            var inFetch = false

            fun flushCurrent() {
                if (!inFetch) return
                val meta = currentMeta.toString()
                val uid = uidRegex.find(meta)?.groupValues?.get(1)?.toLongOrNull()
                if (uid != null) {
                    val flags = flagsRegex.find(meta)?.groupValues?.get(1).orEmpty()
                    val isSeen = flags.contains("\\Seen", ignoreCase = true)
                    val headerText = String(currentHeaderBytes ?: ByteArray(0), Charsets.ISO_8859_1)
                    val parsed = MimeDecoder.parseHeaders(headerText)
                    val snippet = MimeDecoder.extractTextSnippet(
                        rawBody = currentBodyBytes ?: ByteArray(0),
                        topContentType = parsed.contentType,
                        topTransferEncoding = parsed.transferEncoding
                    )
                    result += EmailEintrag(
                        id = uid,
                        absender = parsed.from,
                        betreff = parsed.subject,
                        inhalt = snippet,
                        datum = parsed.date,
                        gelesen = isSeen,
                        imapUid = uid,
                        quelle = EmailQuelle.IMAP
                    )
                }
                inFetch = false
                currentMeta = StringBuilder()
                currentHeaderBytes = null
                currentBodyBytes = null
            }

            for (line in lines) {
                val fetchMatch = fetchStartRegex.find(line.text)
                if (fetchMatch != null) {
                    flushCurrent()
                    inFetch = true
                    currentMeta.append(fetchMatch.groupValues[1])
                    if (line.literal != null) {
                        assignLiteral(line.text, line.literal,
                            onHeader = { currentHeaderBytes = it },
                            onBody = { currentBodyBytes = it },
                            fallback = {
                                if (currentHeaderBytes == null) currentHeaderBytes = it else currentBodyBytes = it
                            }
                        )
                    }
                    if (line.literal == null && line.text.trimEnd().endsWith(")")) {
                        flushCurrent()
                    }
                } else if (inFetch) {
                    currentMeta.append(' ').append(line.text)
                    if (line.literal != null) {
                        assignLiteral(line.text, line.literal,
                            onHeader = { currentHeaderBytes = it },
                            onBody = { currentBodyBytes = it },
                            fallback = {
                                if (currentHeaderBytes == null) currentHeaderBytes = it else currentBodyBytes = it
                            }
                        )
                    } else if (line.text.trim() == ")") {
                        flushCurrent()
                    }
                }
            }
            flushCurrent()
            return result
        }

        private inline fun assignLiteral(
            lineText: String,
            bytes: ByteArray,
            onHeader: (ByteArray) -> Unit,
            onBody: (ByteArray) -> Unit,
            fallback: (ByteArray) -> Unit
        ) {
            val upper = lineText.uppercase()
            when {
                upper.contains("BODY[HEADER") -> onHeader(bytes)
                upper.contains("BODY[TEXT") || upper.contains("BODY[1") -> onBody(bytes)
                else -> fallback(bytes)
            }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/data/email/ImapAccountStore.kt`

Persistiert die IMAP-Kontodaten über `AtomicJsonStore` und verschlüsselt das Passwort via `SecretCipher`.

```kotlin
package com.example.morgenbriefing.data.email

import com.example.morgenbriefing.data.security.SecretCipher
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import org.json.JSONObject
import java.io.File

class ImapAccountStore(
    file: File,
    private val cipher: SecretCipher
) {
    private val store = AtomicJsonStore(
        file = file,
        backupCorruptFile = false,
        fromJson = { o ->
            ImapConfig(
                host = o.optString("host", ""),
                port = o.optInt("port", 993),
                username = o.optString("username", ""),
                password = cipher.decrypt(o.optString("encryptedPassword", "")),
                folder = o.optString("folder", "INBOX").ifBlank { "INBOX" },
                useTls = o.optBoolean("useTls", true),
                maxMessages = o.optInt("maxMessages", 20)
            )
        },
        toJson = { cfg ->
            JSONObject()
                .put("host", cfg.host)
                .put("port", cfg.port)
                .put("username", cfg.username)
                .put("encryptedPassword", cipher.encrypt(cfg.password))
                .put("folder", cfg.folder)
                .put("useTls", cfg.useTls)
                .put("maxMessages", cfg.maxMessages)
        }
    )

    fun load(): ImapConfig? = store.loadObject()?.takeIf { it.host.isNotBlank() && it.username.isNotBlank() }

    suspend fun save(config: ImapConfig?) = store.saveObject(config)
}
```

---

## 6. Verkehr, Routing & RouteAdvisor (`data/traffic`)

### `app/src/main/java/com/example/morgenbriefing/data/traffic/TrafficModels.kt`

Domänenmodelle für Routen (`TrafficRoute`), Routenkandidaten (`RouteCandidate`), Risikostufen (`RisikoStufe`), Status (`VerkehrsStatus`) und Empfehlungen (`RouteAdvice`).

```kotlin
package com.example.morgenbriefing.data.traffic

data class GeoPoint(
    val lat: Double,
    val lon: Double,
    val displayName: String = ""
)

data class RouteCandidate(
    val summary: String,
    val durationMinutes: Int,
    val distanceKm: Double,
    val waypointLat: Double? = null,
    val waypointLon: Double? = null
)

enum class RisikoStufe(val label: String) {
    NIEDRIG("Niedrig"),
    MITTEL("Mittel"),
    HOCH("Hoch")
}

enum class VerkehrsStatus(val label: String) {
    FREIE_FAHRT("Freie Fahrt 🟢"),
    LEICHTER_STAU("Leichter Stau 🟡"),
    STAU("Zähflüssig 🔴");

    fun next(): VerkehrsStatus = when (this) {
        FREIE_FAHRT -> LEICHTER_STAU
        LEICHTER_STAU -> STAU
        STAU -> FREIE_FAHRT
    }

    companion object {
        fun fromLabel(label: String): VerkehrsStatus =
            entries.firstOrNull { it.label == label } ?: when {
                label.contains("Stau", ignoreCase = true) && !label.contains("Leichter", ignoreCase = true) -> STAU
                label.contains("Zäh", ignoreCase = true) -> STAU
                label.contains("Leicht", ignoreCase = true) -> LEICHTER_STAU
                else -> FREIE_FAHRT
            }
    }
}

data class RouteAdvice(
    val titel: String,
    val erklaerung: String,
    val empfehlung: String,
    val risikoStufe: RisikoStufe,
    val geschaetzteDauerMinuten: Int,
    val zeitErsparnisMinuten: Int = 0,
    val bessereAlternative: RouteCandidate? = null,
    val quelleHinweis: String = ""
)

data class TrafficRoute(
    val id: Long,
    val name: String,
    val von: String,
    val nach: String,
    val dauerMinuten: Int,
    val verkehrslage: String,
    val distanzKm: Double? = null,
    val hauptachse: String? = null,
    val alternativen: List<RouteCandidate> = emptyList(),
    val bewertung: RouteAdvice? = null,
    val letztePruefung: String? = null,
    val startKoordinaten: GeoPoint? = null,
    val zielKoordinaten: GeoPoint? = null
)
```

### `app/src/main/java/com/example/morgenbriefing/data/traffic/RoutingService.kt`

Keyless Geocoding (Nominatim + Direktkoordinaten) und Alternativrouten-Abfrage (OSRM `alternatives=3`, `steps=true`) inkl. Waypoint-Extraktion.

```kotlin
package com.example.morgenbriefing.data.traffic

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class RoutingLookupResult(
    val start: GeoPoint,
    val destination: GeoPoint,
    val candidates: List<RouteCandidate>
)

/**
 * Keyless geocoding + multi-alternative driving route lookup using OpenStreetMap Nominatim and OSRM.
 */
class RoutingService(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val httpGet: (String) -> String = ::defaultHttpGet
) {
    private val geocodeCache = ConcurrentHashMap<String, GeoPoint>()

    suspend fun fetchRoutes(fromQuery: String, toQuery: String): Result<RoutingLookupResult> =
        withContext(ioDispatcher) {
            runCatching {
                val start = resolveLocation(fromQuery)
                val end = resolveLocation(toQuery)
                val osrmUrl = String.format(
                    Locale.US,
                    "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?alternatives=3&overview=false&steps=true",
                    start.lon,
                    start.lat,
                    end.lon,
                    end.lat
                )
                val json = httpGet(osrmUrl)
                val candidates = parseOsrmRoutesJson(json)
                if (candidates.isEmpty()) {
                    throw IOException("Keine befahrbare Route zwischen „$fromQuery“ und „$toQuery“ gefunden.")
                }
                RoutingLookupResult(start = start, destination = end, candidates = candidates)
            }
        }

    private fun resolveLocation(rawQuery: String): GeoPoint {
        val trimmed = rawQuery.trim()
        parseDirectCoordinates(trimmed)?.let { return it }

        val cacheKey = trimmed.lowercase(Locale.ROOT)
        geocodeCache[cacheKey]?.let { return it }

        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1&addressdetails=0"
        val response = httpGet(url)
        val point = parseNominatimJson(response, trimmed)
            ?: throw IOException("Ort nicht gefunden: „$trimmed“. Tipp: Stadt oder Straße mitangeben.")
        geocodeCache[cacheKey] = point
        return point
    }

    internal companion object {
        private val coordRegex = Regex("""^\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*$""")

        internal fun parseDirectCoordinates(input: String): GeoPoint? {
            val match = coordRegex.matchEntire(input) ?: return null
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lon = match.groupValues[2].toDoubleOrNull() ?: return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return GeoPoint(lat = lat, lon = lon, displayName = input)
        }

        internal fun parseNominatimJson(jsonText: String, fallbackName: String): GeoPoint? {
            val arr = JSONArray(jsonText)
            if (arr.length() == 0) return null
            val first = arr.getJSONObject(0)
            val lat = first.getString("lat").toDoubleOrNull() ?: return null
            val lon = first.getString("lon").toDoubleOrNull() ?: return null
            val display = first.optString("display_name", fallbackName).ifBlank { fallbackName }
            return GeoPoint(lat = lat, lon = lon, displayName = display)
        }

        internal fun parseOsrmRoutesJson(jsonText: String): List<RouteCandidate> {
            val root = JSONObject(jsonText)
            if (root.optString("code") != "Ok") return emptyList()
            val routes = root.optJSONArray("routes") ?: return emptyList()
            val list = mutableListOf<RouteCandidate>()

            for (i in 0 until routes.length()) {
                val r = routes.getJSONObject(i)
                val durationMin = (r.optDouble("duration", 0.0) / 60.0).roundToInt().coerceAtLeast(1)
                val distanceKm = ((r.optDouble("distance", 0.0) / 100.0).roundToInt() / 10.0)
                val legs = r.optJSONArray("legs")
                val leg0 = if (legs != null && legs.length() > 0) legs.getJSONObject(0) else null

                val summary = buildRouteSummary(leg0, i)
                val waypoint = extractMidpointWaypoint(leg0)
                list += RouteCandidate(
                    summary = summary,
                    durationMinutes = durationMin,
                    distanceKm = distanceKm,
                    waypointLat = waypoint?.first,
                    waypointLon = waypoint?.second
                )
            }
            return list
        }

        private fun buildRouteSummary(leg: JSONObject?, index: Int): String {
            val rawSummary = leg?.optString("summary", "").orEmpty().trim()
            if (rawSummary.isNotBlank()) return rawSummary

            val steps = leg?.optJSONArray("steps") ?: return "Route ${index + 1}"
            val roads = linkedSetOf<String>()
            for (s in 0 until steps.length()) {
                val step = steps.getJSONObject(s)
                val ref = step.optString("ref", "").trim()
                val name = step.optString("name", "").trim()
                val label = ref.ifBlank { name }
                if (label.isNotBlank()) roads += label
                if (roads.size >= 2) break
            }
            return if (roads.isNotEmpty()) roads.joinToString(" / ") else "Route ${index + 1}"
        }

        private fun extractMidpointWaypoint(leg: JSONObject?): Pair<Double, Double>? {
            val steps = leg?.optJSONArray("steps") ?: return null
            if (steps.length() < 3) return null
            val midStep = steps.getJSONObject(steps.length() / 2)
            val maneuver = midStep.optJSONObject("maneuver") ?: return null
            val loc = maneuver.optJSONArray("location") ?: return null
            if (loc.length() < 2) return null
            val lon = loc.getDouble(0)
            val lat = loc.getDouble(1)
            return lat to lon
        }

        private fun defaultHttpGet(urlString: String): String {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "MorgenBriefing-Android/1.0")
                setRequestProperty("Accept", "application/json")
            }
            return try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (code !in 200..299) {
                    throw IOException("HTTP $code von Routing-Dienst")
                }
                body
            } finally {
                conn.disconnect()
            }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/data/traffic/RouteAdvisor.kt`

Intelligente Verkehrs- und Routenbewertung aus OSRM-Alternativen, aktuellem Wetter, Berufsverkehr-Zeitfenstern und gemeldeter Verkehrslage.

```kotlin
package com.example.morgenbriefing.data.traffic

import com.example.morgenbriefing.Wetter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Intelligent traffic & route interpreter combining OSRM route candidates,
 * live weather conditions, time-of-day rush hours, and user-reported congestion.
 */
object RouteAdvisor {

    private val highwayRegex = Regex("""\b(A\s?\d+|B\s?\d+|Autobahn|Tangente|Ring|Schnellstraße)\b""", RegexOption.IGNORE_CASE)

    fun analyzeRoute(
        route: TrafficRoute,
        candidates: List<RouteCandidate>,
        wetter: Wetter?,
        now: LocalTime = LocalTime.now(),
        dayOfWeek: DayOfWeek = LocalDate.now().dayOfWeek
    ): RouteAdvice {
        val status = VerkehrsStatus.fromLabel(route.verkehrslage)
        val isWeekday = dayOfWeek != DayOfWeek.SATURDAY && dayOfWeek != DayOfWeek.SUNDAY
        val isMorningRush = isWeekday && now.hour in 7..9
        val isEveningRush = isWeekday && now.hour in 16..18
        val isRushHour = isMorningRush || isEveningRush

        val weatherPenalty = weatherDelayRatio(wetter)
        val weatherLabel = weatherFactorLabel(wetter)
        val rushLabel = when {
            isMorningRush -> "morgendlicher Berufsverkehr"
            isEveningRush -> "abendlicher Feierabendverkehr"
            else -> null
        }

        if (candidates.isEmpty()) {
            return buildOfflineAdvice(route, status, weatherPenalty, weatherLabel, isRushHour, rushLabel)
        }

        val primary = candidates.first()
        val primaryIsHighway = isMajorArterial(primary.summary)
        val primaryEst = estimateAdjustedMinutes(
            baseMinutes = primary.durationMinutes,
            status = status,
            isMajorRoad = primaryIsHighway,
            weatherPenalty = weatherPenalty,
            isRushHour = isRushHour,
            isPrimaryRoute = true
        )

        val alternatives = candidates.drop(1)
        val evaluatedAlts = alternatives.map { alt ->
            val altIsHighway = isMajorArterial(alt.summary)
            val altEst = estimateAdjustedMinutes(
                baseMinutes = alt.durationMinutes,
                status = status,
                isMajorRoad = altIsHighway,
                weatherPenalty = weatherPenalty,
                isRushHour = isRushHour,
                isPrimaryRoute = false
            )
            alt to altEst
        }

        val bestAltPair = evaluatedAlts.minByOrNull { it.second }
        val risk = calculateRisk(status, weatherPenalty, isRushHour)

        if (bestAltPair != null) {
            val (bestAlt, bestAltEst) = bestAltPair
            val savedMinutes = primaryEst - bestAltEst
            val minorDetour = (bestAlt.distanceKm - primary.distanceKm) <= 4.0

            // Recommend alternative when it actually saves time OR matches time while bypassing congested major highway
            val bypassesCongestedHighway = primaryIsHighway &&
                !isMajorArterial(bestAlt.summary) &&
                status != VerkehrsStatus.FREIE_FAHRT &&
                bestAltEst <= primaryEst + 1 &&
                minorDetour

            if (savedMinutes >= 2 || bypassesCongestedHighway) {
                val effectiveSaving = savedMinutes.coerceAtLeast(1)
                val factors = buildFactorList(status, weatherLabel, rushLabel)
                val explanation = buildString {
                    append("Hauptroute über „${primary.summary}“ (${primary.durationMinutes} Min Basis, ${formatKm(primary.distanceKm)}) ")
                    if (factors.isNotEmpty()) {
                        append("ist durch ${factors.joinToString(", ")} belastet (ca. $primaryEst Min). ")
                    } else {
                        append("dauert aktuell ca. $primaryEst Min. ")
                    }
                    append("Die Alternative über „${bestAlt.summary}“ (${formatKm(bestAlt.distanceKm)}, ca. $bestAltEst Min) ")
                    if (bypassesCongestedHighway && savedMinutes < 2) {
                        append("umgeht die belastete Hauptachse und bietet ein stabileres Durchkommen.")
                    } else {
                        append("spart voraussichtlich rund $effectiveSaving Min Fahrzeit.")
                    }
                }
                return RouteAdvice(
                    titel = "Ausweichroute über ${bestAlt.summary}",
                    erklaerung = explanation,
                    empfehlung = "Alternative in Maps starten (~$bestAltEst Min statt ~$primaryEst Min)",
                    risikoStufe = risk,
                    geschaetzteDauerMinuten = bestAltEst,
                    zeitErsparnisMinuten = effectiveSaving,
                    bessereAlternative = bestAlt,
                    quelleHinweis = "OSRM-Routenvergleich + Wetter/Tageszeit"
                )
            }
        }

        val bufferMinutes = (primaryEst - primary.durationMinutes).coerceAtLeast(0)
        val factors = buildFactorList(status, weatherLabel, rushLabel)
        val explanation = buildString {
            append("Hauptroute über „${primary.summary}“ (${primary.durationMinutes} Min Basis, ${formatKm(primary.distanceKm)}) ")
            if (factors.isNotEmpty()) {
                append("hat durch ${factors.joinToString(", ")} ca. +$bufferMinutes Min Pufferbedarf (gesamt ~$primaryEst Min). ")
            } else {
                append("läuft voraussichtlich störungsfrei (~$primaryEst Min). ")
            }
            if (bestAltPair != null) {
                val (alt, altEst) = bestAltPair
                val diff = (altEst - primaryEst).coerceAtLeast(1)
                append("Geprüfte Alternative „${alt.summary}“ (${formatKm(alt.distanceKm)}) wäre ca. $diff Min langsamer.")
            } else {
                append("Keine schnellere Alternativroute verfügbar.")
            }
        }

        val action = when {
            bufferMinutes >= 5 -> "$bufferMinutes Min früher losfahren • Live-Stau in Maps prüfen"
            status == VerkehrsStatus.FREIE_FAHRT && weatherPenalty == 0.0 -> "Hauptroute beibehalten • Reguläre Abfahrt"
            else -> "Hauptroute beibehalten • ${bufferMinutes.coerceAtLeast(2)} Min Puffer einplanen"
        }

        return RouteAdvice(
            titel = if (bufferMinutes >= 5) "Hauptroute mit Puffer (${primary.summary})" else "Hauptroute optimal (${primary.summary})",
            erklaerung = explanation,
            empfehlung = action,
            risikoStufe = risk,
            geschaetzteDauerMinuten = primaryEst,
            zeitErsparnisMinuten = 0,
            bessereAlternative = null,
            quelleHinweis = "OSRM-Routenvergleich + Wetter/Tageszeit"
        )
    }

    private fun buildOfflineAdvice(
        route: TrafficRoute,
        status: VerkehrsStatus,
        weatherPenalty: Double,
        weatherLabel: String?,
        isRushHour: Boolean,
        rushLabel: String?
    ): RouteAdvice {
        val est = estimateAdjustedMinutes(
            baseMinutes = route.dauerMinuten.coerceAtLeast(1),
            status = status,
            isMajorRoad = true,
            weatherPenalty = weatherPenalty,
            isRushHour = isRushHour,
            isPrimaryRoute = true
        )
        val buffer = (est - route.dauerMinuten).coerceAtLeast(0)
        val factors = buildFactorList(status, weatherLabel, rushLabel)
        val risk = calculateRisk(status, weatherPenalty, isRushHour)

        val explanation = if (factors.isEmpty()) {
            "Aktuell keine besonderen Verzögerungsfaktoren erkannt. Geschätzte Fahrzeit: ca. $est Min."
        } else {
            "Aktive Einflussfaktoren: ${factors.joinToString(", ")}. Geschätzte Fahrzeit inkl. Puffer: ca. $est Min (+$buffer Min)."
        }
        val recommendation = if (buffer >= 4) {
            "$buffer Min früher starten und Ausweichroute direkt in Google Maps prüfen"
        } else {
            "Normale Abfahrt • Optional Live-Verkehr in Maps öffnen"
        }

        return RouteAdvice(
            titel = if (buffer >= 4) "Erhöhter Zeitpuffer nötig" else "Lage im Rahmen",
            erklaerung = explanation,
            empfehlung = recommendation,
            risikoStufe = risk,
            geschaetzteDauerMinuten = est,
            zeitErsparnisMinuten = 0,
            bessereAlternative = null,
            quelleHinweis = "Lokale Bewertung (tippe „Route analysieren“ für echte Alternativen)"
        )
    }

    internal fun estimateAdjustedMinutes(
        baseMinutes: Int,
        status: VerkehrsStatus,
        isMajorRoad: Boolean,
        weatherPenalty: Double,
        isRushHour: Boolean,
        isPrimaryRoute: Boolean
    ): Int {
        val statusRatio = when (status) {
            VerkehrsStatus.FREIE_FAHRT -> 0.0
            VerkehrsStatus.LEICHTER_STAU -> if (isPrimaryRoute) (if (isMajorRoad) 0.22 else 0.14) else 0.08
            VerkehrsStatus.STAU -> if (isPrimaryRoute) (if (isMajorRoad) 0.42 else 0.25) else 0.12
        }
        val rushRatio = if (isRushHour) {
            if (isPrimaryRoute) (if (isMajorRoad) 0.18 else 0.10) else 0.07
        } else 0.0

        val totalRatio = statusRatio + rushRatio + weatherPenalty
        return (baseMinutes * (1.0 + totalRatio)).roundToInt().coerceAtLeast(baseMinutes)
    }

    private fun weatherDelayRatio(wetter: Wetter?): Double = when (wetter?.code) {
        null -> 0.0
        in listOf(95, 96, 99, 71, 73, 75, 77, 85, 86) -> 0.25
        in listOf(45, 48, 61, 63, 65, 66, 67, 80, 81, 82) -> 0.15
        in listOf(51, 53, 55, 56, 57) -> 0.08
        else -> 0.0
    }

    private fun weatherFactorLabel(wetter: Wetter?): String? = when (wetter?.code) {
        null -> null
        in listOf(95, 96, 99) -> "Gewitter (+Brems-/Sichtpuffer)"
        in listOf(71, 73, 75, 77, 85, 86) -> "Schnee/Glättegefahr"
        in listOf(61, 63, 65, 66, 67, 80, 81, 82) -> "Regen / nasse Fahrbahn"
        in listOf(45, 48) -> "Nebel / eingeschränkte Sicht"
        in listOf(51, 53, 55, 56, 57) -> "leichter Nieselregen"
        else -> null
    }

    private fun calculateRisk(status: VerkehrsStatus, weatherPenalty: Double, isRushHour: Boolean): RisikoStufe {
        val score = (when (status) {
            VerkehrsStatus.FREIE_FAHRT -> 0
            VerkehrsStatus.LEICHTER_STAU -> 2
            VerkehrsStatus.STAU -> 4
        }) + (if (weatherPenalty >= 0.15) 2 else if (weatherPenalty > 0.0) 1 else 0) + (if (isRushHour) 1 else 0)
        return when {
            score >= 4 -> RisikoStufe.HOCH
            score >= 2 -> RisikoStufe.MITTEL
            else -> RisikoStufe.NIEDRIG
        }
    }

    private fun buildFactorList(
        status: VerkehrsStatus,
        weatherLabel: String?,
        rushLabel: String?
    ): List<String> = buildList {
        if (status != VerkehrsStatus.FREIE_FAHRT) add(status.label.substringBefore(" 🟡").substringBefore(" 🔴"))
        if (rushLabel != null) add(rushLabel)
        if (weatherLabel != null) add(weatherLabel)
    }

    private fun isMajorArterial(summary: String): Boolean = highwayRegex.containsMatchIn(summary)

    private fun formatKm(km: Double): String = String.format(Locale.GERMANY, "%.1f km", km)
}
```

---

## 7. Wetter, Kalender, Theme & Einstiegspunkt

### `app/src/main/java/com/example/morgenbriefing/Wetter.kt`

Open-Meteo REST-Client (`HttpURLConnection` auf `Dispatchers.IO`), Wettertext- und Icon-Mapper.

```kotlin
package com.example.morgenbriefing

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Wetter(
    val jetzt: Double,
    val max: Double,
    val min: Double,
    val regenWahrscheinlichkeit: Int,
    val code: Int
)

// Location settings (Karlsruhe) - Adjust latitude & longitude for your location
const val LAT = 49.0069
const val LON = 8.4037
const val ORTSNAME = "Karlsruhe"

suspend fun ladeWetter(): Wetter = withContext(Dispatchers.IO) {
    val url = URL(
        "https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                "&timezone=auto&forecast_days=1"
    )
    val verbindung = url.openConnection() as HttpURLConnection
    try {
        verbindung.connectTimeout = 10_000
        verbindung.readTimeout = 10_000
        val text = verbindung.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val aktuell = json.getJSONObject("current")
        val tag = json.getJSONObject("daily")
        Wetter(
            jetzt = aktuell.getDouble("temperature_2m"),
            code = aktuell.getInt("weather_code"),
            max = tag.getJSONArray("temperature_2m_max").getDouble(0),
            min = tag.getJSONArray("temperature_2m_min").getDouble(0),
            regenWahrscheinlichkeit = tag.getJSONArray("precipitation_probability_max").optInt(0)
        )
    } finally {
        verbindung.disconnect()
    }
}

fun wetterText(code: Int): String = when (code) {
    0 -> "Klar"
    1 -> "Überwiegend klar"
    2 -> "Teils bewölkt"
    3 -> "Bedeckt"
    45, 48 -> "Nebel"
    51, 53, 55, 56, 57 -> "Nieselregen"
    61, 63, 65, 66, 67 -> "Regen"
    71, 73, 75, 77 -> "Schnee"
    80, 81, 82 -> "Regenschauer"
    85, 86 -> "Schneeschauer"
    95, 96, 99 -> "Gewitter"
    else -> "Unbekannt"
}

fun wetterIcon(code: Int): ImageVector = when (code) {
    0, 1 -> Icons.Default.WbSunny
    2, 3 -> Icons.Default.Cloud
    45, 48 -> Icons.Default.Cloud
    51, 53, 55, 56, 57 -> Icons.Default.Grain
    61, 63, 65, 66, 67, 80, 81, 82 -> Icons.Default.WaterDrop
    71, 73, 75, 77, 85, 86 -> Icons.Default.AcUnit
    95, 96, 99 -> Icons.Default.Thunderstorm
    else -> Icons.Default.Cloud
}
```

### `app/src/main/java/com/example/morgenbriefing/Kalender.kt`

Abfrage der heutigen Termine über `CalendarContract.Instances` inklusive UTC-Prüfung für ganztägige Ereignisse.

```kotlin
package com.example.morgenbriefing

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class Termin(
    val titel: String,
    val beginn: Long,
    val ende: Long,
    val ganztaegig: Boolean,
    val ort: String?
)

fun ladeTermine(context: Context): List<Termin> {
    val heute = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val von = heute.atStartOfDay(zone).toInstant().toEpochMilli()
    val bis = heute.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
        ContentUris.appendId(it, von)
        ContentUris.appendId(it, bis)
    }.build()

    val projektion = arrayOf(
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.EVENT_LOCATION
    )

    val liste = mutableListOf<Termin>()
    context.contentResolver.query(
        uri, projektion, null, null, "${CalendarContract.Instances.BEGIN} ASC"
    )?.use { c ->
        while (c.moveToNext()) {
            val beginn = c.getLong(1)
            val ende = c.getLong(2)
            val ganz = c.getInt(3) == 1
            if (ganz) {
                // Ganztägige Termine sind in UTC gespeichert: Datum gesondert prüfen
                val tagBeginn = Instant.ofEpochMilli(beginn).atZone(ZoneOffset.UTC).toLocalDate()
                val tagEnde = Instant.ofEpochMilli(ende).atZone(ZoneOffset.UTC).toLocalDate()
                if (heute.isBefore(tagBeginn) || !heute.isBefore(tagEnde)) continue
            }
            liste += Termin(
                titel = c.getString(0) ?: "(ohne Titel)",
                beginn = beginn,
                ende = ende,
                ganztaegig = ganz,
                ort = c.getString(4)?.takeIf { it.isNotBlank() }
            )
        }
    }
    return liste.sortedWith(compareByDescending<Termin> { it.ganztaegig }.thenBy { it.beginn })
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/theme/Color.kt`

Material-3-Farbpalette für Light/Dark Mode sowie Kachel-Verläufe.

```kotlin
package com.example.morgenbriefing.ui.theme

import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0F172A)
val InkSoft = Color(0xFF475569)
val Paper = Color(0xFFF4F6FB)
val Cloud = Color(0xFFE6EAF4)
val Night = Color(0xFF0B1020)
val NightSurface = Color(0xFF151B2E)

val Indigo = Color(0xFF4F46E5)
val IndigoDeep = Color(0xFF3730A3)
val Teal = Color(0xFF0D9488)
val TealDeep = Color(0xFF0F766E)
val Orange = Color(0xFFEA580C)
val OrangeDeep = Color(0xFF9A3412)

val Sky = Color(0xFF0EA5E9)
val SkyDeep = Color(0xFF0369A1)
val Slate = Color(0xFF64748B)
val SlateDeep = Color(0xFF334155)
val RainBlue = Color(0xFF2563EB)
val RainDeep = Color(0xFF1E3A8A)
val Violet = Color(0xFF7C3AED)
val VioletDeep = Color(0xFF4C1D95)
val Cyan = Color(0xFF0891B2)
val CyanDeep = Color(0xFF164E63)

val Rose = Color(0xFFE11D48)
val RoseDeep = Color(0xFF9F1239)
val Emerald = Color(0xFF059669)
val EmeraldDeep = Color(0xFF065F46)
val Fuchsia = Color(0xFFC026D3)
val FuchsiaDeep = Color(0xFF86198F)
```

### `app/src/main/java/com/example/morgenbriefing/ui/theme/Type.kt`

Material-3-Typografie.

```kotlin
package com.example.morgenbriefing.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Set of Material typography styles to start with
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    )
    /* Other default text styles to override
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
    */
)
```

### `app/src/main/java/com/example/morgenbriefing/ui/theme/Theme.kt`

Theme-Composable mit automatischer Dark-Mode-Erkennung.

```kotlin
package com.example.morgenbriefing.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Indigo, onPrimary = Color.White,
    background = Paper, onBackground = Ink,
    surface = Color.White, onSurface = Ink,
    surfaceVariant = Cloud, onSurfaceVariant = InkSoft
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF818CF8), onPrimary = Night,
    background = Night, onBackground = Color(0xFFE2E8F0),
    surface = NightSurface, onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1F2742), onSurfaceVariant = Color(0xFF94A3B8)
)

@Composable
fun MorgenbriefingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content
    )
}

@Composable
fun MorgenBriefingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) = MorgenbriefingTheme(darkTheme = darkTheme, content = content)
```

### `app/src/main/java/com/example/morgenbriefing/MainActivity.kt`

Single-Activity-Host mit Laufzeitberechtigungen, `DashboardViewModel` + Fach-ViewModels und `onResume`-Aktualisierung.

```kotlin
package com.example.morgenbriefing

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.example.morgenbriefing.ui.DashboardScreen
import com.example.morgenbriefing.ui.theme.MorgenbriefingTheme

class MainActivity : ComponentActivity() {
    private val dashboardVm: DashboardViewModel by viewModels()
    private val vm: BriefingViewModel by viewModels()
    private val einkauf: EinkaufViewModel by viewModels()
    private val tabletten: TablettenViewModel by viewModels()
    private val email: EmailViewModel by viewModels()
    private val verkehr: VerkehrViewModel by viewModels()
    private val tagebuch: TagebuchViewModel by viewModels()

    private val kalenderLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.kalenderErlaubtSetzen(it) }

    private val benachrichtigungLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                benachrichtigungLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            MorgenbriefingTheme {
                DashboardScreen(dashboardVm, vm, einkauf, tabletten, email, verkehr, tagebuch) {
                    kalenderLauncher.launch(Manifest.permission.READ_CALENDAR)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.laden()
        if (email.hatImapKonto && email.letzteAktualisierung == null) {
            email.aktualisieren()
        }
    }
}
```

---

## 8. ViewModels & Alarm-Empfänger

### `app/src/main/java/com/example/morgenbriefing/DashboardViewModel.kt`

`SavedStateHandle`-gestütztes ViewModel für die geöffnete Kachel.

```kotlin
package com.example.morgenbriefing

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.morgenbriefing.ui.Kachel
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds top-level UI navigation state inside [SavedStateHandle] so the currently
 * opened tile survives configuration changes (screen rotation) and process death.
 */
class DashboardViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {
    val offeneKachelName: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_OPEN_TILE, null)

    fun oeffnen(kachel: Kachel?) {
        savedStateHandle[KEY_OPEN_TILE] = kachel?.name
    }

    fun schliessen() {
        savedStateHandle[KEY_OPEN_TILE] = null
    }

    private companion object {
        const val KEY_OPEN_TILE = "open_tile"
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/BriefingViewModel.kt`

Asynchrones Parallel-Laden von Wetter und Kalenderterminen.

```kotlin
package com.example.morgenbriefing

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

class BriefingViewModel(app: Application) : AndroidViewModel(app) {
    var wetter by mutableStateOf<Wetter?>(null)
    var wetterFehler by mutableStateOf(false)
    var termine by mutableStateOf<List<Termin>?>(null)
    var laedt by mutableStateOf(false)
    var aktualisiert by mutableStateOf<LocalTime?>(null)
    var kalenderErlaubt by mutableStateOf(
        ContextCompat.checkSelfPermission(app, Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED
    )

    fun kalenderErlaubtSetzen(ok: Boolean) {
        kalenderErlaubt = ok
        laden()
    }

    fun laden() {
        if (laedt) return
        viewModelScope.launch {
            laedt = true
            try {
                val ctx = getApplication<Application>()
                val wetterJob = async { runCatching { ladeWetter() } }
                val terminJob = async {
                    if (kalenderErlaubt) {
                        runCatching { withContext(Dispatchers.IO) { ladeTermine(ctx) } }
                    } else null
                }
                val neu = wetterJob.await().getOrNull()
                if (neu != null) wetter = neu
                wetterFehler = wetter == null
                terminJob.await()?.getOrNull()?.let { termine = it }
                aktualisiert = LocalTime.now()
            } finally {
                laedt = false
            }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/EmailViewModel.kt`

Verwaltet direkten IMAP-Sync, verschlüsselte Kontodaten, lokale Notizen und bidirektionale `\Seen`-Synchronisierung.

```kotlin
package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.email.EmailEintrag
import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapAccountStore
import com.example.morgenbriefing.data.email.ImapClient
import com.example.morgenbriefing.data.email.ImapConfig
import com.example.morgenbriefing.data.security.AndroidKeyStoreCipher
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class EmailViewModel(app: Application) : AndroidViewModel(app) {
    private val emailStore = AtomicJsonStore(
        file = File(app.filesDir, "email.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            EmailEintrag(
                id = o.getLong("id"),
                absender = o.getString("absender"),
                betreff = o.getString("betreff"),
                inhalt = o.optString("inhalt", ""),
                datum = o.optString("datum", "Heute"),
                gelesen = o.optBoolean("gelesen", false),
                imapUid = if (o.has("imapUid") && !o.isNull("imapUid")) o.getLong("imapUid") else null,
                quelle = runCatching { EmailQuelle.valueOf(o.optString("quelle", EmailQuelle.LOKAL.name)) }
                    .getOrDefault(EmailQuelle.LOKAL)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("absender", it.absender)
                .put("betreff", it.betreff)
                .put("inhalt", it.inhalt)
                .put("datum", it.datum)
                .put("gelesen", it.gelesen)
                .put("imapUid", it.imapUid)
                .put("quelle", it.quelle.name)
        }
    )

    private val accountStore = ImapAccountStore(
        file = File(app.filesDir, "email_imap_config.json"),
        cipher = AndroidKeyStoreCipher()
    )
    private val imapClient = ImapClient()

    var emails by mutableStateOf(emailStore.loadList())
        private set

    var imapConfig by mutableStateOf(accountStore.load())
        private set

    var istLaden by mutableStateOf(false)
        private set

    var fehlerMeldung by mutableStateOf<String?>(null)
        private set

    var statusMeldung by mutableStateOf<String?>(null)
        private set

    var letzteAktualisierung by mutableStateOf<LocalTime?>(null)
        private set

    val hatImapKonto: Boolean
        get() = imapConfig?.isConfigured == true

    private fun speichern(neu: List<EmailEintrag>) {
        emails = neu
        viewModelScope.launch { emailStore.saveList(neu) }
    }

    fun aktualisieren() {
        val cfg = imapConfig
        if (cfg == null || !cfg.isConfigured || istLaden) return

        viewModelScope.launch {
            istLaden = true
            fehlerMeldung = null
            imapClient.fetchRecentEmails(cfg)
                .onSuccess { imapMails ->
                    val lokaleNotizen = emails.filter { it.quelle == EmailQuelle.LOKAL }
                    speichern(imapMails + lokaleNotizen)
                    letzteAktualisierung = LocalTime.now()
                    statusMeldung = "${imapMails.size} IMAP-Nachrichten synchronisiert"
                }
                .onFailure { err ->
                    fehlerMeldung = err.message ?: "IMAP-Abruf fehlgeschlagen"
                }
            istLaden = false
        }
    }

    fun imapKonfigurierenUndTesten(
        host: String,
        port: Int,
        username: String,
        password: String,
        folder: String,
        useTls: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val cleanHost = host.trim()
        val cleanUser = username.trim()
        val cleanFolder = folder.trim().ifBlank { "INBOX" }
        val effectivePassword = if (password.isNotBlank()) password else imapConfig?.password.orEmpty()

        val candidate = ImapConfig(
            host = cleanHost,
            port = port,
            username = cleanUser,
            password = effectivePassword,
            folder = cleanFolder,
            useTls = useTls
        )
        if (!candidate.isConfigured) {
            fehlerMeldung = "Bitte Server, Port, Benutzername und Passwort vollständig ausfüllen."
            return
        }

        viewModelScope.launch {
            istLaden = true
            fehlerMeldung = null
            statusMeldung = null
            val testResult = imapClient.testConnection(candidate)
            testResult
                .onSuccess { messageCount ->
                    accountStore.save(candidate)
                    imapConfig = candidate
                    statusMeldung = "Verbunden ($cleanFolder: $messageCount Nachrichten)"
                    onSuccess()
                    imapClient.fetchRecentEmails(candidate)
                        .onSuccess { imapMails ->
                            val lokaleNotizen = emails.filter { it.quelle == EmailQuelle.LOKAL }
                            speichern(imapMails + lokaleNotizen)
                            letzteAktualisierung = LocalTime.now()
                        }
                        .onFailure { err ->
                            fehlerMeldung = err.message ?: "Postfach konnte nicht geladen werden"
                        }
                }
                .onFailure { err ->
                    fehlerMeldung = err.message ?: "Verbindung zum IMAP-Server fehlgeschlagen"
                }
            istLaden = false
        }
    }

    fun imapTrennen() {
        viewModelScope.launch {
            accountStore.save(null)
            imapConfig = null
            statusMeldung = "IMAP-Konto getrennt"
            fehlerMeldung = null
            speichern(emails.filter { it.quelle == EmailQuelle.LOKAL })
        }
    }

    fun hinzufuegen(absender: String, betreff: String, inhalt: String) {
        val abs = absender.trim()
        val betr = betreff.trim()
        if (abs.isEmpty() || betr.isEmpty()) return
        val jetzt = try {
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (_: Exception) {
            "08:00"
        }
        val e = EmailEintrag(
            id = System.currentTimeMillis(),
            absender = abs,
            betreff = betr,
            inhalt = inhalt.trim(),
            datum = jetzt,
            gelesen = false,
            quelle = EmailQuelle.LOKAL
        )
        speichern(listOf(e) + emails)
    }

    fun gelesenUmschalten(e: EmailEintrag) {
        val neuerStatus = !e.gelesen
        speichern(emails.map { if (it.id == e.id) it.copy(gelesen = neuerStatus) else it })

        val cfg = imapConfig
        val uid = e.imapUid
        if (e.quelle == EmailQuelle.IMAP && uid != null && cfg != null && cfg.isConfigured) {
            viewModelScope.launch {
                imapClient.setSeenFlag(cfg, uid, neuerStatus)
                    .onFailure { err ->
                        // Roll back local flag on server sync error so UI remains consistent
                        speichern(emails.map { if (it.id == e.id) it.copy(gelesen = !neuerStatus) else it })
                        fehlerMeldung = "Status-Sync fehlgeschlagen: ${err.message}"
                    }
            }
        }
    }

    fun loeschen(e: EmailEintrag) {
        speichern(emails.filter { it.id != e.id })
    }

    fun fehlerZuruecksetzen() {
        fehlerMeldung = null
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/VerkehrViewModel.kt`

Verwaltet `TrafficRoute`-Listen, startet Live-Routenanalysen (`RoutingService` + `RouteAdvisor`) und reagiert auf Wetteränderungen.

```kotlin
package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import com.example.morgenbriefing.data.traffic.GeoPoint
import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteAdvice
import com.example.morgenbriefing.data.traffic.RouteAdvisor
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.RoutingService
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class VerkehrViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "verkehr.json"),
        backupCorruptFile = true,
        fromJson = ::routeFromJson,
        toJson = ::routeToJson
    )
    private val routingService = RoutingService()

    var routen by mutableStateOf(store.loadList(::standardRouten))
        private set

    var analysiertRouteId by mutableStateOf<Long?>(null)
        private set

    var fehlerMeldung by mutableStateOf<String?>(null)
        private set

    private fun standardRouten(): List<TrafficRoute> = listOf(
        TrafficRoute(
            id = 1L,
            name = "Arbeitsweg",
            von = "Karlsruhe Hbf",
            nach = "Karlsruhe Marktplatz",
            dauerMinuten = 12,
            verkehrslage = VerkehrsStatus.FREIE_FAHRT.label
        )
    )

    private fun speichern(neu: List<TrafficRoute>) {
        routen = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(
        name: String,
        von: String,
        nach: String,
        dauerMinuten: Int,
        verkehrslage: String,
        wetter: Wetter? = null
    ) {
        val n = name.trim()
        val s = von.trim()
        val z = nach.trim()
        if (n.isEmpty() || s.isEmpty() || z.isEmpty()) return

        val initial = TrafficRoute(
            id = System.currentTimeMillis(),
            name = n,
            von = s,
            nach = z,
            dauerMinuten = dauerMinuten.coerceAtLeast(1),
            verkehrslage = verkehrslage
        )
        val mitAdvice = initial.copy(
            bewertung = RouteAdvisor.analyzeRoute(initial, emptyList(), wetter)
        )
        speichern(routen + mitAdvice)
        routeAnalysieren(mitAdvice, wetter)
    }

    fun loeschen(r: TrafficRoute) {
        speichern(routen.filter { it.id != r.id })
    }

    fun verkehrslageAktualisieren(
        r: TrafficRoute,
        neueLage: String,
        neueDauer: Int,
        wetter: Wetter? = null
    ) {
        val basis = r.copy(verkehrslage = neueLage, dauerMinuten = neueDauer)
        val aktualisierteBewertung = RouteAdvisor.analyzeRoute(basis, basis.alternativen, wetter)
        val aktualisiert = basis.copy(bewertung = aktualisierteBewertung)
        speichern(routen.map { if (it.id == r.id) aktualisiert else it })
    }

    fun routeAnalysieren(r: TrafficRoute, wetter: Wetter?) {
        if (analysiertRouteId != null) return
        viewModelScope.launch {
            analysiertRouteId = r.id
            fehlerMeldung = null
            routingService.fetchRoutes(r.von, r.nach)
                .onSuccess { lookup ->
                    val haupt = lookup.candidates.first()
                    val basisRoute = r.copy(
                        dauerMinuten = haupt.durationMinutes,
                        distanzKm = haupt.distanceKm,
                        hauptachse = haupt.summary,
                        alternativen = lookup.candidates,
                        startKoordinaten = lookup.start,
                        zielKoordinaten = lookup.destination,
                        letztePruefung = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                    )
                    val advice = RouteAdvisor.analyzeRoute(basisRoute, lookup.candidates, wetter)
                    val fertig = basisRoute.copy(bewertung = advice)
                    speichern(routen.map { if (it.id == r.id) fertig else it })
                }
                .onFailure { err ->
                    val offlineAdvice = RouteAdvisor.analyzeRoute(r, r.alternativen, wetter)
                    val fallbackRoute = r.copy(bewertung = offlineAdvice)
                    speichern(routen.map { if (it.id == r.id) fallbackRoute else it })
                    fehlerMeldung = err.message ?: "Routenabfrage fehlgeschlagen"
                }
            analysiertRouteId = null
        }
    }

    fun bewertungenMitWetterAktualisieren(wetter: Wetter?) {
        if (routen.isEmpty()) return
        val aktualisiert = routen.map { r ->
            r.copy(bewertung = RouteAdvisor.analyzeRoute(r, r.alternativen, wetter))
        }
        speichern(aktualisiert)
    }

    fun fehlerZuruecksetzen() {
        fehlerMeldung = null
    }

    private companion object {
        fun routeFromJson(o: JSONObject): TrafficRoute {
            val altsArr = o.optJSONArray("alternativen")
            val alts = if (altsArr != null) {
                List(altsArr.length()) { idx -> candidateFromJson(altsArr.getJSONObject(idx)) }
            } else emptyList()

            val adviceObj = o.optJSONObject("bewertung")
            val startObj = o.optJSONObject("startKoordinaten")
            val endObj = o.optJSONObject("zielKoordinaten")

            return TrafficRoute(
                id = o.getLong("id"),
                name = o.getString("name"),
                von = o.getString("von"),
                nach = o.getString("nach"),
                dauerMinuten = o.optInt("dauerMinuten", 15),
                verkehrslage = o.optString("verkehrslage", VerkehrsStatus.FREIE_FAHRT.label),
                distanzKm = if (o.has("distanzKm") && !o.isNull("distanzKm")) o.getDouble("distanzKm") else null,
                hauptachse = o.optString("hauptachse", "").ifBlank { null },
                alternativen = alts,
                bewertung = adviceObj?.let(::adviceFromJson),
                letztePruefung = o.optString("letztePruefung", "").ifBlank { null },
                startKoordinaten = startObj?.let(::geoFromJson),
                zielKoordinaten = endObj?.let(::geoFromJson)
            )
        }

        fun routeToJson(r: TrafficRoute): JSONObject = JSONObject().apply {
            put("id", r.id)
            put("name", r.name)
            put("von", r.von)
            put("nach", r.nach)
            put("dauerMinuten", r.dauerMinuten)
            put("verkehrslage", r.verkehrslage)
            r.distanzKm?.let { put("distanzKm", it) }
            r.hauptachse?.let { put("hauptachse", it) }
            if (r.alternativen.isNotEmpty()) {
                put("alternativen", JSONArray().apply { r.alternativen.forEach { put(candidateToJson(it)) } })
            }
            r.bewertung?.let { put("bewertung", adviceToJson(it)) }
            r.letztePruefung?.let { put("letztePruefung", it) }
            r.startKoordinaten?.let { put("startKoordinaten", geoToJson(it)) }
            r.zielKoordinaten?.let { put("zielKoordinaten", geoToJson(it)) }
        }

        fun candidateFromJson(o: JSONObject) = RouteCandidate(
            summary = o.optString("summary", "Route"),
            durationMinutes = o.optInt("durationMinutes", 15),
            distanceKm = o.optDouble("distanceKm", 0.0),
            waypointLat = if (o.has("waypointLat") && !o.isNull("waypointLat")) o.getDouble("waypointLat") else null,
            waypointLon = if (o.has("waypointLon") && !o.isNull("waypointLon")) o.getDouble("waypointLon") else null
        )

        fun candidateToJson(c: RouteCandidate) = JSONObject().apply {
            put("summary", c.summary)
            put("durationMinutes", c.durationMinutes)
            put("distanceKm", c.distanceKm)
            c.waypointLat?.let { put("waypointLat", it) }
            c.waypointLon?.let { put("waypointLon", it) }
        }

        fun adviceFromJson(o: JSONObject) = RouteAdvice(
            titel = o.optString("titel", ""),
            erklaerung = o.optString("erklaerung", ""),
            empfehlung = o.optString("empfehlung", ""),
            risikoStufe = runCatching { RisikoStufe.valueOf(o.optString("risikoStufe", RisikoStufe.NIEDRIG.name)) }
                .getOrDefault(RisikoStufe.NIEDRIG),
            geschaetzteDauerMinuten = o.optInt("geschaetzteDauerMinuten", 15),
            zeitErsparnisMinuten = o.optInt("zeitErsparnisMinuten", 0),
            bessereAlternative = o.optJSONObject("bessereAlternative")?.let(::candidateFromJson),
            quelleHinweis = o.optString("quelleHinweis", "")
        )

        fun adviceToJson(a: RouteAdvice) = JSONObject().apply {
            put("titel", a.titel)
            put("erklaerung", a.erklaerung)
            put("empfehlung", a.empfehlung)
            put("risikoStufe", a.risikoStufe.name)
            put("geschaetzteDauerMinuten", a.geschaetzteDauerMinuten)
            put("zeitErsparnisMinuten", a.zeitErsparnisMinuten)
            a.bessereAlternative?.let { put("bessereAlternative", candidateToJson(it)) }
            put("quelleHinweis", a.quelleHinweis)
        }

        fun geoFromJson(o: JSONObject) = GeoPoint(
            lat = o.getDouble("lat"),
            lon = o.getDouble("lon"),
            displayName = o.optString("displayName", "")
        )

        fun geoToJson(g: GeoPoint) = JSONObject()
            .put("lat", g.lat)
            .put("lon", g.lon)
            .put("displayName", g.displayName)
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/EinkaufViewModel.kt`

Einkaufslisten-Logik auf Basis von `AtomicJsonStore`.

```kotlin
package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

enum class ArtikelStatus { INAKTIV, AKTIV, ERLEDIGT }

data class Artikel(val id: Long, val name: String, val status: ArtikelStatus)

class EinkaufViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "einkauf.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            Artikel(
                id = o.getLong("id"),
                name = o.getString("name"),
                status = runCatching { ArtikelStatus.valueOf(o.getString("status")) }
                    .getOrDefault(ArtikelStatus.AKTIV)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("status", it.status.name)
        }
    )

    var artikel by mutableStateOf(store.loadList())
        private set

    private fun speichern(neu: List<Artikel>) {
        artikel = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(eingabe: String) {
        val name = eingabe.trim()
        if (name.isEmpty()) return
        val vorhanden = artikel.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (vorhanden != null) {
            speichern(artikel.map { if (it.id == vorhanden.id) it.copy(status = ArtikelStatus.AKTIV) else it })
        } else {
            speichern(artikel + Artikel(System.currentTimeMillis(), name, ArtikelStatus.AKTIV))
        }
    }

    fun antippen(a: Artikel) {
        val neu = when (a.status) {
            ArtikelStatus.AKTIV -> ArtikelStatus.ERLEDIGT
            ArtikelStatus.ERLEDIGT -> ArtikelStatus.AKTIV
            ArtikelStatus.INAKTIV -> ArtikelStatus.AKTIV
        }
        speichern(artikel.map { if (it.id == a.id) it.copy(status = neu) else it })
    }

    fun loeschen(a: Artikel) = speichern(artikel.filter { it.id != a.id })

    fun einkaufAbschliessen() = speichern(
        artikel.map { if (it.status == ArtikelStatus.ERLEDIGT) it.copy(status = ArtikelStatus.INAKTIV) else it }
    )
}
```

### `app/src/main/java/com/example/morgenbriefing/TagebuchViewModel.kt`

Tagebuch-Einträge nach ISO-Datum auf Basis von `AtomicJsonStore`.

```kotlin
package com.example.morgenbriefing

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TagebuchEintrag(
    val datumIso: String,
    val stimmung: String,
    val text: String,
    val zeit: String
)

class TagebuchViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "tagebuch.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            TagebuchEintrag(
                datumIso = o.getString("datumIso"),
                stimmung = o.optString("stimmung", "😊 Gut"),
                text = o.optString("text", ""),
                zeit = o.optString("zeit", "")
            )
        },
        toJson = {
            JSONObject()
                .put("datumIso", it.datumIso)
                .put("stimmung", it.stimmung)
                .put("text", it.text)
                .put("zeit", it.zeit)
        }
    )

    var eintraege by mutableStateOf(store.loadList())
        private set

    val heuteDatumIso: String
        get() = LocalDate.now().toString()

    val heutigerEintrag: TagebuchEintrag?
        get() = eintraege.firstOrNull { it.datumIso == heuteDatumIso }

    private fun speichern(neu: List<TagebuchEintrag>) {
        eintraege = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun eintragSpeichern(text: String, stimmung: String, datumIso: String = heuteDatumIso) {
        val t = text.trim()
        val formattedDatum = try {
            LocalDate.parse(datumIso).format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMANY))
        } catch (_: Exception) {
            datumIso
        }
        val existiert = eintraege.firstOrNull { it.datumIso == datumIso }
        val neuEintrag = TagebuchEintrag(
            datumIso = datumIso,
            stimmung = stimmung,
            text = t,
            zeit = formattedDatum
        )
        val neuListe = if (existiert != null) {
            eintraege.map { if (it.datumIso == datumIso) neuEintrag else it }
        } else {
            listOf(neuEintrag) + eintraege
        }
        speichern(neuListe)
    }

    fun loeschen(eintrag: TagebuchEintrag) {
        speichern(eintraege.filter { it.datumIso != eintrag.datumIso })
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/TablettenViewModel.kt`

Medikamentenverwaltung mit exakter `AlarmManager`-Planung (`setExactAndAllowWhileIdle` + `SecurityException`-Fallback).

```kotlin
package com.example.morgenbriefing

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale

enum class TablettenStatus { AKTIV, EINGENOMMEN, INAKTIV }

data class Tablette(
    val id: Long,
    val name: String,
    val stunde: Int,
    val minute: Int,
    val status: TablettenStatus,
    val notiz: String = "",
    val erinnerungAktiv: Boolean = true
) {
    val uhrzeitFormatted: String
        get() = String.format(Locale.getDefault(), "%02d:%02d", stunde, minute)
}

class TablettenViewModel(app: Application) : AndroidViewModel(app) {
    private val store = AtomicJsonStore(
        file = File(app.filesDir, "tabletten.json"),
        backupCorruptFile = true,
        fromJson = { o ->
            Tablette(
                id = o.getLong("id"),
                name = o.getString("name"),
                stunde = o.optInt("stunde", 8),
                minute = o.optInt("minute", 0),
                status = runCatching { TablettenStatus.valueOf(o.getString("status")) }
                    .getOrDefault(TablettenStatus.AKTIV),
                notiz = o.optString("notiz", ""),
                erinnerungAktiv = o.optBoolean("erinnerungAktiv", true)
            )
        },
        toJson = {
            JSONObject()
                .put("id", it.id)
                .put("name", it.name)
                .put("stunde", it.stunde)
                .put("minute", it.minute)
                .put("status", it.status.name)
                .put("notiz", it.notiz)
                .put("erinnerungAktiv", it.erinnerungAktiv)
        }
    )

    var tabletten by mutableStateOf(store.loadList())
        private set

    init {
        tabletten.forEach { alarmPlanen(it) }
    }

    private fun speichern(neu: List<Tablette>) {
        tabletten = neu
        viewModelScope.launch { store.saveList(neu) }
    }

    fun hinzufuegen(name: String, stunde: Int, minute: Int, notiz: String = "", erinnerungAktiv: Boolean = true) {
        val bereinigterName = name.trim()
        if (bereinigterName.isEmpty()) return
        val t = Tablette(
            id = System.currentTimeMillis(),
            name = bereinigterName,
            stunde = stunde,
            minute = minute,
            status = TablettenStatus.AKTIV,
            notiz = notiz.trim(),
            erinnerungAktiv = erinnerungAktiv
        )
        val neu = tabletten + t
        speichern(neu)
        alarmPlanen(t)
    }

    fun antippen(t: Tablette) {
        val neuStatus = when (t.status) {
            TablettenStatus.AKTIV -> TablettenStatus.EINGENOMMEN
            TablettenStatus.EINGENOMMEN -> TablettenStatus.AKTIV
            TablettenStatus.INAKTIV -> TablettenStatus.AKTIV
        }
        val geaendert = t.copy(status = neuStatus)
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
        alarmPlanen(geaendert)
    }

    fun notizSpeichern(t: Tablette, neueNotiz: String) {
        val geaendert = t.copy(notiz = neueNotiz.trim())
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
    }

    fun erinnerungUmschalten(t: Tablette) {
        val geaendert = t.copy(erinnerungAktiv = !t.erinnerungAktiv)
        speichern(tabletten.map { if (it.id == t.id) geaendert else it })
        alarmPlanen(geaendert)
    }

    fun loeschen(t: Tablette) {
        alarmLoeschen(t.id)
        speichern(tabletten.filter { it.id != t.id })
    }

    fun tagZuruecksetzen() {
        val neu = tabletten.map {
            if (it.status == TablettenStatus.EINGENOMMEN) it.copy(status = TablettenStatus.AKTIV) else it
        }
        speichern(neu)
        neu.forEach { alarmPlanen(it) }
    }

    private fun alarmPlanen(t: Tablette) {
        val ctx = getApplication<Application>()
        val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ctx, TablettenAlarmReceiver::class.java).apply {
            putExtra("TABLETTE_NAME", t.name)
            putExtra("TABLETTE_ID", t.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            ctx,
            t.id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!t.erinnerungAktiv || t.status != TablettenStatus.AKTIV) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val jetzt = Calendar.getInstance()
        val ziel = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, t.stunde)
            set(Calendar.MINUTE, t.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(jetzt)) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    ziel.timeInMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    ziel.timeInMillis,
                    pendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                ziel.timeInMillis,
                pendingIntent
            )
        }
    }

    private fun alarmLoeschen(id: Long) {
        val ctx = getApplication<Application>()
        val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ctx, TablettenAlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            ctx,
            id.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/TablettenAlarmReceiver.kt`

`BroadcastReceiver` für hochpriorisierte Alarm-Benachrichtigungen mit `NotificationChannel`.

```kotlin
package com.example.morgenbriefing

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class TablettenAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra("TABLETTE_NAME") ?: "Tablette"
        val id = intent.getLongExtra("TABLETTE_ID", 0L)

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build()

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tabletten-Erinnerungen",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Lautstarke Benachrichtigungen mit Alarmton für die Tabletteneinnahme"
                setSound(alarmUri, audioAttributes)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
            }
            notificationManager.createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id.toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Tabletten-Erinnerung 💊")
            .setContentText("Zeit für die Einnahme: $name")
            .setSound(alarmUri)
            .setVibrate(longArrayOf(0, 500, 200, 500))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager.notify(id.toInt(), notification)
    }

    companion object {
        const val CHANNEL_ID = "tabletten_erinnerung_channel"
    }
}
```

---

## 9. Modulare Compose-UI (`ui/`)

### `app/src/main/java/com/example/morgenbriefing/ui/DashboardScreen.kt`

Zentraler Screen-Container mit `AnimatedContent`, `BackHandler`, `PullToRefreshBox` und adaptivem 2-/3-Spalten-Raster.

```kotlin
package com.example.morgenbriefing.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.DashboardViewModel
import com.example.morgenbriefing.EinkaufViewModel
import com.example.morgenbriefing.EmailViewModel
import com.example.morgenbriefing.TablettenViewModel
import com.example.morgenbriefing.TagebuchViewModel
import com.example.morgenbriefing.VerkehrViewModel
import com.example.morgenbriefing.ui.components.KachelHoehe
import com.example.morgenbriefing.ui.details.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class Kachel { EMAIL, TERMINE, WETTER, VERKEHR, TABLETTEN, EINKAUF, TAGEBUCH }

@Composable
fun DashboardScreen(
    dashboardVm: DashboardViewModel,
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onKalenderErlauben: () -> Unit
) {
    val offenName by dashboardVm.offeneKachelName.collectAsState()
    val offen = offenName?.let { runCatching { Kachel.valueOf(it) }.getOrNull() }

    LaunchedEffect(vm.wetter) {
        verkehr.bewertungenMitWetterAktualisieren(vm.wetter)
    }

    BackHandler(enabled = offen != null) { dashboardVm.schliessen() }

    AnimatedContent(
        targetState = offen,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        transitionSpec = {
            (fadeIn(tween(260)) + scaleIn(initialScale = 0.94f, animationSpec = tween(260))) togetherWith
                fadeOut(tween(160))
        },
        label = "ansicht"
    ) { ziel ->
        if (ziel == null) {
            Uebersicht(vm, einkauf, tabletten, email, verkehr, tagebuch) { dashboardVm.oeffnen(it) }
        } else {
            Detail(
                kachel = ziel,
                vm = vm,
                einkauf = einkauf,
                tabletten = tabletten,
                email = email,
                verkehr = verkehr,
                tagebuch = tagebuch,
                onKalenderErlauben = onKalenderErlauben,
                onZurueck = { dashboardVm.schliessen() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Uebersicht(
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onOeffnen: (Kachel) -> Unit
) {
    val stunde = LocalTime.now().hour
    val gruss = when {
        stunde < 11 -> "Guten Morgen"
        stunde < 17 -> "Guten Tag"
        else -> "Guten Abend"
    }
    val datum = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY))

    PullToRefreshBox(
        isRefreshing = vm.laedt || email.istLaden,
        onRefresh = {
            vm.laden()
            email.aktualisieren()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 600.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Text(gruss, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text(
                        datum,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    vm.aktualisiert?.let {
                        Text(
                            "Aktualisiert ${it.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                if (isWide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelEmail(email, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EMAIL) }
                        KachelTermine(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TERMINE) }
                        KachelWetter(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.WETTER) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelVerkehr(verkehr, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.VERKEHR) }
                        KachelTabletten(tabletten, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TABLETTEN) }
                        KachelEinkauf(einkauf, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EINKAUF) }
                    }
                    KachelTagebuch(tagebuch, Modifier.fillMaxWidth().height(130.dp)) { onOeffnen(Kachel.TAGEBUCH) }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelEmail(email, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EMAIL) }
                        KachelTermine(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TERMINE) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelWetter(vm, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.WETTER) }
                        KachelVerkehr(verkehr, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.VERKEHR) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        KachelTabletten(tabletten, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.TABLETTEN) }
                        KachelEinkauf(einkauf, Modifier.weight(1f).height(KachelHoehe)) { onOeffnen(Kachel.EINKAUF) }
                    }
                    KachelTagebuch(tagebuch, Modifier.fillMaxWidth().height(130.dp)) { onOeffnen(Kachel.TAGEBUCH) }
                }
            }
        }
    }
}

@Composable
private fun Detail(
    kachel: Kachel,
    vm: BriefingViewModel,
    einkauf: EinkaufViewModel,
    tabletten: TablettenViewModel,
    email: EmailViewModel,
    verkehr: VerkehrViewModel,
    tagebuch: TagebuchViewModel,
    onKalenderErlauben: () -> Unit,
    onZurueck: () -> Unit
) {
    when (kachel) {
        Kachel.EMAIL -> EmailDetail(email, onZurueck)
        Kachel.VERKEHR -> VerkehrDetail(verkehr, vm, onZurueck)
        Kachel.TABLETTEN -> TablettenDetail(tabletten, onZurueck)
        Kachel.TAGEBUCH -> TagebuchDetail(tagebuch, onZurueck)
        Kachel.EINKAUF -> EinkaufDetail(einkauf, onZurueck)
        Kachel.TERMINE -> TermineDetail(vm, onKalenderErlauben, onZurueck)
        Kachel.WETTER -> WetterDetail(vm, onZurueck)
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/components/TileComponents.kt`

Wiederverwendbare Kachel-, Header-, Info- und Fehler-Komponenten.

```kotlin
package com.example.morgenbriefing.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.ui.theme.*
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val Weiss = Color.White
val KachelHoehe = 190.dp
val EmailFarben = Indigo to IndigoDeep
val TermineFarben = Teal to TealDeep
val VerkehrFarben = Orange to OrangeDeep
val TablettenFarben = Rose to RoseDeep
val EinkaufFarben = Emerald to EmeraldDeep
val TagebuchFarben = Fuchsia to FuchsiaDeep

fun wetterFarben(code: Int?): Pair<Color, Color> = when (code) {
    null, 0, 1 -> Sky to SkyDeep
    2, 3, 45, 48 -> Slate to SlateDeep
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> RainBlue to RainDeep
    71, 73, 75, 77, 85, 86 -> Cyan to CyanDeep
    95, 96, 99 -> Violet to VioletDeep
    else -> Sky to SkyDeep
}

fun wetterEmoji(code: Int): String = when (code) {
    0 -> "☀️"
    1 -> "🌤️"
    2 -> "⛅"
    3 -> "☁️"
    45, 48 -> "🌫️"
    51, 53, 55, 56, 57, 80, 81, 82 -> "🌦️"
    61, 63, 65, 66, 67 -> "🌧️"
    71, 73, 75, 77 -> "❄️"
    85, 86 -> "🌨️"
    95, 96, 99 -> "⛈️"
    else -> "🌡️"
}

fun uhrzeit(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
fun KachelRahmen(
    farben: Pair<Color, Color>,
    emoji: String,
    titel: String,
    index: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    inhalt: @Composable ColumnScope.() -> Unit
) {
    var sichtbar by rememberSaveable(titel) { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!sichtbar) {
            delay(index * 70L)
            sichtbar = true
        }
    }
    val a by animateFloatAsState(if (sichtbar) 1f else 0f, tween(380), label = "alpha")
    val v by animateDpAsState(if (sichtbar) 0.dp else 24.dp, tween(380), label = "versatz")
    val interaktion = remember { MutableInteractionSource() }
    val gedrueckt by interaktion.collectIsPressedAsState()
    val s by animateFloatAsState(if (gedrueckt) 0.97f else 1f, tween(120), label = "skala")

    Column(
        modifier
            .graphicsLayer {
                alpha = a
                translationY = v.toPx()
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(farben.first, farben.second)))
            .clickable(interactionSource = interaktion, indication = null, onClick = onClick)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Weiss.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) { Text(emoji, fontSize = 17.sp) }
            Spacer(Modifier.width(10.dp))
            Text(
                titel.uppercase(),
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        inhalt()
    }
}

@Composable
fun Pill(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Weiss.copy(alpha = 0.2f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(text, color = Weiss, style = MaterialTheme.typography.labelMedium) }
}

@Composable
fun ColumnScope.PlatzhalterInhalt(haupt: String, unter: String, pill: String) {
    Text(haupt, color = Weiss, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Text(unter, color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.weight(1f))
    Pill(pill)
}

@Composable
fun DetailRahmen(
    farben: Pair<Color, Color>,
    onZurueck: () -> Unit,
    kopf: @Composable ColumnScope.() -> Unit,
    inhalt: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                .background(Brush.linearGradient(listOf(farben.first, farben.second)))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            TextButton(
                onClick = onZurueck,
                colors = ButtonDefaults.textButtonColors(contentColor = Weiss)
            ) { Text("‹ Zurück") }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp).padding(bottom = 16.dp)) {
                kopf()
            }
        }
        Column(
            Modifier.padding(20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) { inhalt() }
    }
}

@Composable
fun KopfText(haupt: String, unter: String) {
    Text(haupt, color = Weiss, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(unter, color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun InfoKarte(titel: String, text: String) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/EmailDetail.kt`

E-Mail-Kachel und Detailansicht mit IMAP-Einrichtungsdialog, Presets und rotationssicheren Eingaben.

```kotlin
package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.EmailViewModel
import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapProviderPresets
import com.example.morgenbriefing.ui.components.*
import java.time.format.DateTimeFormatter

@Composable
fun KachelEmail(email: EmailViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(EmailFarben, "✉️", "E-Mail", 0, modifier, onClick) {
        val ungelesen = email.emails.count { !it.gelesen }
        val gesamt = email.emails.size
        when {
            !email.hatImapKonto && gesamt == 0 -> {
                Text("IMAP", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Postfach verbinden", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Einrichten")
            }
            gesamt == 0 -> {
                Text("Postfach", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Keine Nachrichten", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "IMAP aktiv" else "Tippen")
            }
            ungelesen > 0 -> {
                Text("$ungelesen", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("ungelesen", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "$gesamt • IMAP" else "$gesamt Nachrichten")
            }
            else -> {
                Text("Postfach", color = Weiss, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Alles gelesen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill(if (email.hatImapKonto) "$gesamt • IMAP" else "$gesamt Nachrichten")
            }
        }
    }
}

@Composable
fun EmailDetail(email: EmailViewModel, onZurueck: () -> Unit) {
    val liste = email.emails
    val ungelesen = liste.count { !it.gelesen }
    val cfg = email.imapConfig

    var showImapDialog by rememberSaveable { mutableStateOf(false) }
    var showLocalForm by rememberSaveable { mutableStateOf(false) }

    var absender by rememberSaveable { mutableStateOf("") }
    var betreff by rememberSaveable { mutableStateOf("") }
    var inhalt by rememberSaveable { mutableStateOf("") }

    var presetIdx by rememberSaveable { mutableIntStateOf(0) }
    var imapHost by rememberSaveable { mutableStateOf(cfg?.host ?: ImapProviderPresets[0].host) }
    var imapPort by rememberSaveable { mutableStateOf((cfg?.port ?: 993).toString()) }
    var imapUser by rememberSaveable { mutableStateOf(cfg?.username ?: "") }
    var imapPass by rememberSaveable { mutableStateOf("") }
    var imapFolder by rememberSaveable { mutableStateOf(cfg?.folder ?: "INBOX") }
    var imapTls by rememberSaveable { mutableStateOf(cfg?.useTls ?: true) }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    fun hinzu() {
        email.hinzufuegen(absender, betreff, inhalt)
        absender = ""
        betreff = ""
        inhalt = ""
        showLocalForm = false
    }

    if (showImapDialog) {
        AlertDialog(
            onDismissRequest = { if (!email.istLaden) showImapDialog = false },
            title = { Text("Direkter IMAP-Zugang") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Anbieter wählen (Passwort wird per Android Keystore AES-256 verschlüsselt):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ImapProviderPresets.forEachIndexed { idx, preset ->
                            FilterChip(
                                selected = presetIdx == idx,
                                onClick = {
                                    presetIdx = idx
                                    if (preset.host.isNotBlank()) {
                                        imapHost = preset.host
                                        imapPort = preset.port.toString()
                                        imapTls = preset.useTls
                                    }
                                },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = imapHost,
                        onValueChange = { imapHost = it },
                        label = { Text("IMAP-Server (z.B. imap.gmx.net)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = imapPort,
                            onValueChange = { imapPort = it.filter(Char::isDigit) },
                            label = { Text("Port") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(96.dp)
                        )
                        OutlinedTextField(
                            value = imapFolder,
                            onValueChange = { imapFolder = it },
                            label = { Text("Ordner") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = imapUser,
                        onValueChange = { imapUser = it },
                        label = { Text("E-Mail / Benutzername") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = imapPass,
                        onValueChange = { imapPass = it },
                        label = {
                            Text(if (cfg?.password?.isNotBlank() == true) "Passwort (leer = behalten)" else "Passwort / App-Passwort")
                        },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) "Verbergen" else "Zeigen", fontSize = 11.sp)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = imapTls, onCheckedChange = { imapTls = it })
                        Text("SSL/TLS-Verschlüsselung verwenden", style = MaterialTheme.typography.bodySmall)
                    }
                    email.fehlerMeldung?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !email.istLaden && imapHost.isNotBlank() && imapUser.isNotBlank(),
                    onClick = {
                        email.imapKonfigurierenUndTesten(
                            host = imapHost,
                            port = imapPort.toIntOrNull() ?: 993,
                            username = imapUser,
                            password = imapPass,
                            folder = imapFolder,
                            useTls = imapTls,
                            onSuccess = {
                                imapPass = ""
                                showImapDialog = false
                            }
                        )
                    }
                ) {
                    if (email.istLaden) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Testen & verbinden")
                }
            },
            dismissButton = {
                Row {
                    if (email.hatImapKonto) {
                        TextButton(
                            enabled = !email.istLaden,
                            onClick = {
                                email.imapTrennen()
                                showImapDialog = false
                            }
                        ) { Text("Trennen", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(enabled = !email.istLaden, onClick = { showImapDialog = false }) {
                        Text("Abbrechen")
                    }
                }
            }
        )
    }

    DetailRahmen(
        EmailFarben, onZurueck,
        kopf = {
            KopfText(
                "✉️ E-Mail",
                when {
                    !email.hatImapKonto -> "Kein IMAP-Konto verbunden"
                    ungelesen == 0 -> "Alle IMAP-Mails gelesen"
                    else -> "$ungelesen ungelesene Nachrichten"
                }
            )
        }
    ) {
        email.fehlerMeldung?.let { msg ->
            ErrorBanner(msg) { email.fehlerZuruecksetzen() }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (email.hatImapKonto) "IMAP: ${cfg?.username}" else "Direkter IMAP-Abruf",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (email.hatImapKonto) {
                                val sync = email.letzteAktualisierung?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                "${cfg?.host}:${cfg?.port} (${cfg?.folder})" + (if (sync != null) " • Sync $sync" else "")
                            } else {
                                "Verbinde dein Postfach per IMAPS (Port 993), um echte E-Mails inkl. Gelesen-Status direkt abzurufen."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                email.statusMeldung?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (email.hatImapKonto) {
                        Button(
                            onClick = { email.aktualisieren() },
                            enabled = !email.istLaden,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (email.istLaden) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Weiss)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text("Abrufen")
                        }
                        OutlinedButton(
                            onClick = {
                                imapHost = cfg?.host ?: imapHost
                                imapPort = (cfg?.port ?: 993).toString()
                                imapUser = cfg?.username ?: ""
                                imapFolder = cfg?.folder ?: "INBOX"
                                imapTls = cfg?.useTls ?: true
                                showImapDialog = true
                            }
                        ) { Text("Konto") }
                    } else {
                        Button(
                            onClick = { showImapDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("IMAP-Postfach verbinden") }
                    }
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { showLocalForm = !showLocalForm },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Lokale E-Mail-Notiz hinzufügen",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(if (showLocalForm) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showLocalForm) {
                    OutlinedTextField(
                        value = absender,
                        onValueChange = { absender = it },
                        label = { Text("Absender (z.B. Dr. Weber)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = betreff,
                        onValueChange = { betreff = it },
                        label = { Text("Betreff") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = inhalt,
                        onValueChange = { inhalt = it },
                        label = { Text("Inhalt / Notiz (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3
                    )
                    Button(
                        onClick = { hinzu() },
                        enabled = absender.isNotBlank() && betreff.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Notiz speichern") }
                }
            }
        }

        if (liste.isEmpty()) {
            InfoKarte(
                "Postfach leer",
                if (email.hatImapKonto) "Tippe oben auf „Abrufen“, um deine neuesten E-Mails zu laden."
                else "Verbinde oben dein IMAP-Konto oder lege eine lokale Notiz an."
            )
        } else {
            liste.forEach { e ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (!e.gelesen) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                e.absender,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    if (e.quelle == EmailQuelle.IMAP) "IMAP" else "Notiz",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(e.datum, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(e.betreff, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        if (e.inhalt.isNotBlank()) {
                            Text(
                                e.inhalt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { email.gelesenUmschalten(e) }) {
                                Text(if (e.gelesen) "Als ungelesen" else "Gelesen ✓")
                            }
                            TextButton(onClick = { email.loeschen(e) }) {
                                Text(
                                    if (e.quelle == EmailQuelle.IMAP) "Ausblenden" else "Löschen",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/TrafficDetail.kt`

Verkehrskachel und Detailansicht mit `RouteAdvice`-Erklärung, Alternativenliste und Google-Maps-Intent.

```kotlin
package com.example.morgenbriefing.ui.details

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.VerkehrViewModel
import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Emerald
import com.example.morgenbriefing.ui.theme.Orange
import com.example.morgenbriefing.ui.theme.Rose
import java.util.Locale

@Composable
fun KachelVerkehr(verkehr: VerkehrViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(VerkehrFarben, "🚗", "Verkehr", 3, modifier, onClick) {
        val erste = verkehr.routen.firstOrNull()
        if (erste == null) {
            Text("Verkehr", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Route anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            Pill("Tippen")
        } else {
            val anzeigeMinuten = erste.bewertung?.geschaetzteDauerMinuten ?: erste.dauerMinuten
            Text("$anzeigeMinuten Min", color = Weiss, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Text(
                erste.bewertung?.titel ?: erste.name,
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            val pillText = if ((erste.bewertung?.zeitErsparnisMinuten ?: 0) > 0) {
                "Alternativ -${erste.bewertung?.zeitErsparnisMinuten} Min"
            } else {
                erste.verkehrslage
            }
            Pill(pillText)
        }
    }
}

@Composable
fun VerkehrDetail(
    verkehr: VerkehrViewModel,
    briefingVm: BriefingViewModel,
    onZurueck: () -> Unit
) {
    val context = LocalContext.current
    val routen = verkehr.routen
    val aktuellesWetter = briefingVm.wetter

    var showCreateForm by rememberSaveable { mutableStateOf(routen.isEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var von by rememberSaveable { mutableStateOf("") }
    var nach by rememberSaveable { mutableStateOf("") }
    var dauer by rememberSaveable { mutableStateOf("15") }
    val verkehrsOptionen = remember { VerkehrsStatus.entries.map { it.label } }
    var gewaehlteLage by rememberSaveable { mutableStateOf(verkehrsOptionen[0]) }

    fun hinzu() {
        val d = dauer.toIntOrNull() ?: 15
        verkehr.hinzufuegen(name, von, nach, d, gewaehlteLage, aktuellesWetter)
        name = ""
        von = ""
        nach = ""
        dauer = "15"
        showCreateForm = false
    }

    DetailRahmen(
        VerkehrFarben, onZurueck,
        kopf = {
            KopfText("🚗 Verkehr & Routen", "${routen.size} Routen • Live-Analyse & Maps")
        }
    ) {
        verkehr.fehlerMeldung?.let { msg ->
            ErrorBanner(msg) { verkehr.fehlerZuruecksetzen() }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clickable { showCreateForm = !showCreateForm },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Neue Route hinzufügen",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(if (showCreateForm) "▲" else "▼", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (showCreateForm) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Bezeichnung (z.B. Arbeitsweg)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = von,
                            onValueChange = { von = it },
                            label = { Text("Von (Adresse/Stadt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = nach,
                            onValueChange = { nach = it },
                            label = { Text("Nach (Adresse/Stadt)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dauer,
                            onValueChange = { dauer = it.filter(Char::isDigit) },
                            label = { Text("Basis (Min)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(110.dp)
                        )
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceEvenly) {
                            verkehrsOptionen.forEach { lage ->
                                FilterChip(
                                    selected = gewaehlteLage == lage,
                                    onClick = { gewaehlteLage = lage },
                                    label = { Text(lage.takeLast(2)) }
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { hinzu() },
                        enabled = name.isNotBlank() && von.isNotBlank() && nach.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Route speichern & analysieren") }
                }
            }
        }

        if (routen.isEmpty()) {
            InfoKarte("Keine Routen", "Füge deine regelmäßigen Fahrstrecken mit Start- und Zieladresse hinzu.")
        } else {
            routen.forEach { r ->
                RouteAnalysisCard(
                    route = r,
                    isAnalyzing = verkehr.analysiertRouteId == r.id,
                    onAnalyze = { verkehr.routeAnalysieren(r, aktuellesWetter) },
                    onToggleStatus = {
                        val nextStatus = VerkehrsStatus.fromLabel(r.verkehrslage).next().label
                        verkehr.verkehrslageAktualisieren(r, nextStatus, r.dauerMinuten, aktuellesWetter)
                    },
                    onDelete = { verkehr.loeschen(r) },
                    onOpenMaps = { alt ->
                        openGoogleMapsDirections(
                            context = context,
                            route = r,
                            alternative = alt
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun RouteAnalysisCard(
    route: TrafficRoute,
    isAnalyzing: Boolean,
    onAnalyze: () -> Unit,
    onToggleStatus: () -> Unit,
    onDelete: () -> Unit,
    onOpenMaps: (RouteCandidate?) -> Unit
) {
    val advice = route.bewertung
    val riskColor = when (advice?.risikoStufe) {
        RisikoStufe.HOCH -> Rose
        RisikoStufe.MITTEL -> Orange
        else -> Emerald
    }

    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(route.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${route.von} ➔ ${route.nach}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    val est = advice?.geschaetzteDauerMinuten ?: route.dauerMinuten
                    Text("$est Min", fontWeight = FontWeight.Bold, color = Orange, style = MaterialTheme.typography.titleMedium)
                    route.distanzKm?.let { km ->
                        Text(
                            String.format(Locale.GERMANY, "%.1f km", km),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(route.verkehrslage, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                advice?.let {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = riskColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            "Risiko: ${it.risikoStufe.label}",
                            color = riskColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                route.letztePruefung?.let { ts ->
                    Text(
                        "• $ts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (advice != null) {
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (advice.bessereAlternative != null) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    }
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            advice.titel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(advice.erklaerung, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Empfehlung: ${advice.empfehlung}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (advice.quelleHinweis.isNotBlank()) {
                            Text(
                                advice.quelleHinweis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (route.alternativen.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Gefundene Routenoptionen:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    route.alternativen.forEachIndexed { idx, cand ->
                        val prefix = if (idx == 0) "Haupt" else "Alt $idx"
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "$prefix: ${cand.summary} (${cand.durationMinutes} Min, ${String.format(Locale.GERMANY, "%.1f km", cand.distanceKm)})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (idx > 0) {
                                TextButton(onClick = { onOpenMaps(cand) }) { Text("Maps") }
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onOpenMaps(advice?.bessereAlternative) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (advice?.bessereAlternative != null) "Alternative in Maps" else "In Maps starten")
                }
                OutlinedButton(
                    onClick = onAnalyze,
                    enabled = !isAnalyzing
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Analysieren")
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onToggleStatus) { Text("Lage ändern") }
                if (advice?.bessereAlternative != null) {
                    TextButton(onClick = { onOpenMaps(null) }) { Text("Hauptroute in Maps") }
                }
                TextButton(onClick = onDelete) {
                    Text("Löschen", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun openGoogleMapsDirections(
    context: Context,
    route: TrafficRoute,
    alternative: RouteCandidate?
) {
    val originParam = route.startKoordinaten?.let { "${it.lat},${it.lon}" } ?: route.von
    val destParam = route.zielKoordinaten?.let { "${it.lat},${it.lon}" } ?: route.nach
    val builder = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", originParam)
        .appendQueryParameter("destination", destParam)
        .appendQueryParameter("travelmode", "driving")

    if (alternative?.waypointLat != null && alternative.waypointLon != null) {
        builder.appendQueryParameter("waypoints", "${alternative.waypointLat},${alternative.waypointLon}")
    }

    val uri = builder.build()
    val mapsIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.google.android.apps.maps")
    }
    try {
        context.startActivity(mapsIntent)
    } catch (_: Exception) {
        val fallbackIntent = Intent(Intent.ACTION_VIEW, uri)
        try {
            context.startActivity(fallbackIntent)
        } catch (_: Exception) {
            Toast.makeText(context, "Keine Karten-App oder Browser gefunden.", Toast.LENGTH_SHORT).show()
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/MedicationDetail.kt`

Tablettenkachel und Detailansicht mit rotationssicherem Material-3-`TimePicker` und Notiz-Dialog.

```kotlin
package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.Tablette
import com.example.morgenbriefing.TablettenStatus
import com.example.morgenbriefing.TablettenViewModel
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Rose
import java.util.Locale

@Composable
fun KachelTabletten(tabletten: TablettenViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TablettenFarben, "💊", "Tabletten", 4, modifier, onClick) {
        val liste = tabletten.tabletten
        val faellig = liste.count { it.status == TablettenStatus.AKTIV }
        val gesamt = liste.size
        when {
            gesamt == 0 -> {
                Text("Leer", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Plan anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            faellig == 0 -> {
                Text("Alle da", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Alles eingenommen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt eingerichtet")
            }
            else -> {
                Text("$faellig", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("heute fällig", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt eingerichtet")
            }
        }
    }
}

@Composable
private fun TablettenZeile(
    t: Tablette,
    onTap: () -> Unit,
    onNotizBearbeiten: () -> Unit,
    onErinnerungToggle: () -> Unit,
    onLoeschen: () -> Unit
) {
    val inaktiv = t.status == TablettenStatus.INAKTIV
    val eingenommen = t.status == TablettenStatus.EINGENOMMEN
    val textFarbe = when {
        inaktiv -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        eingenommen -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (eingenommen) Modifier.background(Rose)
                    else Modifier.border(2.dp, if (inaktiv) Color.Gray.copy(alpha = 0.4f) else Rose, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (eingenommen) Text("✓", color = Weiss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(
                t.name,
                color = textFarbe,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (eingenommen) TextDecoration.LineThrough else null
            )
            Text(
                "⏰ ${t.uhrzeitFormatted} Uhr",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (t.notiz.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "📝 ${t.notiz}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onNotizBearbeiten) {
            Text("📝", fontSize = 16.sp)
        }
        IconButton(onClick = onErinnerungToggle) {
            Text(if (t.erinnerungAktiv) "🔔" else "🔕", fontSize = 16.sp)
        }
        TextButton(onClick = onLoeschen) {
            Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun TablettenAbschnitt(
    titel: String,
    liste: List<Tablette>,
    tabletten: TablettenViewModel,
    onNotizBearbeiten: (Tablette) -> Unit
) {
    if (liste.isEmpty()) return
    Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            liste.forEachIndexed { i, t ->
                TablettenZeile(
                    t,
                    onTap = { tabletten.antippen(t) },
                    onNotizBearbeiten = { onNotizBearbeiten(t) },
                    onErinnerungToggle = { tabletten.erinnerungUmschalten(t) },
                    onLoeschen = { tabletten.loeschen(t) }
                )
                if (i < liste.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TablettenDetail(tabletten: TablettenViewModel, onZurueck: () -> Unit) {
    val liste = tabletten.tabletten
    val faellig = liste.filter { it.status == TablettenStatus.AKTIV }
    val eingenommen = liste.filter { it.status == TablettenStatus.EINGENOMMEN }
    val inaktiv = liste.filter { it.status == TablettenStatus.INAKTIV }

    var eingabe by rememberSaveable { mutableStateOf("") }
    var notizEingabe by rememberSaveable { mutableStateOf("") }
    var stunde by rememberSaveable { mutableIntStateOf(8) }
    var minute by rememberSaveable { mutableIntStateOf(0) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var editingTargetId by rememberSaveable { mutableStateOf<Long?>(null) }

    fun hinzu() {
        tabletten.hinzufuegen(eingabe, stunde, minute, notizEingabe)
        eingabe = ""
        notizEingabe = ""
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = stunde,
            initialMinute = minute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Uhrzeit wählen") },
            text = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                Button(onClick = {
                    stunde = pickerState.hour
                    minute = pickerState.minute
                    showTimePicker = false
                }) { Text("Übernehmen") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Abbrechen") }
            }
        )
    }

    val editingTarget = editingTargetId?.let { id -> liste.firstOrNull { it.id == id } }
    if (editingTarget != null) {
        var tempNotiz by rememberSaveable(editingTarget.id) { mutableStateOf(editingTarget.notiz) }
        AlertDialog(
            onDismissRequest = { editingTargetId = null },
            title = { Text("Notiz bearbeiten") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(editingTarget.name, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = tempNotiz,
                        onValueChange = { tempNotiz = it },
                        label = { Text("Dosierung, Nebenwirkungen, Hinweise...") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    tabletten.notizSpeichern(editingTarget, tempNotiz)
                    editingTargetId = null
                }) { Text("Speichern") }
            },
            dismissButton = {
                TextButton(onClick = { editingTargetId = null }) { Text("Abbrechen") }
            }
        )
    }

    DetailRahmen(
        TablettenFarben, onZurueck,
        kopf = {
            KopfText(
                "💊 Tabletten",
                if (faellig.isEmpty()) "Alles eingenommen" else "${faellig.size} heute fällig"
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = eingabe,
                    onValueChange = { eingabe = it },
                    label = { Text("Tablette hinzufügen") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { showTimePicker = true }) {
                    Text(String.format(Locale.getDefault(), "%02d:%02d", stunde, minute))
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { hinzu() }, enabled = eingabe.isNotBlank()) { Text("+") }
            }
            OutlinedTextField(
                value = notizEingabe,
                onValueChange = { notizEingabe = it },
                label = { Text("Notiz / Dosierung / Nebenwirkungen (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { hinzu() }),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (liste.isEmpty()) {
            InfoKarte(
                "Keine Tabletten eingetragen",
                "Füge deine täglichen Medikamente mit Uhrzeit und optionalen Notizen hinzu. Du wirst pünktlich an die Einnahme erinnert!"
            )
        }
        TablettenAbschnitt("Heute fällig", faellig, tabletten) { editingTargetId = it.id }
        TablettenAbschnitt("Heute eingenommen", eingenommen, tabletten) { editingTargetId = it.id }
        if (eingenommen.isNotEmpty()) {
            Button(onClick = { tabletten.tagZuruecksetzen() }, modifier = Modifier.fillMaxWidth()) {
                Text("Einnahme für neuen Tag zurücksetzen")
            }
        }
        TablettenAbschnitt("Nicht aktuell (zum Aktivieren antippen)", inaktiv, tabletten) { editingTargetId = it.id }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/ShoppingDetail.kt`

Einkaufskachel und Detailansicht mit `rememberSaveable`-Eingabe.

```kotlin
package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.Artikel
import com.example.morgenbriefing.ArtikelStatus
import com.example.morgenbriefing.EinkaufViewModel
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Emerald

@Composable
fun KachelEinkauf(einkauf: EinkaufViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(EinkaufFarben, "🛒", "Einkauf", 5, modifier, onClick) {
        val offen = einkauf.artikel.count { it.status == ArtikelStatus.AKTIV }
        val gesamt = einkauf.artikel.size
        when {
            gesamt == 0 -> {
                Text("Leer", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Liste anlegen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            offen == 0 -> {
                Text("Alles da", color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Nichts zu kaufen", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt gespeichert")
            }
            else -> {
                Text("$offen", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("zu kaufen", color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Pill("$gesamt gespeichert")
            }
        }
    }
}

@Composable
private fun ArtikelZeile(a: Artikel, onTap: () -> Unit, onLoeschen: () -> Unit) {
    val inaktiv = a.status == ArtikelStatus.INAKTIV
    val erledigt = a.status == ArtikelStatus.ERLEDIGT
    val textFarbe = when {
        inaktiv -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
        erledigt -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (erledigt) Modifier.background(Emerald)
                    else Modifier.border(2.dp, if (inaktiv) Color.Gray.copy(alpha = 0.4f) else Emerald, CircleShape)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (erledigt) Text("✓", color = Weiss, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Text(
            a.name,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            color = textFarbe,
            style = MaterialTheme.typography.bodyLarge,
            textDecoration = if (erledigt) TextDecoration.LineThrough else null
        )
        TextButton(onClick = onLoeschen) {
            Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun ArtikelAbschnitt(titel: String, liste: List<Artikel>, einkauf: EinkaufViewModel) {
    if (liste.isEmpty()) return
    Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            liste.forEachIndexed { i, a ->
                ArtikelZeile(a, onTap = { einkauf.antippen(a) }, onLoeschen = { einkauf.loeschen(a) })
                if (i < liste.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
fun EinkaufDetail(einkauf: EinkaufViewModel, onZurueck: () -> Unit) {
    val liste = einkauf.artikel
    val zuKaufen = liste.filter { it.status == ArtikelStatus.AKTIV }
    val erledigt = liste.filter { it.status == ArtikelStatus.ERLEDIGT }
    val inaktiv = liste.filter { it.status == ArtikelStatus.INAKTIV }
    var eingabe by rememberSaveable { mutableStateOf("") }

    fun hinzu() {
        einkauf.hinzufuegen(eingabe)
        eingabe = ""
    }

    DetailRahmen(
        EinkaufFarben, onZurueck,
        kopf = {
            KopfText(
                "🛒 Einkauf",
                if (zuKaufen.isEmpty()) "Nichts zu kaufen" else "${zuKaufen.size} zu kaufen"
            )
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = eingabe,
                onValueChange = { eingabe = it },
                label = { Text("Artikel hinzufügen") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { hinzu() }),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            Button(onClick = { hinzu() }, enabled = eingabe.isNotBlank()) { Text("+") }
        }
        if (liste.isEmpty()) {
            InfoKarte(
                "Noch leer",
                "Füge Artikel hinzu. Sie bleiben gespeichert und lassen sich beim nächsten Einkauf mit einem Tipp wieder aktivieren."
            )
        }
        ArtikelAbschnitt("Zu kaufen", zuKaufen, einkauf)
        ArtikelAbschnitt("Erledigt", erledigt, einkauf)
        if (erledigt.isNotEmpty()) {
            Button(onClick = { einkauf.einkaufAbschliessen() }, modifier = Modifier.fillMaxWidth()) {
                Text("Einkauf abschließen")
            }
        }
        ArtikelAbschnitt("Nicht aktuell (zum Aktivieren antippen)", inaktiv, einkauf)
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/DiaryDetail.kt`

Tagebuchkachel und Detailansicht mit rotationssicherem Entwurfserhalt und Entwurf-Indikator.

```kotlin
package com.example.morgenbriefing.ui.details

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.TagebuchViewModel
import com.example.morgenbriefing.ui.components.*

@Composable
fun KachelTagebuch(tagebuch: TagebuchViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TagebuchFarben, "📓", "Tagebuch", 6, modifier, onClick) {
        val eintrag = tagebuch.heutigerEintrag
        if (eintrag != null) {
            Text(eintrag.stimmung, color = Weiss, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                eintrag.text.ifBlank { "Eintrag verfasst" },
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Pill("Heute verfasst ✓")
        } else {
            PlatzhalterInhalt("Mein Tagebuch", "Noch kein Eintrag für heute", "Jetzt eintragen")
        }
    }
}

@Composable
fun TagebuchDetail(tagebuch: TagebuchViewModel, onZurueck: () -> Unit) {
    val eintraege = tagebuch.eintraege
    val heutiger = tagebuch.heutigerEintrag
    val stimmungsListe = remember { listOf("☀️ Super", "😊 Gut", "😐 Neutral", "🌧️ Schlecht") }
    val tagKey = tagebuch.heuteDatumIso

    var gewaehlteStimmung by rememberSaveable(tagKey) { mutableStateOf(heutiger?.stimmung ?: stimmungsListe[1]) }
    var text by rememberSaveable(tagKey) { mutableStateOf(heutiger?.text ?: "") }
    val ungespeichert = text.trim() != (heutiger?.text ?: "") ||
        (heutiger != null && gewaehlteStimmung != heutiger.stimmung)

    DetailRahmen(
        TagebuchFarben, onZurueck,
        kopf = {
            KopfText("📓 Tagebuch", "Dein persönlicher Rückblick")
        }
    ) {
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Eintrag für heute",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (ungespeichert) {
                        Text(
                            "Entwurf",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text("Stimmung wählen:", style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    stimmungsListe.forEach { s ->
                        FilterChip(
                            selected = gewaehlteStimmung == s,
                            onClick = { gewaehlteStimmung = s },
                            label = { Text(s) }
                        )
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Was beschäftigt dich heute? Gedankensplitter, Erlebnisse...") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    maxLines = 8
                )
                Button(
                    onClick = { tagebuch.eintragSpeichern(text, gewaehlteStimmung) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Heute speichern") }
            }
        }

        if (eintraege.isNotEmpty()) {
            Text("Vergangene Einträge", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            eintraege.forEach { e ->
                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(e.zeit.ifBlank { e.datumIso }, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(e.stimmung, fontSize = 18.sp)
                        }
                        if (e.text.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(e.text, style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { tagebuch.loeschen(e) }) {
                                Text("Löschen", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
```

### `app/src/main/java/com/example/morgenbriefing/ui/details/WeatherAndCalendarDetail.kt`

Wetter- und Terminkacheln sowie Detailansichten.

```kotlin
package com.example.morgenbriefing.ui.details

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.BriefingViewModel
import com.example.morgenbriefing.Termin
import com.example.morgenbriefing.Wetter
import com.example.morgenbriefing.ui.components.*
import com.example.morgenbriefing.ui.theme.Teal
import com.example.morgenbriefing.wetterText
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun KachelTermine(vm: BriefingViewModel, modifier: Modifier, onClick: () -> Unit) {
    KachelRahmen(TermineFarben, "📅", "Termine", 1, modifier, onClick) {
        val liste = vm.termine
        when {
            !vm.kalenderErlaubt -> {
                Text("Kalender verbinden", color = Weiss, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Pill("Tippen")
            }
            liste == null -> Text("Lade …", color = Weiss, style = MaterialTheme.typography.titleMedium)
            liste.isEmpty() -> {
                Text("Frei", color = Weiss, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("Keine Termine heute", color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
            }
            else -> {
                val jetzt = System.currentTimeMillis()
                val naechster = liste.firstOrNull { !it.ganztaegig && it.ende > jetzt } ?: liste.first()
                Text(
                    if (naechster.ganztaegig) "Ganztägig" else uhrzeit(naechster.beginn),
                    color = Weiss, fontSize = 30.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    naechster.titel,
                    color = Weiss.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                Pill("${liste.size} heute")
            }
        }
    }
}

@Composable
fun KachelWetter(vm: BriefingViewModel, modifier: Modifier, onClick: () -> Unit) {
    val w = vm.wetter
    KachelRahmen(
        wetterFarben(w?.code),
        w?.let { wetterEmoji(it.code) } ?: "🌡️",
        "Wetter", 2, modifier, onClick
    ) {
        if (w == null) {
            Text(
                if (vm.wetterFehler) "Nicht verfügbar" else "Lade …",
                color = Weiss, style = MaterialTheme.typography.titleMedium
            )
        } else {
            WetterInhalt(w)
        }
    }
}

@Composable
private fun ColumnScope.WetterInhalt(w: Wetter) {
    var ziel by remember { mutableIntStateOf(0) }
    LaunchedEffect(w.jetzt) { ziel = w.jetzt.roundToInt() }
    val temp by animateIntAsState(ziel, tween(900), label = "temp")

    var regen by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(w.regenWahrscheinlichkeit) { regen = w.regenWahrscheinlichkeit / 100f }
    val regenAnim by animateFloatAsState(regen, tween(900), label = "regen")

    Text("$temp°", color = Weiss, fontSize = 44.sp, fontWeight = FontWeight.Bold)
    Text(wetterText(w.code), color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.weight(1f))
    Text(
        "↓${w.min.roundToInt()}°  ↑${w.max.roundToInt()}°",
        color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall
    )
    Spacer(Modifier.height(4.dp))
    LinearProgressIndicator(
        progress = { regenAnim },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = Weiss,
        trackColor = Weiss.copy(alpha = 0.25f)
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "Regen ${w.regenWahrscheinlichkeit} %",
        color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall
    )
}

@Composable
private fun TerminKarte(t: Termin) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(84.dp)) {
                Text(
                    if (t.ganztaegig) "Ganztägig" else uhrzeit(t.beginn),
                    fontWeight = FontWeight.Bold, color = Teal
                )
                if (!t.ganztaegig) {
                    Text(
                        "bis ${uhrzeit(t.ende)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column {
                Text(t.titel, fontWeight = FontWeight.SemiBold)
                t.ort?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun TermineDetail(
    vm: BriefingViewModel,
    onKalenderErlauben: () -> Unit,
    onZurueck: () -> Unit
) {
    val liste = vm.termine
    DetailRahmen(
        TermineFarben, onZurueck,
        kopf = {
            KopfText(
                "📅 " + when {
                    !vm.kalenderErlaubt -> "Kalender nicht verbunden"
                    liste == null -> "Lade …"
                    liste.isEmpty() -> "Heute frei"
                    else -> "${liste.size} Termine heute"
                },
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMANY))
            )
        }
    ) {
        if (!vm.kalenderErlaubt) {
            InfoKarte("Zugriff nötig", "Für die Termine braucht die App Zugriff auf deinen Kalender.")
            Button(onClick = onKalenderErlauben) { Text("Kalender erlauben") }
        } else {
            liste?.forEach { TerminKarte(it) }
        }
    }
}

@Composable
fun WetterDetail(vm: BriefingViewModel, onZurueck: () -> Unit) {
    val w = vm.wetter
    DetailRahmen(
        wetterFarben(w?.code), onZurueck,
        kopf = {
            if (w == null) {
                KopfText("🌡️ Wetter", if (vm.wetterFehler) "Nicht verfügbar" else "Lade …")
            } else {
                Text("${wetterEmoji(w.code)} ${w.jetzt.roundToInt()}°", color = Weiss, fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Text(wetterText(w.code), color = Weiss.copy(alpha = 0.9f), style = MaterialTheme.typography.titleMedium)
            }
        }
    ) {
        if (w != null) {
            InfoKarte("Heute", "${w.min.roundToInt()}° bis ${w.max.roundToInt()}°")
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Regenrisiko", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${w.regenWahrscheinlichkeit} %", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    LinearProgressIndicator(
                        progress = { w.regenWahrscheinlichkeit / 100f },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}
```

---

## 10. Tests (`app/src/test` & `app/src/androidTest`)

### `app/src/test/java/com/example/morgenbriefing/AtomicJsonStoreTest.kt`

Unit-Tests für atomares Speichern, Laden und Korruptions-Backup.

```kotlin
package com.example.morgenbriefing

import com.example.morgenbriefing.data.storage.AtomicJsonStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicJsonStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `saves and loads list atomically without leftover tmp file`() = runBlocking {
        val target = File(tempFolder.root, "items.json")
        val store = AtomicJsonStore(
            file = target,
            fromJson = { Artikel(it.getLong("id"), it.getString("name"), ArtikelStatus.valueOf(it.getString("status"))) },
            toJson = { JSONObject().put("id", it.id).put("name", it.name).put("status", it.status.name) }
        )

        val items = listOf(
            Artikel(1L, "Hafermilch", ArtikelStatus.AKTIV),
            Artikel(2L, "Kaffee", ArtikelStatus.ERLEDIGT)
        )
        store.saveList(items)

        assertTrue(target.exists())
        assertTrue(!File(tempFolder.root, "items.json.tmp").exists())
        assertEquals(items, store.loadList())
    }

    @Test
    fun `backs up corrupted file and returns default list`() {
        val target = File(tempFolder.root, "broken.json")
        target.writeText("{not valid json")

        val store = AtomicJsonStore(
            file = target,
            backupCorruptFile = true,
            fromJson = { Artikel(it.getLong("id"), it.getString("name"), ArtikelStatus.AKTIV) },
            toJson = { JSONObject() }
        )

        val loaded = store.loadList { listOf(Artikel(99L, "Fallback", ArtikelStatus.AKTIV)) }
        assertEquals(1, loaded.size)
        assertEquals("Fallback", loaded.first().name)
        assertTrue(File(tempFolder.root, "broken.defekt.json").exists())
    }
}
```

### `app/src/test/java/com/example/morgenbriefing/MimeDecoderTest.kt`

Unit-Tests für RFC-2047-Header, Datumsformatierung, Multipart-MIME und HTML-Stripping.

```kotlin
package com.example.morgenbriefing

import com.example.morgenbriefing.data.email.MimeDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MimeDecoderTest {

    @Test
    fun `decodes RFC 2047 Q and B encoded words with umlauts`() {
        val qEncoded = "=?UTF-8?Q?R=C3=BCckmeldung_f=C3=BCr_Morgen?= =?UTF-8?B?QnJpZWZpbmc=?="
        val decoded = MimeDecoder.decodeHeaderValue(qEncoded)
        assertEquals("Rückmeldung für MorgenBriefing", decoded)
    }

    @Test
    fun `parses headers and extracts sender display name`() {
        val raw = "From: \"Arztpraxis Dr. Weber\" <praxis@weber.de>\r\n" +
            "Subject: =?UTF-8?Q?Terminbest=C3=A4tigung?=\r\n" +
            "Date: Mon, 14 Dec 2026 08:15:00 +0100\r\n" +
            "Content-Type: text/plain; charset=UTF-8\r\n"

        val headers = MimeDecoder.parseHeaders(raw)
        assertEquals("Arztpraxis Dr. Weber", headers.from)
        assertEquals("Terminbestätigung", headers.subject)
    }

    @Test
    fun `formats RFC date as HH mm when same day and dd MM when older`() {
        val sameDay = MimeDecoder.formatRfcDate(
            "Mon, 14 Dec 2026 07:30:00 +0000",
            today = LocalDate.of(2026, 12, 14)
        )
        val older = MimeDecoder.formatRfcDate(
            "Sun, 13 Dec 2026 07:30:00 +0000",
            today = LocalDate.of(2026, 12, 14)
        )
        assertTrue(sameDay.contains(":"))
        assertEquals("13.12.", older)
    }

    @Test
    fun `extracts plain text part from multipart alternative`() {
        val body = (
            "--bound123\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n" +
                "Content-Transfer-Encoding: quoted-printable\r\n\r\n" +
                "Hallo,=0Adas ist ein Test mit =C3=9Cmlaut.\r\n" +
                "--bound123\r\n" +
                "Content-Type: text/html; charset=UTF-8\r\n\r\n" +
                "<p>HTML Version</p>\r\n" +
                "--bound123--\r\n"
            ).toByteArray(Charsets.ISO_8859_1)

        val snippet = MimeDecoder.extractTextSnippet(
            rawBody = body,
            topContentType = "multipart/alternative; boundary=\"bound123\"",
            topTransferEncoding = ""
        )
        assertTrue(snippet.contains("Hallo,"))
        assertTrue(snippet.contains("Test mit Ümlaut."))
    }

    @Test
    fun `strips HTML when only text html is present`() {
        val html = "<html><body><h1>Titel</h1><p>Hallo&nbsp;Welt &amp; Mehr</p></body></html>"
        val snippet = MimeDecoder.extractTextSnippet(
            rawBody = html.toByteArray(Charsets.UTF_8),
            topContentType = "text/html; charset=UTF-8",
            topTransferEncoding = "8bit"
        )
        assertEquals("Titel\nHallo Welt & Mehr", snippet)
    }
}
```

### `app/src/test/java/com/example/morgenbriefing/ImapClientTest.kt`

Unit-Tests mit gemocktem IMAP-Socket-Stream für `FETCH`, `LOGIN`-Fehler und `UID STORE (\Seen)`.

```kotlin
package com.example.morgenbriefing

import com.example.morgenbriefing.data.email.EmailQuelle
import com.example.morgenbriefing.data.email.ImapClient
import com.example.morgenbriefing.data.email.ImapConfig
import com.example.morgenbriefing.data.email.ImapTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

class ImapClientTest {

    private val sampleConfig = ImapConfig(
        host = "imap.example.com",
        port = 993,
        username = "user@example.com",
        password = "secret",
        folder = "INBOX",
        useTls = true,
        maxMessages = 10
    )

    @Test
    fun `fetchRecentEmails parses UIDs, flags, headers and literal body`() = runBlocking {
        val headerLiteral = (
            "From: Alice <alice@example.com>\r\n" +
                "Subject: =?UTF-8?Q?Guten_Morgen?=\r\n" +
                "Date: Mon, 14 Dec 2026 07:00:00 +0100\r\n" +
                "Content-Type: text/plain; charset=UTF-8\r\n\r\n"
            ).toByteArray(Charsets.ISO_8859_1)
        val bodyLiteral = "Kaffee steht bereit!".toByteArray(Charsets.UTF_8)

        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                when {
                    cmd.contains("LOGIN ") -> listOf("${cmd.substringBefore(' ')} OK Logged in\r\n".toByteArray())
                    cmd.contains("SELECT ") -> listOf(
                        "* 1 EXISTS\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK [READ-WRITE] Select completed\r\n".toByteArray()
                    )
                    cmd.contains("UID SEARCH ALL") -> listOf(
                        "* SEARCH 101 102\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK Search completed\r\n".toByteArray()
                    )
                    cmd.contains("UID FETCH") -> listOf(
                        "* 1 FETCH (UID 102 FLAGS () BODY[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] {${headerLiteral.size}}\r\n".toByteArray(),
                        headerLiteral,
                        " BODY[TEXT]<0> {${bodyLiteral.size}}\r\n".toByteArray(),
                        bodyLiteral,
                        ")\r\n".toByteArray(),
                        "${cmd.substringBefore(' ')} OK Fetch completed\r\n".toByteArray()
                    )
                    cmd.contains("LOGOUT") -> listOf("${cmd.substringBefore(' ')} OK Bye\r\n".toByteArray())
                    else -> listOf("${cmd.substringBefore(' ')} BAD Unknown\r\n".toByteArray())
                }
            }
        })

        val result = client.fetchRecentEmails(sampleConfig)
        assertTrue(result.isSuccess)
        val emails = result.getOrThrow()
        assertEquals(1, emails.size)
        val mail = emails.first()
        assertEquals(102L, mail.imapUid)
        assertEquals("Alice", mail.absender)
        assertEquals("Guten Morgen", mail.betreff)
        assertEquals("Kaffee steht bereit!", mail.inhalt)
        assertFalse(mail.gelesen)
        assertEquals(EmailQuelle.IMAP, mail.quelle)
    }

    @Test
    fun `testConnection fails cleanly on authentication error`() = runBlocking {
        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                when {
                    cmd.contains("LOGIN ") -> listOf("${cmd.substringBefore(' ')} NO [AUTHENTICATIONFAILED] Invalid credentials\r\n".toByteArray())
                    else -> listOf("${cmd.substringBefore(' ')} OK\r\n".toByteArray())
                }
            }
        })

        val res = client.testConnection(sampleConfig)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("Anmeldung fehlgeschlagen") == true)
    }

    @Test
    fun `setSeenFlag sends UID STORE command`() = runBlocking {
        val sentCommands = mutableListOf<String>()
        val client = ImapClient(transportFactory = { _, _, _, _ ->
            createScriptedTransport { cmd ->
                sentCommands += cmd
                val tag = cmd.substringBefore(' ')
                listOf("$tag OK Done\r\n".toByteArray())
            }
        })

        val res = client.setSeenFlag(sampleConfig, uid = 102L, seen = true)
        assertTrue(res.isSuccess)
        assertTrue(sentCommands.any { it.contains("UID STORE 102 +FLAGS.SILENT (\\Seen)") })
    }

    private fun createScriptedTransport(responder: (String) -> List<ByteArray>): ImapTransport {
        val serverToClientIn = PipedInputStream()
        val serverToClientOut = PipedOutputStream(serverToClientIn)
        val clientToServerIn = PipedInputStream()
        val clientToServerOut = PipedOutputStream(clientToServerIn)

        thread(isDaemon = true) {
            serverToClientOut.write("* OK Mock IMAP ready\r\n".toByteArray())
            serverToClientOut.flush()
            val reader = clientToServerIn.bufferedReader(Charsets.UTF_8)
            while (true) {
                val line = reader.readLine() ?: break
                val chunks = responder(line)
                for (chunk in chunks) {
                    serverToClientOut.write(chunk)
                }
                serverToClientOut.flush()
                if (line.contains("LOGOUT")) break
            }
            runCatching { serverToClientOut.close() }
        }

        return object : ImapTransport {
            override val input: InputStream = serverToClientIn
            override val output: OutputStream = clientToServerOut
            override fun close() {
                runCatching { serverToClientIn.close() }
                runCatching { clientToServerOut.close() }
            }
        }
    }
}
```

### `app/src/test/java/com/example/morgenbriefing/RouteAdvisorAndRoutingTest.kt`

Unit-Tests für OSRM-Parsing, Direktkoordinaten und wetter-/staugestützte Routenempfehlungen.

```kotlin
package com.example.morgenbriefing

import com.example.morgenbriefing.data.traffic.RisikoStufe
import com.example.morgenbriefing.data.traffic.RouteAdvisor
import com.example.morgenbriefing.data.traffic.RouteCandidate
import com.example.morgenbriefing.data.traffic.RoutingService
import com.example.morgenbriefing.data.traffic.TrafficRoute
import com.example.morgenbriefing.data.traffic.VerkehrsStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime

class RouteAdvisorAndRoutingTest {

    @Test
    fun `parses OSRM routes including alternative and midpoint waypoint`() {
        val osrmJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "duration": 1200.0,
                  "distance": 18400.0,
                  "legs": [{ "summary": "A5, B10", "steps": [] }]
                },
                {
                  "duration": 1320.0,
                  "distance": 16200.0,
                  "legs": [{
                    "summary": "L605, Kriegsstraße",
                    "steps": [
                      { "name": "Start", "maneuver": { "location": [8.40, 49.00] } },
                      { "name": "L605", "maneuver": { "location": [8.42, 49.01] } },
                      { "name": "Ziel", "maneuver": { "location": [8.45, 49.02] } }
                    ]
                  }]
                }
              ]
            }
        """.trimIndent()

        val routes = RoutingService.parseOsrmRoutesJson(osrmJson)
        assertEquals(2, routes.size)
        assertEquals("A5, B10", routes[0].summary)
        assertEquals(20, routes[0].durationMinutes)
        assertEquals(18.4, routes[0].distanceKm, 0.01)

        assertEquals("L605, Kriegsstraße", routes[1].summary)
        assertEquals(22, routes[1].durationMinutes)
        assertEquals(49.01, routes[1].waypointLat!!, 0.001)
        assertEquals(8.42, routes[1].waypointLon!!, 0.001)
    }

    @Test
    fun `recommends alternative route with explanation when primary highway is congested in rain and rush hour`() {
        val route = TrafficRoute(
            id = 1L,
            name = "Arbeitsweg",
            von = "Karlsruhe",
            nach = "Ettlingen",
            dauerMinuten = 20,
            verkehrslage = VerkehrsStatus.STAU.label
        )
        val candidates = listOf(
            RouteCandidate("A5 / Südtangente", durationMinutes = 20, distanceKm = 18.0),
            RouteCandidate("L605 / Bulacher Straße", durationMinutes = 22, distanceKm = 16.5, waypointLat = 48.98, waypointLon = 8.39)
        )
        val rain = Wetter(jetzt = 11.0, max = 14.0, min = 8.0, regenWahrscheinlichkeit = 80, code = 63)

        val advice = RouteAdvisor.analyzeRoute(
            route = route,
            candidates = candidates,
            wetter = rain,
            now = LocalTime.of(8, 10),
            dayOfWeek = DayOfWeek.MONDAY
        )

        assertNotNull(advice.bessereAlternative)
        assertEquals("L605 / Bulacher Straße", advice.bessereAlternative?.summary)
        assertTrue(advice.zeitErsparnisMinuten >= 2)
        assertEquals(RisikoStufe.HOCH, advice.risikoStufe)
        assertTrue(advice.erklaerung.contains("A5 / Südtangente"))
        assertTrue(advice.erklaerung.contains("L605 / Bulacher Straße"))
        assertTrue(advice.erklaerung.contains("Regen"))
    }

    @Test
    fun `keeps primary route when alternatives are slower`() {
        val route = TrafficRoute(
            id = 2L,
            name = "Büro",
            von = "A",
            nach = "B",
            dauerMinuten = 15,
            verkehrslage = VerkehrsStatus.FREIE_FAHRT.label
        )
        val candidates = listOf(
            RouteCandidate("Kriegsstraße", durationMinutes = 15, distanceKm = 8.0),
            RouteCandidate("Umgehungsstraße Nord", durationMinutes = 26, distanceKm = 14.2)
        )
        val clear = Wetter(jetzt = 20.0, max = 23.0, min = 13.0, regenWahrscheinlichkeit = 0, code = 0)

        val advice = RouteAdvisor.analyzeRoute(
            route = route,
            candidates = candidates,
            wetter = clear,
            now = LocalTime.of(11, 0),
            dayOfWeek = DayOfWeek.WEDNESDAY
        )

        assertNull(advice.bessereAlternative)
        assertEquals(0, advice.zeitErsparnisMinuten)
        assertEquals(RisikoStufe.NIEDRIG, advice.risikoStufe)
        assertTrue(advice.erklaerung.contains("Umgehungsstraße Nord"))
    }

    @Test
    fun `parses direct lat lon coordinates`() {
        val point = RoutingService.parseDirectCoordinates("49.0069, 8.4037")
        assertNotNull(point)
        assertEquals(49.0069, point!!.lat, 0.0001)
        assertEquals(8.4037, point.lon, 0.0001)
    }
}
```

### `app/src/test/java/com/example/morgenbriefing/ExampleUnitTest.kt`

```kotlin
package com.example.morgenbriefing

import org.junit.Test

import org.junit.Assert.*

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }
}
```

### `app/src/androidTest/java/com/example/morgenbriefing/ExampleInstrumentedTest.kt`

```kotlin
package com.example.morgenbriefing

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun useAppContext() {
        // Context of the app under test.
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.example.morgenbriefing", appContext.packageName)
    }
}
```

---

## 11. Google Apps Script (`scripts/MorgenBriefingScript.gs`)

### `scripts/MorgenBriefingScript.gs`

Serverseitiges Google Apps Script für den täglichen 07:00-Uhr-E-Mail-Versand (Open-Meteo + Google Calendar).

```javascript
/**
 * MorgenBriefing - Google Apps Script Email Automation
 *
 * Automatically sends a styled HTML morning briefing email to your Gmail account
 * containing today's weather forecast (from Open-Meteo) and your Google Calendar agenda.
 *
 * Setup Instructions:
 * 1. Open https://script.google.com and click "New Project"
 * 2. Replace Code.gs with this code.
 * 3. Update LAT, LON, and LOCATION_NAME below if needed.
 * 4. Run `setupDailyTrigger()` once to schedule an automated daily email every morning at 7:00 AM.
 */

// Configuration
const LAT = 49.0069;
const LON = 8.4037;
const LOCATION_NAME = "Karlsruhe";

/**
 * Main function to generate and send the morning briefing email.
 */
function sendMorningBriefing() {
  const userEmail = Session.getActiveUser().getEmail();
  const today = new Date();

  const weather = fetchWeatherData(LAT, LON);
  const events = fetchCalendarEvents(today);
  const htmlBody = buildHtmlEmail(today, weather, events);

  const dateFormatted = Utilities.formatDate(today, Session.getScriptTimeZone(), "EEEE, d. MMMM yyyy");
  const subject = `🌅 MorgenBriefing - ${dateFormatted}`;

  MailApp.sendEmail({
    to: userEmail,
    subject: subject,
    htmlBody: htmlBody
  });

  Logger.log("MorgenBriefing email successfully sent to: " + userEmail);
}

/**
 * Fetches current weather & daily forecast from Open-Meteo API.
 */
function fetchWeatherData(lat, lon) {
  try {
    const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1`;
    const response = UrlFetchApp.fetch(url);
    const json = JSON.parse(response.getContentText());

    return {
      temp: Math.round(json.current.temperature_2m),
      code: json.current.weather_code,
      maxTemp: Math.round(json.daily.temperature_2m_max[0]),
      minTemp: Math.round(json.daily.temperature_2m_min[0]),
      rainProb: json.daily.precipitation_probability_max[0] || 0,
      conditionText: getWeatherConditionText(json.current.weather_code)
    };
  } catch (error) {
    Logger.log("Error fetching weather: " + error);
    return null;
  }
}

/**
 * Fetches today's events from the default Google Calendar.
 */
function fetchCalendarEvents(date) {
  try {
    const calendar = CalendarApp.getDefaultCalendar();
    const events = calendar.getEventsForDay(date);

    return events.map(event => {
      return {
        title: event.getTitle() || "(ohne Titel)",
        isAllDay: event.isAllDayEvent(),
        startTime: event.isAllDayEvent() ? "Ganztägig" : Utilities.formatDate(event.getStartTime(), Session.getScriptTimeZone(), "HH:mm"),
        endTime: event.isAllDayEvent() ? "" : Utilities.formatDate(event.getEndTime(), Session.getScriptTimeZone(), "HH:mm"),
        location: event.getLocation() || ""
      };
    });
  } catch (error) {
    Logger.log("Error fetching calendar events: " + error);
    return [];
  }
}

/**
 * Maps Open-Meteo weather codes to German text strings.
 */
function getWeatherConditionText(code) {
  const codes = {
    0: "Klar", 1: "Überwiegend klar", 2: "Teils bewölkt", 3: "Bedeckt",
    45: "Nebel", 48: "Nebel", 51: "Nieselregen", 53: "Nieselregen", 55: "Nieselregen",
    61: "Regen", 63: "Regen", 65: "Starker Regen", 71: "Schnee", 73: "Schnee",
    80: "Regenschauer", 81: "Starker Regenschauer", 95: "Gewitter"
  };
  return codes[code] || "Unbekannt";
}

/**
 * Builds a modern HTML email layout with inline CSS styles.
 */
function buildHtmlEmail(date, weather, events) {
  const dateStr = Utilities.formatDate(date, Session.getScriptTimeZone(), "EEEE, d. MMMM yyyy");

  let weatherSection = weather ? `
    <div style="background-color: #f0f4f9; border-radius: 16px; padding: 20px; margin-bottom: 20px;">
      <h3 style="margin-top:0; color: #1e293b; font-size: 18px;">☀️ Wetter in ${LOCATION_NAME}</h3>
      <div style="font-size: 32px; font-weight: bold; color: #0f172a;">${weather.temp}°C</div>
      <div style="font-size: 16px; color: #475569; margin-top: 4px;">${weather.conditionText}</div>
      <hr style="border: none; border-top: 1px solid #cbd5e1; margin: 12px 0;" />
      <div style="font-size: 14px; color: #334155;">
        🌡️ <strong>Heute:</strong> ${weather.minTemp}°C bis ${weather.maxTemp}°C &nbsp;|&nbsp; 💧 <strong>Regenrisiko:</strong> ${weather.rainProb}%
      </div>
    </div>
  ` : '<div style="background-color: #fee2e2; padding: 16px; border-radius: 12px;">Wetterdaten konnten nicht geladen werden.</div>';

  let eventsListHtml = '';
  if (events.length === 0) {
    eventsListHtml = '<p style="color: #64748b; italic;">Keine Termine für heute im Kalender eingetragen.</p>';
  } else {
    eventsListHtml = '<ul style="list-style: none; padding-left: 0; margin: 0;">';
    events.forEach(event => {
      const timeDisplay = event.isAllDay ? '<span style="background: #e2e8f0; color: #334155; padding: 2px 8px; border-radius: 12px; font-size: 12px;">Ganztägig</span>'
                                         : `<strong style="color: #2563eb;">${event.startTime} – ${event.endTime}</strong>`;
      const locationDisplay = event.location ? `<div style="font-size: 12px; color: #64748b;">📍 ${event.location}</div>` : '';

      eventsListHtml += `
        <li style="padding: 10px 0; border-bottom: 1px solid #f1f5f9;">
          <div>${timeDisplay}</div>
          <div style="font-size: 16px; font-weight: 600; color: #0f172a; margin-top: 4px;">${event.title}</div>
          ${locationDisplay}
        </li>
      `;
    });
    eventsListHtml += '</ul>';
  }

  let scheduleSection = `
    <div style="background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 16px; padding: 20px;">
      <h3 style="margin-top:0; color: #1e293b; font-size: 18px;">📅 Deine Termine heute</h3>
      ${eventsListHtml}
    </div>
  `;

  return `
    <!DOCTYPE html>
    <html>
      <head>
        <meta charset="utf-8">
      </head>
      <body style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif; background-color: #f8fafc; padding: 20px; color: #0f172a;">
        <div style="max-width: 600px; margin: 0 auto; background: #ffffff; border-radius: 24px; padding: 24px; box-shadow: 0 4px 6px -1px rgba(0,0,0,0.1);">
          <h1 style="color: #0f172a; margin-top: 0; font-size: 24px;">Guten Morgen! 🌅</h1>
          <p style="color: #64748b; font-size: 14px; margin-bottom: 24px;">Hier ist dein persönliches MorgenBriefing für <strong>${dateStr}</strong>.</p>

          ${weatherSection}
          ${scheduleSection}

          <div style="margin-top: 32px; text-align: center; font-size: 12px; color: #94a3b8;">
            Gesendet von deinem MorgenBriefing Automation Service.
          </div>
        </div>
      </body>
    </html>
  `;
}

/**
 * Runs once to set up a daily time-driven trigger at 7:00 AM.
 */
function setupDailyTrigger() {
  // Clear any existing triggers for sendMorningBriefing
  const triggers = ScriptApp.getProjectTriggers();
  triggers.forEach(trigger => {
    if (trigger.getHandlerFunction() === 'sendMorningBriefing') {
      ScriptApp.deleteTrigger(trigger);
    }
  });

  // Create new daily trigger at 7 AM
  ScriptApp.newTrigger('sendMorningBriefing')
    .timeBased()
    .everyDays(1)
    .atHour(7)
    .create();

  Logger.log("Daily trigger created: sendMorningBriefing will run every day at 7:00 AM.");
}
```

