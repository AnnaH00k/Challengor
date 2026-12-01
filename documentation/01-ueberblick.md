# 1. Überblick

## Was ist Challengor?

Eine Compose-Multiplatform-App, um **Challenges zu finden, zu erstellen und durchzuziehen**: Tasks pro Tag abhaken,
Mengen oder Zeit loggen, Tagebuch und Fortschrittsfotos, Timelapses, Streaks und Badges, Kalender, Fokusmodus,
Erinnerungen. Finanziert über Werbung (AdMob), ein Werbefrei-Abo und Unterstützer-Käufe (Google Play Billing / StoreKit 2, ohne Drittanbieter).

### Funktionen und wo sie im Code liegen

| Funktion | Einstieg UI | Logik / Daten |
|---|---|---|
| Heute-Ansicht, Tasks abhaken | `ui/screens/today/TodayScreen.kt` | `TodayViewModel`, `ChallengeRepository` |
| Zeit-Tracker (Timer, manuelle Einträge) | `ui/screens/today/tracker/` | `ChallengeRepository.startTimer/stopTimer/...` |
| Challenge erstellen/bearbeiten | `ui/screens/create/` | `domain/ChallengeDraft.kt`, `ChallengeRepository.create/update` |
| Challenge-Detail, Beitreten, Tagebuch | `ui/screens/challenge/` | `ChallengeRepository.join/leave`, `DiaryRepository` |
| Entdecken / Suche | `ui/screens/explore/` | `data/Queries.kt` (`searchChallenges`, `topicCounts`) |
| Kalender (Termine, Tasks einplanen, .ics) | `ui/screens/calendar/` | `CalendarRepository`, `domain/CalendarEvents.kt`, `domain/IcsWriter.kt` |
| Profil, Avatar, Mosaik | `ui/screens/profile/` | `ProfilePictureRepository` |
| Persönliche Everyday-Tasks | Today-Screen | `PersonalTaskRepository` |
| Streaks, Streak-Freezes, Badges | `ui/components/gamification/` | `domain/Streaks.kt`, `domain/Badges.kt`, `data/Gamification.kt` |
| Catch-up (verpasste Arbeit nachholen) | Challenge-Detail | `domain/CatchUp.kt` |
| Fokusmodus | `ui/screens/focus/` | `focus/FocusController` (plattformspezifisch) |
| Foto-Timelapse | `ui/screens/timelapse/` | `TimelapseRepository`, `VideoEncoder` |
| Work-Timelapse (Kamera filmt beim Arbeiten) | `ui/screens/worklapse/`, `ui/components/worklapse/` | `worklapse/*`, `WorkLapseRepository` |
| Teilen-Bild (Tag / Journey) | `ui/share/` | `ShareCardData`, `JourneyCardData` |
| Zeitstatistik | `ui/screens/stats/` | `domain/TimeStats.kt` |
| Benachrichtigungen | `ui/components/notifications/` | `notifications/*` |
| Backup / Challenge-Datei Export/Import | Settings | `TransferRepository`, `ImportValidation.kt` |
| Werbung | `ui/components/Ads*.kt`, `AdSlot.kt`, `RewardedAd.kt` | `AdsConfig` |
| Käufe (Werbefrei, Support) | `ui/screens/support/` | `EntitlementRepository`, `data/billing/` |
| Admin-Board | `ui/screens/admin/` | nur für `Role.ADMIN` |

## Gradle-Module

```mermaid
flowchart TB
    subgraph root["Projekt Challengor (settings.gradle.kts)"]
        composeApp[":composeApp<br/>UI + Datenhaltung + Plattformcode<br/>(Android-App, iOS-Framework, Desktop, Web)"]
        shared[":shared<br/>Modelle (model/) + reine Logik (domain/)<br/>keine UI, keine Speicherung"]
        server[":server<br/>Ktor-Server (nur Gerüst, Port 8080)"]
    end
    iosApp["iosApp/ (Xcode-Projekt, Swift)<br/>App-Hülle, Live Activity Widget, AdMob"]
    docs["docs/ (GitHub Pages)<br/>Landingpage + gebaute Web-App"]

    composeApp -->|implementation| shared
    server -->|implementation| shared
    iosApp -->|bindet ComposeApp.framework ein| composeApp
    composeApp -.->|jsBrowserDistribution kopiert nach| docs
```

| Modul | Pfad | Paket | Inhalt |
|---|---|---|---|
| `:shared` | `shared/src/commonMain/kotlin/tech/hookin/challengor/` | `model`, `domain` | Serialisierbare Datenklassen und alle Rechenregeln. Wird von App **und** Server genutzt. |
| `:composeApp` | `composeApp/src/<sourceSet>/kotlin/tech/hookin/challengor/` | `data`, `ui`, `notifications`, `focus`, `worklapse`, `demo` | Die eigentliche App. |
| `:server` | `server/src/main/kotlin/` | – | `Application.kt`: ein einziger GET `/`. Platzhalter für künftigen Sync. |
| `iosApp` | `iosApp/` | Swift | `iOSApp.swift` (Einstieg), `Ads.swift`, `LiveActivities.swift`, Widget `CountdownWidget/`. |

## Technologien

| Bereich | Bibliothek | Version (`gradle/libs.versions.toml`) |
|---|---|---|
| Sprache | Kotlin Multiplatform | 2.2.20 |
| UI | Compose Multiplatform, Material 3 | 1.9.0 |
| Navigation | `navigation-compose` (typsichere Routes) | 2.9.0 |
| ViewModel | `lifecycle-viewmodel-compose` | 2.9.4 |
| Datum/Zeit | `kotlinx-datetime` (0.6.x-compat!) | 0.7.1-0.6.x-compat |
| Serialisierung | `kotlinx-serialization-json` | 1.9.0 |
| Speicher | `multiplatform-settings` (SharedPreferences / NSUserDefaults / java.util.prefs / localStorage) | 1.3.0 |
| Dateien / Picker | FileKit | 0.12.0 |
| Icons | Phosphor Icons | 1.0.0 |
| Passwort-Hash | kotlincrypto SHA-2 | 0.7.1 |
| Werbung | Google Mobile Ads + UMP (Consent) | 24.9.0 / 3.2.0 |
| Käufe | Google Play Billing (Android), StoreKit 2 aus Swift (iOS) | 8.0.0 / – |
| Kamera (Android) | CameraX | 1.4.2 |
| Server | Ktor + Netty | 3.3.0 |

> ⚠️ Versionshinweise stehen als Kommentare in `libs.versions.toml` (z. B. warum kotlinx-datetime auf der
> „compat“-Version bleibt). Vor Updates lesen.

## Zielplattformen

| Plattform | Target | Einstiegspunkt |
|---|---|---|
| Android | `androidTarget` (minSdk 24, targetSdk 36) | `androidMain/.../MainActivity.kt` |
| iOS | `iosArm64`, `iosSimulatorArm64`, `iosX64` → statisches Framework `ComposeApp` | `iosApp/iosApp/iOSApp.swift` → `MainViewController()` |
| Desktop | `jvm` | `jvmMain/.../main.kt` |
| Web | `js` und `wasmJs` | `webMain/.../main.kt` |
| Server | JVM | `server/.../Application.kt` |
