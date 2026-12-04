# 1. Overview

## What is Challengor?

A Compose Multiplatform app to **find, create and complete challenges**: tick off tasks per day, log amounts or
time, keep a diary and progress photos, make timelapses, earn streaks and badges, plan in a calendar, work in focus
mode and get reminders. Time tracking goes as far as billing: hourly rates per project and earnings in the statistics.
Paid for by ads (AdMob in the apps, AdSense banners in the web app), an ad-free subscription and supporter purchases (Google Play Billing / StoreKit 2,
no third-party SDK).

### Features and where they live in the code

| Feature | UI entry point | Logic / data |
|---|---|---|
| Today view, ticking off tasks | `ui/screens/today/TodayScreen.kt` | `TodayViewModel`, `ChallengeRepository` |
| Time tracker (timer, manual entries) | `ui/screens/today/tracker/` | `ChallengeRepository.startTimer/stopTimer/...` |
| Create / edit a challenge | `ui/screens/create/` | `domain/ChallengeDraft.kt`, `ChallengeRepository.create/update` |
| Challenge page, joining, diary | `ui/screens/challenge/` | `ChallengeRepository.join/leave`, `DiaryRepository` |
| Explore / search | `ui/screens/explore/` | `data/Queries.kt` (`searchChallenges`, `topicCounts`) |
| Calendar (events, planning tasks, drag and resize, .ics) | `ui/screens/calendar/` | `CalendarRepository`, `domain/CalendarEvents.kt`, `domain/CalendarDrag.kt`, `domain/CalendarCoverage.kt`, `domain/IcsWriter.kt` |
| Profile, avatar, mosaic | `ui/screens/profile/` | `ProfilePictureRepository` |
| Personal everyday tasks | Today screen | `PersonalTaskRepository` |
| Streaks, streak freezes, badges | `ui/components/gamification/` | `domain/Streaks.kt`, `domain/Badges.kt`, `data/Gamification.kt` |
| Catch-up (make up missed work) | Challenge page | `domain/CatchUp.kt` |
| Counted time (other challenges' time fills a task) | Challenge page, `CountedFromSheet.kt` | `Participation.countedFrom`, `TaskTemplate.ownSources` / `linkedTaskId`, `data/Queries.kt` |
| Billing (hourly rates, billable time, earnings) | `ui/screens/challenge/BillingCard.kt`, `settings/CurrencySetting.kt`, stats | `Participation.billable/rates`, `TimeEntry.billable`, `domain/Earnings.kt` |
| Focus mode | `ui/screens/focus/` | `focus/FocusController` (platform specific) |
| Photo timelapse | `ui/screens/timelapse/` | `TimelapseRepository`, `VideoEncoder` |
| Work timelapse (the camera films you at work) | `ui/screens/worklapse/`, `ui/components/worklapse/` | `worklapse/*`, `WorkLapseRepository` |
| Share image (day / journey) | `ui/share/` | `ShareCardData`, `JourneyCardData` |
| Time statistics | `ui/screens/stats/` | `domain/TimeStats.kt`, `domain/Earnings.kt` |
| Notifications | `ui/components/notifications/` | `notifications/*` |
| Backup / challenge file export and import | Settings | `TransferRepository`, `ImportValidation.kt` |
| Clockify import (CSV/PDF) | Settings, `ClockifyImportSetting.kt` | `ClockifyFiles.kt`, `ClockifyImport.kt`, `data/pdf/` |
| Ads | `ui/components/Ads*.kt`, `AdSlot.kt`, `RewardedAd.kt` | `AdsConfig` |
| Purchases (ad-free, support) | `ui/screens/support/` | `EntitlementRepository`, `data/billing/` |
| Admin board | `ui/screens/admin/` | only for `Role.ADMIN` |
| Dashboard view | `ui/screens/overview/OverviewScreen.kt` | desktop and web setting "Main view", see [9. Pages](09-pages.md#dashboard-view-overviewscreen) |

## Gradle modules

```mermaid
flowchart TB
    subgraph root["Project Challengor (settings.gradle.kts)"]
        composeApp[":composeApp<br/>UI + data + platform code<br/>(Android app, iOS framework, desktop, web)"]
        shared[":shared<br/>models (model/) + pure logic (domain/)<br/>no UI, no storage"]
        server[":server<br/>Ktor server (skeleton only, port 8080)"]
        docgen[":tools:docgen<br/>documentation generator (JVM)"]
    end
    iosApp["iosApp/ (Xcode project, Swift)<br/>app shell, Live Activity widget, AdMob, StoreKit"]
    docs["docs/ (GitHub Pages)<br/>landing page + built web app + encrypted dev portal"]

    composeApp -->|implementation| shared
    server -->|implementation| shared
    iosApp -->|embeds ComposeApp.framework| composeApp
    composeApp -.->|jsBrowserDistribution copied to| docs
    docgen -.->|reads the source text, writes| docs
```

| Module | Path | Package | Content |
|---|---|---|---|
| `:shared` | `shared/src/commonMain/kotlin/tech/hookin/challengor/` | `model`, `domain` | Serializable data classes and every calculation rule. Used by the app **and** the server. |
| `:composeApp` | `composeApp/src/<sourceSet>/kotlin/tech/hookin/challengor/` | `data`, `ui`, `notifications`, `focus`, `worklapse`, `demo` | The app itself. |
| `:server` | `server/src/main/kotlin/` | – | `Application.kt`: a single `GET /`. Placeholder for a future sync. |
| `:tools:docgen` | `tools/docgen/` | `tech.hookin.challengor.docgen` | Reads the Kotlin source and writes `documentation/generated/` and `docs/dev/index.html`. Plain Kotlin/JVM, no dependencies. |
| `iosApp` | `iosApp/` | Swift | `iOSApp.swift` (entry), `Ads.swift`, `Store.swift`, `LiveActivities.swift`, widget `CountdownWidget/`. |

Exact file counts per source set and package: [generated/structure.md](generated/structure.md).

## Technologies

| Area | Library | Version (`gradle/libs.versions.toml`) |
|---|---|---|
| Language | Kotlin Multiplatform | 2.2.20 |
| UI | Compose Multiplatform, Material 3 | 1.9.0 |
| Navigation | `navigation-compose` (type-safe routes) | 2.9.0 |
| ViewModel | `lifecycle-viewmodel-compose` | 2.9.4 |
| Date/time | `kotlinx-datetime` (0.6.x-compat!) | 0.7.1-0.6.x-compat |
| Serialization | `kotlinx-serialization-json` | 1.9.0 |
| Storage | `multiplatform-settings` (SharedPreferences / NSUserDefaults / properties file on desktop / localStorage) | 1.3.0 |
| Files / pickers | FileKit | 0.12.0 |
| Icons | Phosphor Icons | 1.0.0 |
| Password hash | kotlincrypto SHA-2 | 0.7.1 |
| Ads | Google Mobile Ads + UMP (consent) | 24.9.0 / 3.2.0 |
| Purchases | Google Play Billing (Android), StoreKit 2 from Swift (iOS) | 8.0.0 / – |
| Camera (Android) | CameraX | 1.4.2 |
| Server | Ktor + Netty | 3.3.0 |

> ⚠️ Version notes are comments in `libs.versions.toml` (e.g. why kotlinx-datetime stays on the "compat"
> version). Read them before updating.

## Target platforms

| Platform | Target | Entry point |
|---|---|---|
| Android | `androidTarget` (minSdk 24, targetSdk 36) | `androidMain/.../MainActivity.kt` |
| iOS | `iosArm64`, `iosSimulatorArm64`, `iosX64` → static framework `ComposeApp` | `iosApp/iosApp/iOSApp.swift` → `MainViewController()` |
| Desktop | `jvm` | `jvmMain/.../main.kt` |
| Web | `js` and `wasmJs` | `webMain/.../main.kt` |
| Server | JVM | `server/.../Application.kt` |
