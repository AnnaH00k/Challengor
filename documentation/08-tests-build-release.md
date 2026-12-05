# 8. Tests, build and release

## 8.1 Test structure

Conventions and helpers in detail: [Testing](testing.md).

```mermaid
flowchart LR
    subgraph shared["shared/src/commonTest"]
        DT["domain/*Test<br/>Recurrence, Progress, Streak, CatchUp,<br/>Badge, Schedule, TimeStats, Earnings, Ics, Validation"]
        MT["model/SerializationTest"]
    end
    subgraph app["composeApp/src/commonTest"]
        RT["data/*RepositoryTest<br/>+ LocalStoreTest, TransferRepositoryTest, CountedFromTest, ..."]
        UT["ui/**/…StateTest<br/>UI state builders (TodayState, TrackerState, Calendar, Share, ...)"]
        NT["notifications/NotificationPlannerTest"]
        TS["TestSupport.kt (testContainer), FakeBillingClient.kt"]
    end
    subgraph jvm["composeApp/src/jvmTest"]
        RJ["ShareCardRenderTest (renders images)<br/>PlannerTimingTest"]
    end
    srv["server/src/test: ApplicationTest"]
    gen["tools/docgen/src/test: CryptoTest"]
```

| Command | What |
|---|---|
| `./gradlew :shared:jvmTest` | Domain and model tests (fast) |
| `./gradlew :composeApp:jvmTest` | App tests on the JVM (fastest way for `composeApp`) |
| `./gradlew :composeApp:allTests :server:test` | Everything on all available targets |
| `./gradlew :composeApp:allTests :shared:allTests :server:test` | Including `shared` on all targets |
| `./gradlew :tools:docgen:test` | The documentation generator (encryption round trip) |

Tests with data: `testContainer()` from `TestSupport.kt` – an `AppContainer` with `MapSettings`, a fixed clock and
`seedSamples = false`.

## 8.2 Build and run

| Target | Command |
|---|---|
| Android debug | `./gradlew :composeApp:assembleDebug` |
| Desktop | `./gradlew :composeApp:run` |
| Web (Wasm, dev) | `./gradlew :composeApp:wasmJsBrowserDevelopmentRun` |
| Web (JS, dev) | `./gradlew :composeApp:jsBrowserDevelopmentRun` |
| iOS | open `iosApp/` in Xcode and run |
| Server | `./gradlew :server:run` |
| Docs | `./gradlew :tools:docgen:run` |

Demo data for screenshots (debug only): Android `adb shell am start -n tech.hookin.challengor/.MainActivity --ez seed_demo true --es screenshot_route focus`,
iOS `xcrun simctl launch booted tech.hookin.challengor -seed_demo YES -screenshot_route focus`
(see `MainActivity.demoOptions`, `MainViewController.demoOptions`, `mobileMain/demo/`, `store-screenshots/README.md`).

## 8.3 Release

```mermaid
flowchart LR
    V["Raise the version<br/>Android: versionName/versionCode<br/>(composeApp/build.gradle.kts)<br/>iOS: MARKETING_VERSION/CURRENT_PROJECT_VERSION<br/>(iosApp/Configuration/Config.xcconfig)"]
    V --> T["tests green"]
    T --> A["Android:<br/>./gradlew :composeApp:bundleRelease<br/>→ .aab to Play Console"]
    T --> I["iOS: Xcode → Archive →<br/>Distribute → App Store Connect"]
    T --> W["Web:<br/>./gradlew :composeApp:jsBrowserDistribution<br/>→ copy the contents to docs/app/"]
```

Local secrets (git-ignored): `keystore.properties` (Play upload key, **back it up!**) and `docs.password` (the
developer portal). Purchases need no keys: they run directly through Google Play Billing and StoreKit.
Details: project `README.md`, section "Releasing to the stores".

## 8.4 Keeping these docs up to date

**Generated** (never edit): `documentation/generated/` and `docs/dev/index.html` come from `tools/docgen`.

```mermaid
flowchart LR
    C["git commit<br/>with .kt / .kts files"] --> H[".githooks/pre-commit"]
    H --> G["./gradlew -q :tools:docgen:run"]
    G --> O1["documentation/generated/*<br/>models, navigation, pages, platforms,<br/>repositories, structure, mindmap,<br/>wallmap/, classmap/"]
    G -->|"docs.password exists"| O2["docs/dev/index.html<br/>(encrypted portal)"]
    O1 --> A["git add documentation/generated docs/dev"]
    O2 --> A
    G -.->|"fails"| WARN["warning only,<br/>the commit goes on"]
```

- Install the hook once per clone: `sh scripts/install-hooks.sh` (Git Bash, macOS, Linux) or
  `powershell -File scripts/install-hooks.ps1`. Both run `git config core.hooksPath .githooks`.
- Output is deterministic: sorted, no timestamps, only the commit line ("generated from commit `abc1234`", the last
  commit that changed Kotlin code). Running the generator twice gives no diff.
- **Portal password**: put one line with the password into `docs.password` in the repository root (git-ignored).
  Without it, the generator still writes `documentation/generated/` but skips `docs/dev/index.html` and prints a warning.
  The page decrypts in the browser (WebCrypto: PBKDF2-SHA256, 310,000 iterations → AES-256-GCM). An unchanged content
  keeps the same ciphertext, so the page only changes when the docs do.
- **Wall map**: tab *Wall map* in the portal (zoom view to read it on screen, *Show sheets* and *Print wall map* for paper) (or the SVGs in `documentation/generated/wallmap/`). Print at 100 %
  on A4 portrait; page 1 is the assembly map, then one sheet per tile (label like `B3` in the corner, neighbours at the
  edges, cut marks and a 5 mm overlap strip on the right and bottom).
- **Class map**: tab *Class map* (zoom view with search, or `documentation/generated/classmap/`). A UML class diagram of everything in
  `shared` and `composeApp` `commonMain`: one box per class, interface, object and enum (fields, then functions), one
  «file» box per file with top-level functions, one «expect» box per platform seam. Lines show inheritance, fields
  and uses. Printed the same way as the wall map; page 1 has the legend. No box is ever cut by a seam, and a box
  taller than a sheet is split into `(1/2)`, `(2/2)`. Boxes sit in a grid; lines run only in the gaps between columns
  and rows, each in its own lane and colour (neighbouring lanes differ), never under a box. In the portal's zoom view,
  hover a line to bring it forward, or click a box to show only its lines.

**Hand-written** – update when you change:

- a model or field → explanation in [Data model](03-data-model.md) (the class diagram is generated);
- a screen or route → [Pages](09-pages.md) and, if it changes the big picture, [UI and navigation](05-ui-navigation.md);
- an `expect` → the explanation table in [Architecture 2.5](02-architecture.md#25-expect--actual--all-platform-seams);
- `SCHEMA_VERSION` → the migration table in [3.4](03-data-model.md#34-persistence-and-migration).
