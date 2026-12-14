# MorgenBriefing – Codehandbuch

Dieses Dokument beschreibt den derzeitigen Aufbau des Android-Projekts, die Aufgaben der Quellcodedateien und die wichtigsten Datenflüsse. Es ist eine technische Orientierung und kein Ersatz für den Quellcode: Bei Abweichungen gilt der Code.

## 1. Projektüberblick

MorgenBriefing ist eine einzelne Android-App im Gradle-Modul `:app`. Die Oberfläche ist mit Kotlin und Jetpack Compose umgesetzt. Die App verbindet lokale Listen und Notizen mit Android-Systemdiensten sowie zwei externen Datenquellen: Open-Meteo für Wetterdaten und IMAP für E-Mails. Kalendertermine werden über den Android Calendar Provider gelesen.

Wichtige Build-Einstellungen aus `app/build.gradle.kts`:

| Einstellung | Wert |
| --- | --- |
| Namespace / Application ID | `com.example.morgenbriefing` |
| Compile SDK | 37 |
| Target SDK | 37 |
| Minimum SDK | 26 (Android 8.0) |
| Version | 1.0 (`versionCode` 1) |
| UI | Jetpack Compose, Material 3 |

Die Bibliotheks- und Plugin-Versionen sind zentral in `gradle/libs.versions.toml` definiert. `settings.gradle.kts` bindet nur das App-Modul `:app` ein.

## 2. Architektur und Zuständigkeiten

```mermaid
flowchart TD
    A[MainActivity] --> VM[ViewModels]
    VM --> UI[DashboardScreen und Detailansichten]
    VM --> S[AtomicJsonStore / interne Dateien]
    B[Android Calendar Provider] --> K[Kalender.kt]
    W[Open-Meteo HTTPS API] --> WV[BriefingViewModel / Wetter.kt]
    E[IMAP-Server] --> IC[ImapClient / MimeDecoder]
    IC --> EV[EmailViewModel]
    TV[TablettenViewModel] --> AP[TablettenAlarmPlaner]
    AP --> AM[Android AlarmManager]
    AM --> AR[TablettenAlarmReceiver]
    BR[Systemereignisse] --> RR[TablettenAlarmNeuplanenReceiver]
    RR --> AP
```

- **`MainActivity`** erzeugt die ViewModels, richtet Compose ein, fragt ausgewählte Android-Berechtigungen an und lädt Daten beim Zurückkehren in den Vordergrund.
- **ViewModels** halten den Zustand für die Oberfläche und kapseln die fachlichen Aktionen. Die meisten Module speichern Änderungen über `AtomicJsonStore`.
- **Compose-Oberfläche** zeigt die Übersicht und die ausgewählte Detailansicht an. Nutzeraktionen werden an die ViewModels zurückgegeben.
- **Datenzugriff** ist bewusst unterschiedlich je Funktion: Kalenderzugriff erfolgt lokal über Android, Wetter wird online abgefragt, E-Mails werden bei Bedarf per IMAP geladen, während Einkaufslisten, Medikamente, Routen und Tagebuch intern gespeichert werden.

## 3. App-Start, Navigation und Aktualisierung

### Start und Berechtigungen

`MainActivity.kt` ist die einzige Launcher-Activity. Sie erstellt `DashboardViewModel`, `BriefingViewModel`, `EinkaufViewModel`, `TablettenViewModel`, `EmailViewModel`, `VerkehrViewModel` und `TagebuchViewModel` mit den Activity-ViewModel-Delegates.

Beim Start wird auf Android 13 und neuer die Benachrichtigungsberechtigung angefragt. Die Kalenderberechtigung wird erst über die Kalender-Detailansicht angefordert. In `onResume()` werden Wetter/Kalender neu geladen, Tablettenalarme erneut geplant und ein konfiguriertes IMAP-Konto einmal geladen, sofern seit dem Erzeugen des ViewModels noch kein Abruf stattgefunden hat.

Die nötigen Permissions und Receiver sind in `app/src/main/AndroidManifest.xml` aufgeführt. Der Alarm-Receiver ist nicht exportiert; der Receiver für Systemereignisse ist exportiert, damit Android Neustart-, Zeit- und Berechtigungsänderungen zustellen kann.

### Dashboard-Zustand

`DashboardViewModel.kt` speichert den Namen der geöffneten Kachel in einem `SavedStateHandle` und stellt ihn als `StateFlow` bereit. Dadurch kann die gewählte Detailansicht bei einer Konfigurationsänderung wiederhergestellt werden. `DashboardScreen.kt` übersetzt den Namen in `Kachel`, behandelt die Zurück-Taste und animiert den Wechsel zwischen Übersicht und Detail.

Die Übersicht ordnet sieben Kacheln je nach verfügbarer Breite in zwei oder drei Spalten an. Pull-to-refresh lädt Wetter/Kalender sowie E-Mails neu. Die Detailauswahl verteilt `DashboardScreen.kt` an die spezialisierten Composables in `ui/details/`.

## 4. Funktionen und Datenflüsse

### Wetter und Kalender

- `Wetter.kt` definiert `Wetter`, ruft die Open-Meteo-HTTP-API auf und übersetzt Wettercodes in deutsche Texte und Material-Icons. Der aktuelle Standort ist im Code als Karlsruhe-Koordinate (`LAT`, `LON`, `ORTSNAME`) fest eingetragen; es gibt derzeit keine Standortauswahl.
- Der Abruf läuft auf `Dispatchers.IO`, verwendet Verbindungs- und Lese-Timeouts und schließt die HTTP-Verbindung anschließend.
- `Kalender.kt` fragt `CalendarContract.Instances` für den heutigen lokalen Kalendertag ab. Die Termine werden nach Ganztagsterminen und Startzeit sortiert; ganztägige Einträge werden gesondert anhand von UTC-Datumsgrenzen geprüft.
- `BriefingViewModel.kt` startet Wetter- und Kalenderabruf parallel. Kalenderdaten werden nur bei Berechtigung aktualisiert. Wetter, Ladezustand, Fehlerindikator, letzte Aktualisierungszeit und Kalenderstatus sind Compose-observable Zustände. Wetter- und Kalenderdaten werden nicht in einer lokalen Datenbank gespeichert.
- `ui/details/WeatherAndCalendarDetail.kt` zeigt Kacheln, Detailansichten, Regenwahrscheinlichkeit und Termin-Karten.

### Einkaufsliste

`EinkaufViewModel.kt` verwaltet `Artikel` mit den Zuständen `INAKTIV`, `AKTIV` und `ERLEDIGT`. Neue Namen werden getrimmt; ein bereits vorhandener Artikel wird wieder aktiviert, statt dupliziert zu werden. Antippen wechselt den Status, Löschen entfernt den Eintrag und „Einkauf abschließen“ setzt erledigte Artikel auf inaktiv, damit sie später erneut aktiviert werden können.

`ui/details/ShoppingDetail.kt` enthält Eingabe, Abschnitte und Statusdarstellung. Die Daten liegen in `einkauf.json`.

### Tablettenplan und Alarme

`TablettenViewModel.kt` verwaltet `Tablette` mit Name, Uhrzeit, optionaler Notiz, Erinnerungsstatus und Tagesstatus (`AKTIV`, `EINGENOMMEN`, `INAKTIV`). Hinzufügen plant eine Erinnerung; Einnahmestatus oder Erinnerungs-Schalter aktualisieren die Planung; Löschen entfernt den Alarm. „Einnahme für neuen Tag zurücksetzen“ aktiviert zuvor eingenommene Einträge wieder.

`TablettenAlarmPlaner.kt` kapselt Androids `AlarmManager` und die Klingelton-Einstellung:

1. Prüft unter Android 12+ die Berechtigung zum Planen exakter Alarme.
2. Berechnet mit der lokalen Kalenderzeitzone den nächsten Zeitpunkt. Liegt die gewählte Uhrzeit bereits hinter der aktuellen Zeit, wird der nächste Tag verwendet.
3. Registriert einen `RTC_WAKEUP`-Alarm mit `setExactAndAllowWhileIdle` und einer stabilen PendingIntent-ID je Tablette.
4. Speichert die optionale Klingelton-URI in SharedPreferences. Ohne eigene Auswahl wird der Standard-Alarmton des Geräts verwendet.
5. Liest beim Wiederherstellen aktive Erinnerungen aus `tabletten.json`; Datei- oder JSON-Fehler werden protokolliert.

`TablettenAlarmReceiver.kt` wird beim Alarm ausgelöst. Er plant gespeicherte aktive Erinnerungen erneut, erstellt bei Bedarf einen Benachrichtigungskanal für den ausgewählten Klingelton und zeigt eine Alarm-Benachrichtigung mit dem Medikamentennamen. `TablettenAlarmNeuplanenReceiver.kt` stößt die Wiederherstellung nach Systemstart, Zeit-/Zeitzonenänderung, App-Update und Änderungen der Exaktalarm-Berechtigung an.

`ui/details/MedicationDetail.kt` bietet Medikamenteneingabe, Uhrzeitauswahl, Notizen, Ein-/Ausschalten einer Erinnerung, System-Klingeltonauswahl und Verknüpfungen zu Android-Einstellungen. Ein Alarm hängt weiterhin von Android-Berechtigungen, Benachrichtigungskanal und Geräteeinstellungen ab; die App ist kein medizinisches Dosierungs- oder Einnahmeberatungssystem.

### E-Mail und IMAP

E-Mail besteht aus lokalen Notizen und Nachrichten, die direkt per IMAP geladen wurden.

- `data/email/EmailModels.kt` definiert `EmailEintrag`, `ImapConfig`, Anbieter-Presets und die Quelle `LOKAL`/`IMAP`. Die Standardkonfiguration verwendet Port 993 und TLS.
- `EmailViewModel.kt` hält E-Mail-Liste, Konto, Lade-, Fehler- und Statusmeldungen. IMAP-Abruf führt neue Servernachrichten mit lokalen Notizen zusammen. Gelesen-Status wird bei IMAP-Nachrichten zusätzlich an den Server übertragen; bei einem Sync-Fehler wird der lokale Status zurückgesetzt. Lokale Einträge können separat angelegt und gelöscht werden.
- `ImapAccountStore.kt` persistiert Verbindungseinstellungen in `email_imap_config.json`. Das Passwort wird vor dem Schreiben verschlüsselt.
- `SecretCipher.kt` stellt `SecretCipher` und `AndroidKeyStoreCipher` bereit. Der konkrete Cipher nutzt AES/GCM/NoPadding und einen AES-256-Schlüssel aus Android Keystore. Das gespeicherte Format ist Base64-IV plus Base64-Chiffretext, getrennt durch `:`.
- `ImapClient.kt` führt IMAP-Kommandos über einen austauschbaren Transport aus. Der Standardtransport nutzt einen TLS-Socket, sofern TLS aktiviert ist. Die Sitzung liest das Server-Greeting, meldet sich an, wählt den Ordner, sucht UIDs, lädt bis zu `maxMessages` (höchstens 50) und beendet die Sitzung. Der Mailtext wird mit `BODY.PEEK` gelesen, damit der Abruf nicht automatisch den Gelesen-Status verändert. `UID STORE` synchronisiert den Status.
- Der IMAP-Parser liest Zeilen und `{N}`-Literale getrennt als Bytes. So werden Header und Inhalt auch bei nicht-ASCII-Zeichen nicht anhand von Zeilenumbrüchen abgeschnitten.
- `MimeDecoder.kt` verarbeitet Header-Faltungen, RFC-2047-Q/B-kodierte Header, Absendernamen, Datum, MIME-Transfer-Encoding und multipart-Textteile. Wenn verfügbar, wird `text/plain` bevorzugt; HTML wird für die Vorschau vereinfacht in Text umgewandelt. Der gespeicherte Vorschautext ist standardmäßig auf 500 Zeichen begrenzt.
- `ui/details/EmailDetail.kt` enthält IMAP-Kontoeinrichtung, Presets, TLS-Schalter, lokale Notizen, Abruf-/Kontosteuerung und Nachrichtenliste.

Das IMAP-Passwort ist nicht das normale Gmail-Kontopasswort. Welche Zugangsdaten akzeptiert werden, hängt vom jeweiligen Anbieter ab; bei Gmail ist in der aktuellen Oberfläche ein App-Passwort vorgesehen.

### Gespeicherte Routen

`data/traffic/TrafficModels.kt` enthält nur das Datenmodell `TrafficRoute` (Name, Start, Ziel). `VerkehrViewModel.kt` speichert und löscht Routen; es berechnet keine Fahrzeit und lädt keine Verkehrsdaten. `ui/details/TrafficDetail.kt` speichert die Route lokal und öffnet sie auf Wunsch per Google-Maps-URL in Maps oder ersatzweise in einer anderen geeigneten App.

### Tagebuch

`TagebuchViewModel.kt` verwaltet pro Datum einen Eintrag mit ISO-Datum, Stimmung, Text und formatiertem Datum. Speichern aktualisiert den Eintrag des Tages oder fügt einen neuen hinzu; Löschen entfernt ihn. `ui/details/DiaryDetail.kt` stellt Stimmungswahl, heutigen Entwurf, Speichern und vergangene Einträge bereit. Die Daten werden in `tagebuch.json` abgelegt.

## 5. Persistenz und gespeicherte Formate

`data/storage/AtomicJsonStore.kt` ist ein generischer JSON-Dateispeicher für Listen und Einzelobjekte. Er serialisiert Einträge über bereitgestellte Konverter, sperrt Schreibvorgänge mit einer Coroutine-`Mutex`, schreibt zunächst eine `.tmp`-Datei und ersetzt anschließend die Zieldatei. Bei fehlgeschlagenem Umbenennen gibt es einen direkten Schreib-Fallback. Listen können bei ungültigem JSON in eine Datei mit Suffix `.defekt.json` verschoben werden, bevor ein Standardwert zurückgegeben wird.

| Datei / Speicher | Inhalt |
| --- | --- |
| `einkauf.json` | Artikel-ID, Name und Status |
| `tabletten.json` | ID, Name, Stunde/Minute, Tagesstatus, Notiz, Erinnerungs-Schalter |
| `email.json` | Absender, Betreff, Vorschautext, Datum, gelesen, optionale IMAP-UID und Quelle |
| `email_imap_config.json` | IMAP-Host, Port, Benutzername, verschlüsseltes Passwort, Ordner, TLS und Abruflimit |
| `verkehr.json` | Routen-ID, Name, Start und Ziel |
| `tagebuch.json` | ISO-Datum, Stimmung, Text und formatiertes Datum |
| SharedPreferences `tabletten_alarm_settings` | ausgewählte Klingelton-URI |

Die JSON-Dateien liegen im internen App-Dateibereich. Wetter- und Kalenderdaten sind flüchtiger ViewModel-Zustand. Die Backup-/Datenübertragungs-Ressourcen sind aktuell die Android-Vorlagen; sie enthalten keine projektspezifischen Ein-/Ausschlussregeln.

## 6. Oberfläche und Designsystem

- `ui/DashboardScreen.kt` definiert die sieben Kacheltypen, Begrüßung/Datum, responsive Anordnung, Pull-to-refresh und Zuordnung zu Detailansichten.
- `ui/components/TileComponents.kt` enthält wiederverwendbare Kachel- und Detailrahmen, Farbwahl, Wetter-Emojis, Uhrzeitformat, Platzhalter und Fehlerbanner.
- `ui/details/` enthält die Feature-Oberflächen: `EmailDetail.kt`, `WeatherAndCalendarDetail.kt`, `MedicationDetail.kt`, `ShoppingDetail.kt`, `TrafficDetail.kt` und `DiaryDetail.kt`.
- `ui/theme/Color.kt` definiert Farben; `Theme.kt` konfiguriert Material-3-Hell-/Dunkel-Farbschemata; `Type.kt` überschreibt die Basis-Typografie.
- `ic_launcher.xml` und `ic_launcher_round.xml` verwenden adaptive Launcher-Layer. `ic_launcher_background.xml`, `ic_launcher_foreground.xml` und `ic_launcher_monochrome.xml` liefern Hintergrund, farbiges Motiv und Themed-Icon-Silhouette.

## 7. Android-Berechtigungen und Ressourcen

Das Manifest fordert `INTERNET`, `READ_CALENDAR`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM` und `RECEIVE_BOOT_COMPLETED` an. Kalenderzugriff und Benachrichtigungen werden zur Laufzeit angefragt; exakte Alarmberechtigung wird bei Bedarf über Android-Einstellungen bereitgestellt. Die App prüft sie vor dem Planen und protokolliert eine zur Laufzeit verweigerte Exaktalarm-Anfrage.

`res/values/strings.xml` enthält aktuell den App-Namen. `res/values/themes.xml` enthält das Android-Theme; `res/values/colors.xml` hält XML-Farbwerte. Die beiden Ressourcen unter `res/xml/` steuern Android Auto Backup und Geräteübertragung, verwenden derzeit jedoch nur Vorlagen.

## 8. Separates Google-Apps-Script

`scripts/MorgenBriefingScript.gs` ist ein eigenständiges Google Apps Script und kein Teil des Android-Builds. `sendMorningBriefing()` ruft Open-Meteo und den Standard-Google-Kalender des Script-Kontos ab, baut eine HTML-E-Mail und sendet sie an `Session.getActiveUser().getEmail()`. `setupDailyTrigger()` entfernt vorherige Trigger für diesen Handler und richtet einen täglichen Zeittrigger um 7 Uhr in der Script-Zeitzone ein. Standortkoordinaten und Ortsname stehen oben in der Datei.

## 9. Tests und lokale Entwicklung

Die JVM-Unit-Tests liegen in `app/src/test/java/com/example/morgenbriefing/`:

- `AtomicJsonStoreTest.kt`: JSON-Roundtrip, temporäre Datei und Sicherung einer beschädigten Liste.
- `ImapClientTest.kt`: simulierte IMAP-Sitzung, UIDs/Flags/Literale, Login-Fehler und `UID STORE`.
- `MimeDecoderTest.kt`: RFC-2047-Header, Datum, multipart-Text und HTML-Vorschau.
- `TablettenAlarmPlanerTest.kt`: Alarmzeit heute oder am Folgetag.
- `ExampleUnitTest.kt`: initialer Beispieltest.

Der Instrumentierungstest `app/src/androidTest/java/com/example/morgenbriefing/ExampleInstrumentedTest.kt` prüft die Android-Testumgebung.

```bash
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
```
