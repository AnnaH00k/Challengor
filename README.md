# Challengor

![Last Commit](https://img.shields.io/github/last-commit/AnnaH00k/Challengor?style=flat-square&color=purple)
![Contributors](https://img.shields.io/github/contributors/AnnaH00k/Challengor?style=flat-square&color=teal)
![Repo Size](https://img.shields.io/github/repo-size/AnnaH00k/Challengor?style=flat-square&color=gray)

<img src="composeApp/src/commonMain/composeResources/drawable/logo_challengor.png" alt="Challengor logo" width="120">

**Find and create your next challenge.** Challengor is a Compose Multiplatform app for
Android, iOS, Desktop (Windows/macOS/Linux) and Web (JS + Wasm). Live web version: `docs/` (GitHub Pages).

### Project structure

Architecture, data model, flows, pages, UML diagrams and a guide to making changes: [`documentation/`](documentation/README.md).

- `documentation/generated/` (class diagram, navigation graph, pages, platform seams, repositories, structure, mind map,
  A4 wall map) is **generated** from the code by `tools/docgen` – don't edit it, run `./gradlew :tools:docgen:run`.
- Install the git hook once per clone (`sh scripts/install-hooks.sh` or `powershell -File scripts/install-hooks.ps1`):
  commits with Kotlin changes then regenerate the docs automatically.
- The developer portal `docs/dev/` (mind map, diagrams, pages, printable wall map) is encrypted with the password in the
  git-ignored file `docs.password`; see [`docs/dev/README.md`](docs/dev/README.md).
- Notes for AI assistants and a short command reference: [`CLAUDE.md`](CLAUDE.md).

| Where | Purpose |
|---|---|
| `shared/…/model` | Serializable data classes (`Challenge`, `TaskTemplate`, `Participation`, …) |
| `shared/…/domain` | Pure logic: progress, streaks, recurrence, catch-up, validation |
| `composeApp/…/data` | `AppContainer`, `LocalStore` (all app data as one JSON document), repositories |
| `composeApp/…/ui` | Screens, ViewModels, reusable `components`, `theme`, `navigation` (typed routes) |
| `composeApp/…/notifications`, `focus`, `worklapse` | Reminders, focus mode, work timelapse recording |
| `tools/docgen` | Documentation generator (`documentation/generated/`, `docs/dev/`) |

Colours: `#C5CDB6` sage · `#1F2C13` forest green · `#000702` near black · `#A94802` errors.

Run tests on all available targets: `./gradlew :composeApp:allTests :shared:allTests :server:test`
(fastest: `./gradlew :composeApp:jvmTest :shared:jvmTest`)

### Website (GitHub Pages, served from `docs/` on `master`)

`https://annah00k.github.io/Challengor/` is the landing page (`docs/index.html`) with `privacy.html`,
`terms.html`, `support.html` and `impressum.html`, all styled by `docs/site.css`. The store listings link
to these pages. The web app itself lives in `docs/app/`. To update it:

```shell
./gradlew :composeApp:jsBrowserDistribution
# then replace the contents of docs/app/ with composeApp/build/dist/js/productionExecutable/
```

Site images live in `docs/img/` (ad-free app) and `docs/img/ads/` (the free version with ads, used in
the "Free, paid for by ads" section). They are made from the screenshots in `store-screenshots/web/`.

Once the store listings are live, put their URLs into `STORE_URLS` at the bottom of `docs/index.html`.
Preview locally with `python -m http.server 8000 -d docs`, then open `http://localhost:8000/` (landing
page) or `http://localhost:8000/app/` (web app). Don't run `jsBrowserDistribution` while
`jsBrowserDevelopmentRun` is running: they share a build folder and get in each other's way.

### Releasing to the stores

Bump the version for every upload. Each store rejects a build number it has already seen:

| | Version shown to users | Build number |
|---|---|---|
| Android | `versionName` in `composeApp/build.gradle.kts` | `versionCode` (same file) |
| iOS | `MARKETING_VERSION` in `iosApp/Configuration/Config.xcconfig` | `CURRENT_PROJECT_VERSION` (same file) |

Local secrets, all git-ignored:

- `keystore.properties` (project root): the Play upload key, with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`.
  Back up the `.jks` file and its passwords. Without it you can't ship updates.

Android: `./gradlew :composeApp:bundleRelease` (R8-shrunk, signed when `keystore.properties` exists), then
upload `composeApp/build/outputs/bundle/release/composeApp-release.aab` to Play Console.
iOS: in Xcode, Any iOS Device → Product → Archive → Distribute App → App Store Connect.

---

This is a Kotlin Multiplatform project targeting Android, iOS, Web, Desktop (JVM), Server.

* [/composeApp](./composeApp/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - [commonMain](./composeApp/src/commonMain/kotlin) is for code that’s common for all targets.
  - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
    For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
    the [iosMain](./composeApp/src/iosMain/kotlin) folder would be the right place for such calls.
    Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./composeApp/src/jvmMain/kotlin)
    folder is the appropriate location.

* [/iosApp](./iosApp/iosApp) contains iOS applications. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/server](./server/src/main/kotlin) is for the Ktor server application.

* [/shared](./shared/src) is for the code that will be shared between all targets in the project.
  The most important subfolder is [commonMain](./shared/src/commonMain/kotlin). If preferred, you
  can add code to the platform-specific folders here too.

### Build and Run Android Application

To build and run the development version of the Android app, use the run configuration from the run widget
in your IDE’s toolbar or build it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :composeApp:assembleDebug
  ```
- on Windows
  ```shell
  .\gradlew.bat :composeApp:assembleDebug
  ```

### Build and Run Desktop (JVM) Application

To build and run the development version of the desktop app, use the run configuration from the run widget
in your IDE’s toolbar or run it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :composeApp:run
  ```
- on Windows
  ```shell
  .\gradlew.bat :composeApp:run
  ```

### Build and Run Server

To build and run the development version of the server, use the run configuration from the run widget
in your IDE’s toolbar or run it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :server:run
  ```
- on Windows
  ```shell
  .\gradlew.bat :server:run
  ```

### Build and Run Web Application

To build and run the development version of the web app, use the run configuration from the run widget
in your IDE's toolbar or run it directly from the terminal:
- for the Wasm target (faster, modern browsers):
  - on macOS/Linux
    ```shell
    ./gradlew :composeApp:wasmJsBrowserDevelopmentRun
    ```
  - on Windows
    ```shell
    .\gradlew.bat :composeApp:wasmJsBrowserDevelopmentRun
    ```
- for the JS target (slower, supports older browsers):
  - on macOS/Linux
    ```shell
    ./gradlew :composeApp:jsBrowserDevelopmentRun
    ```
  - on Windows
    ```shell
    .\gradlew.bat :composeApp:jsBrowserDevelopmentRun
    ```

### Build and Run iOS Application

To build and run the development version of the iOS app, use the run configuration from the run widget
in your IDE’s toolbar or open the [/iosApp](./iosApp) directory in Xcode and run it from there.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html),
[Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform/#compose-multiplatform),
[Kotlin/Wasm](https://kotl.in/wasm/)…

We would appreciate your feedback on Compose/Web and Kotlin/Wasm in the public Slack channel [#compose-web](https://slack-chats.kotlinlang.org/c/compose-web).
If you face any issues, please report them on [YouTrack](https://youtrack.jetbrains.com/newIssue?project=CMP).
