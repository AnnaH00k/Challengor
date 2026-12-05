# Challengor – notes for Claude

Compose Multiplatform app (Android, iOS, desktop JVM, web JS + Wasm) plus a Ktor server skeleton.
Package `tech.hookin.challengor`. All app data is one `LocalState` JSON document on the device; no server sync yet.

## Layout

| Path | What |
|---|---|
| `shared/src/commonMain/.../model` | `@Serializable` data classes and enums only |
| `shared/src/commonMain/.../domain` | Pure logic: progress, streaks, recurrence, catch-up, earnings, calendar, validation |
| `composeApp/src/commonMain/.../data` | `AppContainer` (hand-written DI), `LocalStore`, repositories, `Queries.kt` |
| `composeApp/src/commonMain/.../ui` | `App.kt` NavHost, `navigation/Routes.kt`, `screens/<feature>/` (Screen + ViewModel), `components/`, `theme/` |
| `composeApp/src/{androidMain,iosMain,jvmMain,webMain,nonWebMain,mobileMain}` | `actual`s for the platform seams |
| `iosApp/` | Xcode project (Swift shell, AdMob, StoreKit 2, Live Activities) |
| `server/` | Ktor, only `GET /` |
| `tools/docgen/` | Documentation generator (Kotlin/JVM, stdlib only) |
| `docs/` | **Public** GitHub Pages site (landing page, legal pages, `docs/app/` web build). Only `docs/dev/` is ours: the encrypted dev portal |
| `documentation/` | Developer docs (English, Mermaid). Start at `documentation/README.md` |
| `.claude/worktrees/` | Old agent working copies – ignore, never edit |

## Commands (from the repo root; on Windows `.\gradlew.bat` or `./gradlew` in Git Bash)

| Task | Command |
|---|---|
| Domain/model tests | `./gradlew :shared:jvmTest` |
| App tests on the JVM (fastest) | `./gradlew :composeApp:jvmTest` |
| All tests | `./gradlew :composeApp:allTests :shared:allTests :server:test` |
| Android debug | `./gradlew :composeApp:assembleDebug` · release bundle `:composeApp:bundleRelease` |
| Desktop | `./gradlew :composeApp:run` |
| Web dev | `./gradlew :composeApp:wasmJsBrowserDevelopmentRun` or `:composeApp:jsBrowserDevelopmentRun` |
| Web release | `./gradlew :composeApp:jsBrowserDistribution`, then copy `composeApp/build/dist/js/productionExecutable/` to `docs/app/` |
| iOS | open `iosApp/` in Xcode |
| Server | `./gradlew :server:run` |
| Docs | `./gradlew :tools:docgen:run` · tests `./gradlew :tools:docgen:test` |

## Documentation

- Hand-written chapters: `documentation/01-overview.md` … `09-pages.md` (+ `testing.md`). Update them when you change
  what they explain (new screen → `09-pages.md`; new `SCHEMA_VERSION` → migration table in `03-data-model.md`).
- **`documentation/generated/` is generated – never edit it.** Run `./gradlew :tools:docgen:run`. It writes models,
  navigation, pages, platforms, repositories, structure, the markmap mind map and the A4 wall-map and class-map SVGs,
  deterministically.
- The pre-commit hook `.githooks/pre-commit` runs docgen when `.kt`/`.kts` files are staged and stages the output; it never
  blocks a commit. Install per clone with `scripts/install-hooks.sh` / `.ps1` (`git config core.hooksPath .githooks`).
- `docs/dev/index.html` (portal) is only written when the git-ignored `docs.password` exists. Never commit `docs.password`.

## Conventions

- **`shared` is pure**: no I/O, no storage, no `Clock.System`, no Compose. Domain functions take `today`/`now` as parameters.
- **Platform code behind seams**: interface + `expect fun provideX()` / `@Composable expect fun rememberX()` in commonMain,
  `actual` per source set, a `NoX` fallback with `isSupported = false`. Repositories get seams as `AppContainer` constructor
  parameters (so tests pass fakes).
- **One store**: every write is one `store.update { it.copy(...) }` in a repository; reads go through `Queries.kt` helpers
  (they filter `deleted`/`left`). Soft delete only. Ids from `newId()`, time from `AppClock`.
- **ViewModel pattern**: `val uiState = uiStateOf(container.store) { state -> state.fooUiState(...) }` (`ui/ViewModels.kt`);
  the builder is an extension on `LocalState` and is unit-tested; actions delegate to repositories. Screens get callbacks,
  never the `NavController`. Tabs kept alive use `WhileShown`.
- **New stored fields** always have defaults; renames/removals need `SCHEMA_VERSION` + a step in `LocalStore.migrate()` and
  limits in `ImportValidation.kt`. Never change `@SerialName` values.
- **Tests** use `testContainer()` from `composeApp/src/commonTest/.../data/TestSupport.kt` (MapSettings, fixed clock, no
  samples). Never create a second `AppContainer` in app code.
- Colours only from `MaterialTheme.colorScheme` / `ui/theme`. Plain, short English in code comments and docs.
- Secrets stay local and git-ignored: `keystore.properties`, `*.jks`, `iosApp/Configuration/Secrets.xcconfig`, `docs.password`.
