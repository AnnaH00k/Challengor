# 6. Platforms

Every `expect` and its `actual`s per source set: [generated/platforms.md](generated/platforms.md) (generated).

```mermaid
flowchart TB
    subgraph Shared["Shared (commonMain): App(), AppContainer, all screens, all data"]
        App["App()"]
    end
    subgraph Android
        AApp["ChallengorApp : Application<br/>channels, focus leftovers, AppContainer.startLoading()"]
        MA["MainActivity<br/>setContent { App() }"]
        Rcv["BroadcastReceiver<br/>Alarm · Action · Reschedule · FocusStop"]
        Cam["WorkLapseCamera<br/>CameraX on the process lifecycle"]
        Alias["activity-alias<br/>LauncherDark / LauncherLight"]
    end
    subgraph iOS
        Swift["iOSApp.swift (SwiftUI)"]
        Setup["setUpIosApp() · setUpAds()"]
        MVC["MainViewController()<br/>ComposeUIViewController"]
        AdsS["Ads.swift (AdMob + UMP)<br/>implements AdsBridge"]
        StoreS["Store.swift (StoreKit 2)<br/>implements StoreKitBridge"]
        LA["LiveActivities.swift + CountdownWidget<br/>implements LiveActivityBridge"]
    end
    subgraph Desktop
        JM["jvmMain/main.kt<br/>Window { App() }"]
    end
    subgraph Web
        WM["webMain/main.kt<br/>ComposeViewport { App(shared challenge id) }"]
    end
    MA --> App
    MVC --> App
    JM --> App
    WM --> App
    Swift --> Setup
    Swift --> MVC
    Setup -.-> AdsS
    Setup -.-> StoreS
    Setup -.-> LA
```

## Android (`composeApp/src/androidMain`)

| File | Job |
|---|---|
| `ChallengorApp.kt` | `Application`: app context, notification channels, clean up a stuck "do not disturb" mode, `AppContainer.startLoading()` |
| `MainActivity.kt` | Entry, demo mode (debug only), links from notifications, `notifications.refresh()` in `onResume` |
| `LauncherIcon.kt` | Switches the launcher icon to match the theme (two `activity-alias` entries in the manifest) |
| `notifications/AndroidNotifications.kt` | `AndroidNotificationScheduler` (AlarmManager, 2 days ahead), the three receivers |
| `focus/FocusController.android.kt` | "Do not disturb" (needs notification policy access) and app pinning (`startLockTask`) |
| `worklapse/WorkLapse.android.kt`, `WorkLapseCamera.kt` | Camera recording in the foreground only (CameraX bound to `ProcessLifecycleOwner`); when the user leaves the app it pauses and reminds them by notification, as on iOS. No foreground service, so no Play declaration for `FOREGROUND_SERVICE_CAMERA` |
| `data/VideoEncoder.android.kt` | Make MP4s with MediaCodec |
| `ui/components/Ads.android.kt` | AdMob banners, rewarded ads, UMP consent |
| `ui/utils/*.android.kt`, `ShareFileProvider.kt` | Sharing through a FileProvider |
| `AndroidManifest.xml` | Permissions: notifications, boot, do not disturb, internet, camera |

Configuration: `applicationId = tech.hookin.challengor`, AdMob app id as `manifestPlaceholders`, signing from
`keystore.properties`. Purchases: `androidMain/data/billing/GooglePlayBilling.kt` (Google Play Billing directly;
subscriptions are acknowledged, tips consumed). The purchase sheet opens through `BillingActivity.current`, which
`MainActivity.onResume` sets.

## iOS (`composeApp/src/iosMain` + `iosApp/`)

| File | Job |
|---|---|
| `iosApp/iosApp/iOSApp.swift` | `@main`: wires the Swift bridges, opens `challengor://` links |
| `iosMain/IosApp.kt` | `setUpIosApp(liveActivities)`: notification delegate, `AppContainer.startLoading()`, sync when the app becomes active |
| `iosMain/MainViewController.kt` | `ComposeUIViewController { App() }` + demo gate (debug) |
| `iosMain/notifications/IosNotifications.kt` | `UNUserNotificationCenter` |
| `iosMain/notifications/LiveActivities.kt` ↔ `iosApp/iosApp/LiveActivities.swift` | Countdown to the end of the day as a Live Activity (widget: `iosApp/CountdownWidget/`) |
| `iosMain/ui/components/AdsBridge.kt` ↔ `iosApp/iosApp/Ads.swift` | AdMob/UMP exist only as Swift packages → Kotlin calls Swift through an interface |
| `iosMain/data/billing/StoreKitBridge.kt` ↔ `iosApp/iosApp/Store.swift` | Purchases through StoreKit 2 (usable from Swift only); `SKIncludeConsumableInAppPurchaseHistory` in Info.plist, so tips show in the purchase history |
| `iosMain/worklapse/WorkLapse.ios.kt` | AVCaptureSession |
| `iosMain/data/VideoEncoder.ios.kt` | AVAssetWriter |
| `iosMain/focus/FocusController.ios.kt` | Hint text only (an app can't switch on Focus/Guided Access itself) |

**Pattern "Kotlin calls Swift"**: interface in `iosMain` (`AdsBridge`, `LiveActivityBridge`, `StoreKitBridge`) → a
Swift class implements it → registered at start with `setUp…(...)`. To use a new native iOS API that only exists as a
Swift package, follow exactly this pattern.

Version and build number: `iosApp/Configuration/Config.xcconfig`.

## Desktop (`jvmMain`)

`main.kt` opens a window with `App(container)`; the window icon follows the theme. Settings are kept in a properties
file `~/.challengor/settings.properties` (Java `Preferences`, used before, refuse values over 8 KB; old values are
copied over once). Ads = placeholder, no purchases, no notifications, no video export. Photos work (FileKit file
system). Start: `./gradlew :composeApp:run`. Wide windows get the navigation rail; the *Dashboard view*
(`OverviewScreen`, setting "Main view", windows ≥ 1000dp) is available on desktop and web only (`isDesktopOrWeb`), see [9. Pages](09-pages.md#dashboard-view-overviewscreen).

## Web (`webMain`, `jsMain`, `wasmJsMain`)

`main.kt` reads a shared challenge id from `#/challenge/<id>`. Storage = `localStorage`. No photos, no videos, no
purchases, no notifications (`isWebPlatform` hides what browsers can't do). The built JS version is in `docs/app/`
(GitHub Pages).

**Ads** (`webMain/.../Ads.web.kt`): AdSense banners in the same spots as on the phones, one AdSense unit per
`AdUnit` (`AdUnit.web`). Compose draws on a canvas, so each banner is a real `<ins class="adsbygoogle">` that
`WebElementView` places over its slot. An unfilled slot folds away. On `localhost` the banners carry `data-adtest="on"`.
AdSense has no video ads for websites (`platformHasVideoAds = false`): video gates let the action through and video
offers are hidden. Consent in the EEA/UK/CH comes from Google's own message, set up in AdSense (Privacy & messaging).
The same message rules Google Analytics on the whole site: `docs/consent.js` reads it through the TCF API (`__tcfapi`)
and loads Analytics only with consent for Google (vendor 755), or where EU rules don't apply. Footer "Cookie settings"
reopens it (`googlefc.showRevocationMessage`). Every page loads `adsbygoogle.js` for the message.
Auto ads are off, so the landing page shows none.

**Demo mode** (`app/?demo`, embedded by the landing page): `main.kt` sets `WebDemo.enabled`, `provideSettings()` then
uses `sessionStorage` (a visitor's real `localStorage` data is never touched; each tab starts fresh), and
`AppContainer.seedDemo()` (`data/DemoSeed.kt`) fills the empty store with the demo user "Charlotte" from `DemoData` before
the first screen, so the app opens on Today. The demo shows no ads (`AdsConfig.mode = OFF`), so the landing page stays ad-free.

## Server (`server/`)

Ktor/Netty on port `SERVER_PORT = 8080` (`shared/.../Constants.kt`), currently only `GET /`. Meant for a later sync
(roadmap: a Ktor server on a VPS in Germany). The data models are already prepared for it (device ids, `updatedAt`,
soft delete, `remoteKey` on photos).

## Capability matrix

| Capability | Android | iOS | Desktop | Web |
|---|:-:|:-:|:-:|:-:|
| Challenges, tasks, tracker, calendar, billing | ✔ | ✔ | ✔ | ✔ |
| Progress photos | ✔ | ✔ | ✔ | – |
| Export timelapse video | ✔ | ✔ | – | – |
| Work timelapse (camera) | ✔ | ✔ | – | – |
| Notifications | ✔ | ✔ (+ Live Activity) | – | – |
| Focus: mute / pin | ✔ | hint | – | – |
| Ads | AdMob | AdMob | placeholder | AdSense banners (no videos; none in the demo) |
| Purchases (Play Billing / StoreKit 2) | ✔ | ✔ | – | – |
| Backup export/import, Clockify import | ✔ | ✔ | ✔ | ✔ |
| Drag and resize calendar events with a mouse | ✔ | ✔ | ✔ | ✔ |
