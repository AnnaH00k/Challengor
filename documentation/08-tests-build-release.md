# 8. Tests, Build & Release

## 8.1 Teststruktur

```mermaid
flowchart LR
    subgraph shared["shared/src/commonTest"]
        DT["domain/*Test<br/>Recurrence, Progress, Streak, CatchUp,<br/>Badge, Schedule, TimeStats, Ics, Validation"]
        MT["model/SerializationTest"]
    end
    subgraph app["composeApp/src/commonTest"]
        RT["data/*RepositoryTest<br/>+ LocalStoreTest, TransferRepositoryTest, ..."]
        UT["ui/**/…StateTest<br/>UI-State-Builder (TodayState, TrackerState, Calendar, Share, ...)"]
        NT["notifications/NotificationPlannerTest"]
        TS["TestSupport.kt, FakeBillingClient.kt"]
    end
    subgraph jvm["composeApp/src/jvmTest"]
        RJ["ShareCardRenderTest (rendert Bilder)<br/>PlannerTimingTest"]
    end
    srv["server/src/test: ApplicationTest"]
```

| Befehl | Was |
|---|---|
| `./gradlew :shared:jvmTest` | Domänen- und Modelltests (schnell) |
| `./gradlew :composeApp:jvmTest` | App-Tests auf der JVM (schnellster Weg für `composeApp`) |
| `./gradlew :composeApp:allTests :server:test` | Alles auf allen verfügbaren Targets (laut README) |
| `./gradlew :composeApp:allTests :shared:allTests :server:test` | inkl. `shared` auf allen Targets |

Tests mit Daten: `AppContainer(settings = MapSettings(), clock = <fester Clock>, seedSamples = false, ...)` bzw. die Helfer aus `TestSupport.kt`.

## 8.2 Bauen & Starten

| Ziel | Befehl |
|---|---|
| Android Debug | `./gradlew :composeApp:assembleDebug` |
| Desktop | `./gradlew :composeApp:run` |
| Web (Wasm, Dev) | `./gradlew :composeApp:wasmJsBrowserDevelopmentRun` |
| Web (JS, Dev) | `./gradlew :composeApp:jsBrowserDevelopmentRun` |
| iOS | `iosApp/` in Xcode öffnen und starten |
| Server | `./gradlew :server:run` |

Demo-Daten für Screenshots (nur Debug): Android `adb shell am start -n tech.hookin.challengor/.MainActivity --ez seed_demo true --es screenshot_route focus`,
iOS `xcrun simctl launch booted tech.hookin.challengor -seed_demo YES -screenshot_route focus`
(siehe `MainActivity.demoOptions`, `MainViewController.demoOptions`, `mobileMain/demo/`).

## 8.3 Release

```mermaid
flowchart LR
    V["Version erhöhen<br/>Android: versionName/versionCode<br/>(composeApp/build.gradle.kts)<br/>iOS: MARKETING_VERSION/CURRENT_PROJECT_VERSION<br/>(iosApp/Configuration/Config.xcconfig)"]
    V --> T["Tests grün"]
    T --> A["Android:<br/>./gradlew :composeApp:bundleRelease<br/>→ .aab in Play Console"]
    T --> I["iOS: Xcode → Archive →<br/>Distribute → App Store Connect"]
    T --> W["Web:<br/>./gradlew :composeApp:jsBrowserDistribution<br/>→ Inhalt nach docs/app/ kopieren"]
```

Lokale Geheimnisse (alle git-ignoriert): `keystore.properties` (Play-Upload-Key, **sichern!**),
`revenuecat.android.key` in `~/.gradle/gradle.properties`, `REVENUECAT_IOS_KEY` in `iosApp/Configuration/Secrets.xcconfig`.
Details: Projekt-`README.md`, Abschnitt „Releasing to the stores“.

## 8.4 Diese Doku aktuell halten

- Neues Modell / neues Feld → [Datenmodell](03-datenmodell.md) ergänzen.
- Neuer Screen / neue Route → Navigationsgraph und Tabelle in [UI & Navigation](05-ui-navigation.md).
- Neues `expect` → Tabelle in [Architektur 2.5](02-architektur.md#25-expect--actual--alle-plattform-nahtstellen).
- Neue `SCHEMA_VERSION` → Migrationstabelle in [3.4](03-datenmodell.md#34-persistenz--migration).
