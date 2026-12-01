# 2. Architektur

## 2.1 Schichten

Challengor hat eine klassische Schichtenarchitektur. Abhängigkeiten zeigen **nur nach unten**.

```mermaid
flowchart TB
    subgraph L1["Präsentation – composeApp/ui"]
        direction LR
        Screens["Screens & Components<br/>@Composable"]
        VMs["ViewModels<br/>uiState: StateFlow"]
        Nav["Navigation<br/>Routes.kt, App.kt"]
    end
    subgraph L2["Daten – composeApp/data"]
        direction LR
        Repos["Repositories<br/>Auth, Challenge, Diary, Calendar, ..."]
        Queries["Queries.kt<br/>Lese-Erweiterungen auf LocalState"]
        Store["LocalStore<br/>hält LocalState"]
    end
    subgraph L3["Domäne – shared"]
        direction LR
        Domain["domain/<br/>ProgressCalculator, StreakCalculator,<br/>CatchUpPlanner, Recurrence, Validation, ..."]
        Model["model/<br/>Challenge, TaskTemplate, Participation, ..."]
    end
    subgraph L4["Plattform – androidMain / iosMain / jvmMain / webMain"]
        direction LR
        Plat["actual-Implementierungen<br/>Settings, PhotoStorage, VideoEncoder,<br/>NotificationScheduler, BillingClient, Ads, Kamera"]
    end

    Screens --> VMs --> Repos
    Nav --> Screens
    VMs --> Queries
    Repos --> Store
    Repos --> Domain
    Queries --> Domain
    Domain --> Model
    Store --> Model
    Repos -.->|über Interfaces| Plat
    Screens -.->|expect @Composable| Plat
```

| Schicht | Regel |
|---|---|
| `shared/model` | Nur `@Serializable data class`es, Enums, Konstanten. Keine Logik außer kleinen Helfern. |
| `shared/domain` | **Reine Funktionen**: kein Speicher, keine Uhr (bekommt `today` als Parameter), kein Compose. Darum gut testbar. |
| `composeApp/data` | Liest/schreibt `LocalState`, prüft Berechtigungen („darf dieser Tag noch bearbeitet werden?“), erzeugt IDs und Zeitstempel. |
| `composeApp/ui` | Zeigt an und leitet Nutzeraktionen an ViewModel/Repository weiter. Keine Geschäftsregeln. |
| Plattform-Source-Sets | Nur das, was es auf der Plattform nicht gemeinsam gibt. |

## 2.2 Komponentendiagramm: `AppContainer`

Es gibt **kein DI-Framework**. `AppContainer` (`composeApp/.../data/AppContainer.kt`) baut einmal alle langlebigen
Objekte. Im laufenden App-Prozess gibt es genau **eine** Instanz: `AppContainer.shared`.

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
    LocalStore --> Settings : JSON unter state_v2
    AppContainer *-- AuthRepository
    AppContainer *-- ChallengeRepository
    AppContainer *-- DiaryRepository
    AppContainer *-- TimelapseRepository
    AppContainer *-- NotificationCenter
    AppContainer *-- EntitlementRepository
    AppContainer *-- WorkLapseRepository
    AppContainer *-- AppPreferences
    AuthRepository --> LocalStore
    ChallengeRepository --> LocalStore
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

### Was `AppContainer` beim Start tut

`AppContainer.shared` wird **im Hintergrund** gebaut: Android (`ChallengorApp.onCreate`) und iOS (`setUpIosApp`)
rufen `AppContainer.startLoading()` auf. Das legt nur den Store-Client auf dem Main-Thread an und baut
den Container auf `Dispatchers.Default`. `App()` zeigt bis dahin einen leeren Bildschirm und holt den Container mit
`AppContainer.awaitShared()`. Grund: Ein Jahr Daten (≈ 1 MB JSON) zu lesen, zu dekodieren und zu migrieren dauert
Sekunden; auf dem Main-Thread meldete Android das als „App reagiert nicht“ (ANR). Wer `AppContainer.shared` direkt
liest (Receiver, Services), wartet, bis der Container fertig ist. Auf dem Main-Thread deshalb `awaitShared()` in
einer Coroutine verwenden.

1. `LocalStore` lädt `LocalState` (oder migriert alte Daten, siehe [Datenmodell](03-datenmodell.md#34-persistenz--migration)).
2. `seedSamples()` – `SampleData.seed`: entfernt alte Beispiele, frischt geänderte auf und fügt fehlende ein
   (`SampleData`, eine Datei pro Ersteller: `SamplesHookInTech.kt`, `SamplesHookBook.kt`, `SamplesChallengorTeam.kt`).
   Ein Beispiel, dem niemand beigetreten ist, wird bei jeder Änderung ersetzt; eines, dem ein echter Nutzer
   beigetreten ist, behält seine Tasks (sein Fortschritt hängt daran) und bekommt nur den aktuellen Ersteller.
   Die Ersteller haben Profilbilder, die mit der App ausgeliefert werden (`composeResources/files/avatars/`).
3. Hintergrund: Fotodateien, die nicht mehr existieren, werden vergessen (`forgetMissingFiles`).
4. Hintergrund: Wird ein Foto gelöscht, werden exportierte Timelapse-Videos aufgeräumt.
5. Nur bei `shared` zusätzlich `startBackgroundWork()`:
   - `store.saveInBackground(...)` – Speichern läuft ab jetzt im Hintergrund statt synchron.
   - `notifications.start(...)` – Benachrichtigungen folgen den Daten.
   - `syncAdFree(...)` + `entitlements.start(...)` – Werbefrei-Status aus dem Store.

> ⚠️ **Nie einen zweiten `AppContainer` in der App erzeugen.** Zwei Container hätten je eine eigene Kopie der Daten und
> würden sich gegenseitig überschreiben (Benachrichtigungs-Buttons, Alarme und UI teilen sich `AppContainer.shared`).
> Nur Tests erzeugen eigene Container (mit `MapSettings` und `seedSamples = false`).

## 2.3 Der zentrale Mechanismus: ein Zustand, ein Store

```mermaid
flowchart LR
    A["Repository-Methode<br/>z.B. setTaskDone()"] -->|"store.update { it.copy(...) }"| B["MutableStateFlow&lt;LocalState&gt;"]
    B -->|neuer Wert| C["StateFlow state"]
    C --> D["ViewModels<br/>uiStateOf(store) { build(it) }<br/>auf Dispatchers.Default"]
    C --> E["NotificationCenter<br/>(debounce 500 ms)"]
    C --> F["AppContainer-Aufräumer"]
    B -->|"Channel CONFLATED"| G["Hintergrund-Schreiber"]
    G -->|"AppJson.encodeToString"| H[("Settings: state_v2")]
```

- **Unveränderliche Daten**: `LocalState` und alle Modelle sind `data class`. Änderungen = `copy(...)`.
- **Soft Delete**: Nichts wird wirklich entfernt; `deleted = true` / `left = true` / `done = false`. So kann ein späterer
  Server-Sync Änderungen übertragen.
- **IDs werden auf dem Gerät erzeugt** (`newId()` = UUID). Manche IDs sind deterministisch
  (`completionId`, `dayNoteId`), damit es pro Tag nur einen Eintrag gibt.
- **Zeit kommt immer von `AppClock`**, nie direkt von `Clock.System` – damit Tests „heute“ festlegen können.

## 2.4 Source-Set-Hierarchie (`composeApp/build.gradle.kts`)

```mermaid
flowchart TB
    common["commonMain<br/>(fast alles)"]
    nonWeb["nonWebMain<br/>echtes Dateisystem → PhotoStorage"]
    mobile["mobileMain<br/>App-Stores, Demo-Seeder"]
    web["webMain<br/>(js + wasmJs)"]
    android["androidMain"]
    ios["iosMain<br/>(iosArm64, iosSimulatorArm64, iosX64)"]
    jvm["jvmMain (Desktop)"]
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

Die Gruppen `nonWeb` und `mobile` sind in `applyDefaultHierarchyTemplate { ... }` selbst definiert.

## 2.5 `expect` / `actual` – alle Plattform-Nahtstellen

Wenn du plattformspezifisches Verhalten ändern willst, ist das deine Landkarte. Die `expect`-Deklaration liegt in
`commonMain`, die `actual`s liegen unter demselben Pfad in den jeweiligen Source-Sets.

| `expect` (commonMain) | Zweck | Android | iOS | Desktop | Web |
|---|---|---|---|---|---|
| `data/Settings.kt` `provideSettings()` | Key-Value-Speicher | SharedPreferences | NSUserDefaults | java.util.prefs | localStorage |
| `data/PhotoStorage.kt` `providePhotoStorage()` | Fotodateien | `nonWebMain` (FileKit) | `nonWebMain` | `nonWebMain` | ❌ `NoPhotoStorage` |
| `data/VideoEncoder.kt` `provideVideoEncoder()` | MP4 erzeugen | MediaCodec | AVFoundation | ❌ | ❌ |
| `data/WorkLapseStorage.kt` | Frames/Videos der Work-Timelapse | `mobileMain` | `mobileMain` | ❌ | ❌ |
| `data/billing/BillingClient.kt` `provideBillingClient()` | Käufe | `androidMain/GooglePlayBilling` | `iosMain/StoreKitBridge` + `iosApp/Store.swift` | `NoBilling` | `NoBilling` |
| `notifications/NotificationScheduler.kt` | Benachrichtigungen planen | `AndroidNotifications.kt` (AlarmManager) | `IosNotifications.kt` + Live Activities | nichts | nichts |
| `rememberNotificationPermission()` | Berechtigung | ✔ | ✔ | – | – |
| `focus/FocusController.kt` | Fokus: stumm schalten, anpinnen | Nicht-stören + `startLockTask` | nur Hinweistext (iOS erlaubt das Apps nicht) | – | – |
| `worklapse/WorkLapseRecorder.kt` | Kamera-Aufnahme | `WorkLapseCamera` (CameraX, Vordergrund) | AVCaptureSession | – | – |
| `worklapse/WorkLapsePlatform.kt` | Kamera-Recht, Galerie, Player | ✔ | ✔ | – | – |
| `ui/components/Ads.kt` (`platformAdMode`, `PlatformBanner`, `PlatformRewardedAd`, …) | Werbung | AdMob | AdMob über Swift-Bridge (`AdsBridge.kt` ↔ `Ads.swift`) | Platzhalter | aus |
| `ui/components/diary/PhotoPicker.kt` | Kamera/Foto wählen | ✔ | ✔ | – | – |
| `ui/screens/calendar/DeviceCalendar.kt` | Termin in Gerätekalender | ✔ | `.ics` teilen | `.ics` | `.ics` |
| `ui/theme/PlatformThemeEffect.kt` | Statusleisten-Farben | ✔ | ✔ | – | – |
| `ui/utils/Share.kt`, `ImageShare.kt`, `VideoShare.kt`, `FileTransfer.kt` | Teilen, Export | ✔ | ✔ | ✔ (Datei speichern) | ✔ (Download) |

**Muster**: Fehlt eine Fähigkeit, liefert die Plattform ein `No…`-Objekt (`NoPhotoStorage`, `NoVideoEncoder`, `NoBilling`,
`NoNotifications`, …) mit `isSupported = false`. Die UI fragt `isSupported`/`exportSupported` ab und blendet Funktionen aus.

## 2.6 Architekturentscheidungen (kurz)

| Entscheidung | Begründung | Konsequenz |
|---|---|---|
| Ein JSON-Dokument statt Datenbank | Einfach, auf allen Plattformen gleich, Backup = Zustand | Bei sehr vielen Daten wird Speichern teuer → deshalb Hintergrund-Schreiber |
| Kein DI-Framework | Wenig Magie, ein Blick in `AppContainer` zeigt alles | Neue Abhängigkeiten dort von Hand verdrahten |
| Logik in `shared/domain` | Testbar ohne UI/Plattform, später auch auf dem Server nutzbar | `domain` darf nichts aus `composeApp` importieren |
| Soft Delete, Geräte-IDs, `updatedAt` | Vorbereitung für Server-Sync (Last-write-wins) | Abfragen müssen immer `!deleted` filtern (`Queries.kt` macht das) |
| Lokale Profile statt Login | Noch kein Server | `AuthRepository.register/login` existieren, aber die UI nutzt `createLocalProfile` |
