# 6. Plattformen

```mermaid
flowchart TB
    subgraph Shared["Gemeinsam (commonMain): App(), AppContainer, alle Screens, alle Daten"]
        App["App()"]
    end
    subgraph Android
        AApp["ChallengorApp : Application<br/>Kanäle, Fokus-Reste, AppContainer.shared"]
        MA["MainActivity<br/>setContent { App() }"]
        Rcv["BroadcastReceiver<br/>Alarm · Action · Reschedule · FocusStop"]
        Svc["WorkLapseCamera<br/>CameraX am Prozess-Lifecycle"]
        Alias["activity-alias<br/>LauncherDark / LauncherLight"]
    end
    subgraph iOS
        Swift["iOSApp.swift (SwiftUI)"]
        Setup["setUpIosApp() · setUpAds()"]
        MVC["MainViewController()<br/>ComposeUIViewController"]
        AdsS["Ads.swift (AdMob + UMP)<br/>implementiert AdsBridge"]
        LA["LiveActivities.swift + CountdownWidget<br/>implementiert LiveActivityBridge"]
    end
    subgraph Desktop
        JM["jvmMain/main.kt<br/>Window { App() }"]
    end
    subgraph Web
        WM["webMain/main.kt<br/>ComposeViewport { App(geteilte Challenge-ID) }"]
    end
    MA --> App
    MVC --> App
    JM --> App
    WM --> App
    Swift --> Setup
    Swift --> MVC
    Setup -.-> AdsS
    Setup -.-> LA
```

## Android (`composeApp/src/androidMain`)

| Datei | Aufgabe |
|---|---|
| `ChallengorApp.kt` | `Application`: App-Context, Benachrichtigungskanäle, hängengebliebenen „Nicht stören“-Modus aufräumen, `AppContainer.shared` erzeugen |
| `MainActivity.kt` | Einstieg, Demo-Modus (nur Debug), Links aus Benachrichtigungen, `notifications.refresh()` in `onResume` |
| `LauncherIcon.kt` | Wechselt das Launcher-Icon passend zum Theme (zwei `activity-alias` im Manifest) |
| `notifications/AndroidNotifications.kt` | `AndroidNotificationScheduler` (AlarmManager, 2 Tage voraus), die drei Receiver |
| `focus/FocusController.android.kt` | „Nicht stören“ (braucht Zugriff auf die Benachrichtigungsrichtlinie) und App-Pinning (`startLockTask`) |
| `worklapse/WorkLapse.android.kt`, `WorkLapseCamera.kt` | Kamera-Aufnahme nur im Vordergrund (CameraX an `ProcessLifecycleOwner`); beim Verlassen der App pausiert sie selbst und erinnert per Benachrichtigung, wie auf iOS. Kein Foreground-Service, damit keine Play-Erklärung für `FOREGROUND_SERVICE_CAMERA` |
| `data/VideoEncoder.android.kt` | MP4 mit MediaCodec erzeugen |
| `ui/components/Ads.android.kt` | AdMob-Banner, Rewarded Ads, UMP-Consent |
| `ui/utils/*.android.kt`, `ShareFileProvider.kt` | Teilen über FileProvider |
| `AndroidManifest.xml` | Berechtigungen: Notifications, Boot, Nicht stören, Internet, Kamera, Foreground-Service |

Konfiguration: `applicationId = tech.hookin.challengor`, AdMob-App-ID als `manifestPlaceholders`, Signing aus `keystore.properties`.
Käufe: `androidMain/data/billing/GooglePlayBilling.kt` (Google Play Billing direkt; Abos werden bestätigt, Trinkgelder
verbraucht). Das Kauf-Sheet öffnet über `BillingActivity.current`, das `MainActivity.onResume` setzt.

## iOS (`composeApp/src/iosMain` + `iosApp/`)

| Datei | Aufgabe |
|---|---|
| `iosApp/iosApp/iOSApp.swift` | `@main`: verdrahtet Swift-Bridges, öffnet `challengor://`-Links |
| `iosMain/IosApp.kt` | `setUpIosApp(liveActivities)`: Notification-Delegate, `AppContainer.shared`, Sync bei App-Aktivierung |
| `iosMain/MainViewController.kt` | `ComposeUIViewController { App() }` + Demo-Gate (Debug) |
| `iosMain/notifications/IosNotifications.kt` | `UNUserNotificationCenter` |
| `iosMain/notifications/LiveActivities.kt` ↔ `iosApp/iosApp/LiveActivities.swift` | Countdown bis Tagesende als Live Activity (Widget: `iosApp/CountdownWidget/`) |
| `iosMain/ui/components/AdsBridge.kt` ↔ `iosApp/iosApp/Ads.swift` | AdMob/UMP gibt es nur als Swift-Paket → Kotlin ruft über ein Interface Swift auf |
| `iosMain/data/billing/StoreKitBridge.kt` ↔ `iosApp/iosApp/Store.swift` | Käufe über StoreKit 2 (nur aus Swift nutzbar); `SKIncludeConsumableInAppPurchaseHistory` in Info.plist, damit Trinkgelder in der Kaufhistorie stehen |
| `iosMain/worklapse/WorkLapse.ios.kt` | AVCaptureSession |
| `iosMain/data/VideoEncoder.ios.kt` | AVAssetWriter |
| `iosMain/focus/FocusController.ios.kt` | Nur Hinweistext (Focus/Guided Access kann eine App nicht selbst einschalten) |

**Muster „Kotlin ruft Swift“**: Interface in `iosMain` (`AdsBridge`, `LiveActivityBridge`, `StoreKitBridge`) → Swift-Klasse implementiert es →
beim Start mit `setUp…(...)` registriert. Willst du eine neue native iOS-API nutzen, die es nur als Swift-Paket gibt, folgst du genau diesem Muster.

Version und Build-Nummer: `iosApp/Configuration/Config.xcconfig`.

## Desktop (`jvmMain`)

`main.kt` öffnet ein Fenster mit `App(container)`, das Fenster-Icon folgt dem Theme. Werbung = Platzhalter, keine Käufe, keine
Benachrichtigungen, kein Video-Export. Fotos gehen (FileKit-Dateisystem). Start: `./gradlew :composeApp:run`.

## Web (`webMain`, `jsMain`, `wasmJsMain`)

`main.kt` liest eine geteilte Challenge-ID aus `#/challenge/<id>`. Speicher = `localStorage`. Keine Fotos, keine Videos,
keine Werbung, keine Käufe, keine Benachrichtigungen. Die gebaute JS-Version liegt in `docs/app/` (GitHub Pages).

## Server (`server/`)

Ktor/Netty auf Port `SERVER_PORT = 8080` (`shared/.../Constants.kt`), aktuell nur `GET /`. Gedacht für einen späteren Sync.
Die Datenmodelle sind schon darauf vorbereitet (Geräte-IDs, `updatedAt`, Soft Delete, `remoteKey` bei Fotos).

## Fähigkeiten-Matrix

| Fähigkeit | Android | iOS | Desktop | Web |
|---|:-:|:-:|:-:|:-:|
| Challenges, Tasks, Tracker, Kalender | ✔ | ✔ | ✔ | ✔ |
| Fortschrittsfotos | ✔ | ✔ | ✔ | – |
| Timelapse-Video exportieren | ✔ | ✔ | – | – |
| Work-Timelapse (Kamera) | ✔ | ✔ | – | – |
| Benachrichtigungen | ✔ | ✔ (+ Live Activity) | – | – |
| Fokus: stumm / anpinnen | ✔ | Hinweis | – | – |
| Werbung | AdMob | AdMob | Platzhalter | aus |
| Käufe (Play Billing / StoreKit 2) | ✔ | ✔ | – | – |
| Backup Export/Import | ✔ | ✔ | ✔ | ✔ |
