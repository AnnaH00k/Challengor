# 2. Architecture

## 2.1 Layers

Challengor has a classic layered architecture. Dependencies point **downwards only**.

```mermaid
flowchart TB
    subgraph L1["Presentation – composeApp/ui"]
        direction LR
        Screens["Screens & components<br/>@Composable"]
        VMs["ViewModels<br/>uiState: StateFlow"]
        Nav["Navigation<br/>Routes.kt, App.kt"]
    end
    subgraph L2["Data – composeApp/data"]
        direction LR
        Repos["Repositories<br/>Auth, Challenge, Diary, Calendar, ..."]
        Queries["Queries.kt<br/>read extensions on LocalState"]
        Store["LocalStore<br/>holds LocalState"]
    end
    subgraph L3["Domain – shared"]
        direction LR
        Domain["domain/<br/>ProgressCalculator, StreakCalculator,<br/>CatchUpPlanner, Recurrence, Earnings, Validation, ..."]
        Model["model/<br/>Challenge, TaskTemplate, Participation, ..."]
    end
    subgraph L4["Platform – androidMain / iosMain / jvmMain / webMain"]
        direction LR
        Plat["actual implementations<br/>Settings, PhotoStorage, VideoEncoder,<br/>NotificationScheduler, BillingClient, ads, camera"]
    end

    Screens --> VMs --> Repos
    Nav --> Screens
    VMs --> Queries
    Repos --> Store
    Repos --> Domain
    Queries --> Domain
    Domain --> Model
    Store --> Model
    Repos -.->|through interfaces| Plat
    Screens -.->|expect @Composable| Plat
```

| Layer | Rule |
|---|---|
| `shared/model` | Only `@Serializable data class`es, enums and constants. No logic apart from small helpers. |
| `shared/domain` | **Pure functions**: no storage, no clock (gets `today` as a parameter), no Compose, no I/O. That is why it is easy to test. |
| `composeApp/data` | Reads and writes `LocalState`, checks permissions ("may this day still be edited?"), creates ids and timestamps. |
| `composeApp/ui` | Shows things and passes user actions on to a ViewModel or repository. No business rules. |
| Platform source sets | Only what the platforms do not share. |

## 2.2 Component diagram: `AppContainer`

There is **no DI framework**. `AppContainer` (`composeApp/.../data/AppContainer.kt`) builds all long-lived objects
once. The running app has exactly **one** instance: `AppContainer.shared`. The always-current list of what it builds
and what each part depends on is generated: [generated/repositories.md](generated/repositories.md).

```mermaid
classDiagram
    direction LR
    class AppContainer {
        +AppContainer shared$
        +store LocalStore
        +clock AppClock
        +auth AuthRepository
        +challenges ChallengeRepository
        +personalTasks PersonalTaskRepository
        +calendar CalendarRepository
        +gamification GamificationRepository
        +preferences AppPreferences
        +transfer TransferRepository
        +clockify ClockifyImporter
        +diary DiaryRepository
        +profilePictures ProfilePictureRepository
        +timelapses TimelapseRepository
        +notifications NotificationCenter
        +focusPreferences FocusPreferences
        +entitlements EntitlementRepository
        +workLapses WorkLapseRepository
        +workLapseCapture WorkLapseCapture
        +workLapseRecorder WorkLapseRecorder
        +importBackup(text) BackupImport
        +deleteAllData()
    }
    class LocalStore {
        +state StateFlow~LocalState~
        +current LocalState
        +update(transform)
        +saveInBackground(scope)
    }
    class Settings {
        <<multiplatform-settings>>
    }
    class PhotoStorage {
        <<interface>>
    }
    class VideoEncoder {
        <<interface>>
    }
    class NotificationScheduler {
        <<interface>>
    }
    class BillingClient {
        <<interface>>
    }
    class WorkLapseStorage {
        <<interface>>
    }
    class WorkLapseRecorder {
        <<interface>>
    }

    AppContainer *-- LocalStore
    LocalStore --> Settings : JSON under state_v2
    AppContainer *-- AuthRepository
    AppContainer *-- ChallengeRepository
    AppContainer *-- DiaryRepository
    AppContainer *-- TimelapseRepository
    AppContainer *-- NotificationCenter
    AppContainer *-- EntitlementRepository
    AppContainer *-- WorkLapseRepository
    AppContainer *-- AppPreferences
    AppContainer *-- ClockifyImporter
    AuthRepository --> LocalStore
    ChallengeRepository --> LocalStore
    ClockifyImporter --> LocalStore
    DiaryRepository --> LocalStore
    DiaryRepository --> PhotoStorage
    TimelapseRepository --> PhotoStorage
    TimelapseRepository --> VideoEncoder
    NotificationCenter --> LocalStore
    NotificationCenter --> ChallengeRepository
    NotificationCenter --> NotificationScheduler
    EntitlementRepository --> BillingClient
    EntitlementRepository --> AppPreferences
    WorkLapseRepository --> WorkLapseStorage
    WorkLapseRepository --> VideoEncoder
    AppPreferences --> Settings
```

### What `AppContainer` does at start

`AppContainer.shared` is built **in the background**: Android (`ChallengorApp.onCreate`) and iOS (`setUpIosApp`)
call `AppContainer.startLoading()`. That only creates the store client on the main thread and builds the container
on `Dispatchers.Default`. Until then `App()` shows an empty screen and gets the container with
`AppContainer.awaitShared()`. Reason: reading, decoding and migrating a year of data (≈ 1 MB of JSON) takes seconds;
on the main thread Android reported that as "app not responding" (ANR). Code that reads `AppContainer.shared`
directly (receivers, services) waits until the container is built. On the main thread, use `awaitShared()` in a
coroutine instead.

1. `LocalStore` loads `LocalState` (or migrates old data, see [Data model](03-data-model.md#34-persistence-and-migration)).
2. `seedSamples()` – `SampleData.seed`: removes old samples, refreshes changed ones and adds missing ones
   (`SampleData`, one file per creator: `SamplesHookInTech.kt`, `SamplesHookBook.kt`, `SamplesChallengorTeam.kt`).
   A sample nobody joined is replaced on every change; one a real user joined keeps its tasks (their progress
   depends on them) and only gets the current creator. The creators have profile pictures shipped with the app
   (`composeResources/files/avatars/`).
3. Background: photo files that no longer exist are forgotten (`forgetMissingFiles`).
4. Background: when a photo is deleted, exported timelapse videos are cleaned up.
5. Only for `shared`, additionally `startBackgroundWork()`:
   - `store.saveInBackground(...)` – from now on saving runs in the background instead of synchronously.
   - `notifications.start(...)` – notifications follow the data.
   - `syncAdFree(...)` + `entitlements.start(...)` – the ad-free status from the store.

> ⚠️ **Never create a second `AppContainer` in the app.** Two containers would each hold their own copy of the data
> and overwrite each other (notification buttons, alarms and the UI all share `AppContainer.shared`).
> Only tests create their own containers (with `MapSettings` and `seedSamples = false`, see `testContainer()`).

## 2.3 The central mechanism: one state, one store

```mermaid
flowchart LR
    A["repository method<br/>e.g. setTaskDone()"] -->|"store.update { it.copy(...) }"| B["MutableStateFlow&lt;LocalState&gt;"]
    B -->|new value| C["StateFlow state"]
    C --> D["ViewModels<br/>uiStateOf(store) { build(it) }<br/>on Dispatchers.Default"]
    C --> E["NotificationCenter<br/>(debounce 500 ms)"]
    C --> F["AppContainer clean-ups"]
    B -->|"Channel CONFLATED"| G["background writer"]
    G -->|"AppJson.encodeToString"| H[("Settings: state_v2")]
```

- **Immutable data**: `LocalState` and all models are `data class`es. A change is a `copy(...)`.
- **Soft delete**: nothing is really removed; `deleted = true` / `left = true` / `done = false`. That way a later
  server sync can transfer changes.
- **Ids are created on the device** (`newId()` = UUID). Some ids are deterministic (`completionId`, `dayNoteId`,
  Clockify import ids) so there is only one entry per day or a re-import is recognised.
- **Time always comes from `AppClock`**, never directly from `Clock.System`, so tests can fix "today".
- **Lookups are indexed**: `LocalState.index` (`StateIndex.kt`) builds maps on first use; never stored.

## 2.4 Source set hierarchy (`composeApp/build.gradle.kts`)

```mermaid
flowchart TB
    common["commonMain<br/>(almost everything)"]
    nonWeb["nonWebMain<br/>real file system → PhotoStorage"]
    mobile["mobileMain<br/>app stores, demo seeder"]
    web["webMain<br/>(js + wasmJs)"]
    android["androidMain"]
    ios["iosMain<br/>(iosArm64, iosSimulatorArm64, iosX64)"]
    jvm["jvmMain (desktop)"]
    js["jsMain"]
    wasm["wasmJsMain"]

    common --> nonWeb
    common --> mobile
    common --> web
    nonWeb --> android
    nonWeb --> ios
    nonWeb --> jvm
    mobile --> android
    mobile --> ios
    web --> js
    web --> wasm
```

The groups `nonWeb` and `mobile` are defined in `applyDefaultHierarchyTemplate { ... }`.

## 2.5 `expect` / `actual` – all platform seams

If you want to change platform-specific behaviour, this is your map. The `expect` declaration is in `commonMain`,
the `actual`s are under the same path in the respective source sets. The complete, always-current list of every
`expect` with its `actual`s is generated: [generated/platforms.md](generated/platforms.md). The table below explains
what each seam does on each platform.

| `expect` (commonMain) | Purpose | Android | iOS | Desktop | Web |
|---|---|---|---|---|---|
| `data/Settings.kt` `provideSettings()` | key-value storage | SharedPreferences | NSUserDefaults | properties file `~/.challengor/settings.properties` | localStorage |
| `data/PhotoStorage.kt` `providePhotoStorage()` | photo files | `nonWebMain` (FileKit) | `nonWebMain` | `nonWebMain` | ❌ `NoPhotoStorage` |
| `data/VideoEncoder.kt` `provideVideoEncoder()` | make MP4s | MediaCodec | AVFoundation | ❌ | ❌ |
| `data/WorkLapseStorage.kt` | frames/videos of the work timelapse | `mobileMain` | `mobileMain` | ❌ | ❌ |
| `data/billing/BillingClient.kt` `provideBillingClient()` | purchases | `androidMain/GooglePlayBilling` | `iosMain/StoreKitBridge` + `iosApp/Store.swift` | `NoBilling` | `NoBilling` |
| `notifications/NotificationScheduler.kt` | schedule notifications | `AndroidNotifications.kt` (AlarmManager) | `IosNotifications.kt` + Live Activities | nothing | nothing |
| `rememberNotificationPermission()` | permission | ✔ | ✔ | – | – |
| `focus/FocusController.kt` | focus: mute, pin the app | Do not disturb + `startLockTask` | hint text only (iOS doesn't allow apps to) | – | – |
| `worklapse/WorkLapseRecorder.kt` | camera recording | `WorkLapseCamera` (CameraX, foreground only) | AVCaptureSession | – | – |
| `worklapse/WorkLapsePlatform.kt` | camera permission, gallery, player | ✔ | ✔ | – | – |
| `ui/components/Ads.kt` (`platformAdMode`, `PlatformBanner`, `PlatformRewardedAd`, …) | ads | AdMob | AdMob through a Swift bridge (`AdsBridge.kt` ↔ `Ads.swift`) | placeholder | AdSense banners (`WebElementView`), no videos |
| `ui/components/diary/PhotoPicker.kt` | take/pick a photo | ✔ | ✔ | – | – |
| `ui/screens/calendar/DeviceCalendar.kt` | event to the device calendar | ✔ | share `.ics` | `.ics` | `.ics` |
| `ui/screens/calendar/ResizeCursor.kt` | pointer over event edges | vertical double arrow (mouse) | hand | north–south resize | hand |
| `ui/theme/PlatformThemeEffect.kt` | status bar colours | ✔ | ✔ | – | – |
| `ui/utils/Share.kt`, `ImageShare.kt`, `VideoShare.kt`, `FileTransfer.kt` | share, export | ✔ | ✔ | ✔ (save file) | ✔ (download) |
| `ui/utils/Platform.kt` `isWebPlatform` | hide what browsers can't do | `nonWebMain` | `nonWebMain` | `nonWebMain` | `webMain` |

**Pattern**: if a platform lacks a capability, it provides a `No…` object (`NoPhotoStorage`, `NoVideoEncoder`,
`NoBilling`, `NoNotifications`, …) with `isSupported = false`. The UI asks `isSupported`/`exportSupported` and
hides the feature.

## 2.6 Architecture decisions (short)

| Decision | Reason | Consequence |
|---|---|---|
| One JSON document instead of a database | Simple, the same on every platform, backup = state | Saving gets expensive with lots of data → hence the background writer |
| No DI framework | Little magic, one look at `AppContainer` shows everything | Wire new dependencies there by hand |
| Logic in `shared/domain` | Testable without UI or platform, can later run on the server too | `domain` must not import anything from `composeApp` |
| Soft delete, device ids, `updatedAt` | Prepared for server sync (last write wins) | Queries must always filter `!deleted` (`Queries.kt` does) |
| Local profiles instead of login | No server yet | `AuthRepository.register/login` exist, but the UI uses `createLocalProfile` |
| Documentation partly generated | Diagrams of models, routes, seams and containers can't go stale | `documentation/generated/` is never edited by hand; `tools/docgen` runs in the pre-commit hook |
