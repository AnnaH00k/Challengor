# Testing

How the automated tests of Challengor are organised, how to run them, and what they do not cover yet.

All tests use `kotlin.test`. Most of them live in `commonTest`, so the same code is checked on every
target; on a developer machine they are run on the JVM target because it is the fastest.

## Running the tests

From the repository root (on Windows use `gradlew.bat`, or `./gradlew` in Git Bash):

| What | Command |
|---|---|
| Everything we normally run | `./gradlew :shared:jvmTest :composeApp:jvmTest` |
| Only the domain logic | `./gradlew :shared:jvmTest` |
| Only the app (data, notifications, UI state, JVM-only tests) | `./gradlew :composeApp:jvmTest` |
| One test class | `./gradlew :composeApp:jvmTest --tests "*PersonalTaskRepositoryTest"` |
| One test | `./gradlew :composeApp:jvmTest --tests "*TimeStatsViewModelTest.switchingThePeriodChangesRangeAndTotal"` |
| Server | `./gradlew :server:test` |
| Common tests on iOS (macOS only) | `./gradlew :shared:iosSimulatorArm64Test :composeApp:iosSimulatorArm64Test` |

Reports are written to `<module>/build/reports/tests/jvmTest/index.html`, raw results to
`<module>/build/test-results/jvmTest/`.

A full JVM run takes about a minute and runs roughly 620 tests (175 in `shared`, 447 in `composeApp`).

## Test helpers

- `composeApp/src/commonTest/.../data/TestSupport.kt`
  - `FakeClock`: a clock tests move by hand (`advanceDays`, `advanceMillis`, or set `date`). Every
    `nowMillis()` call returns a slightly later time, so ordering by timestamp stays stable.
  - `testContainer(settings, clock)`: a real `AppContainer` on in-memory `MapSettings`, without the
    sample challenges. Building a second container on the same settings simulates an app restart.
- `composeApp/src/commonTest/.../data/billing/FakeBillingClient.kt`: a scripted store for the ad-free
  purchase, used by `EntitlementRepositoryTest` and `AdFreeTest`.
- ViewModel tests set `Dispatchers.setMain(UnconfinedTestDispatcher())` (kotlinx-coroutines-test).
  ViewModels build their state on `Dispatchers.Default` (`uiStateOf` in `ui/ViewModels.kt`), so a
  change appears shortly after an action, not inside it. `TimeStatsViewModelTest` shows the pattern:
  keep a collector running and wait for the expected state with `uiState.first { ... }` and a timeout.

## Test groups

| Group | Location | Files / tests | What it covers |
|---|---|---|---|
| Shared domain | `shared/src/commonTest/.../domain`, `.../model` | 18 / 175 | Pure logic without storage: schedules and recurrence, progress and streaks, catch-up, badges, amount goals, calendar coverage/drag/events, time statistics and spread, earnings and hourly rates, ICS export, input validation, JSON (de)serialisation of the model. |
| composeApp data | `composeApp/src/commonTest/.../data` | 29 / 299 | Repositories on a real `LocalStore`: accounts and passwords, challenges, personal tasks, timer and time entries, billing, calendar, diary, photos, timelapses and work-lapses, streak freezes, preferences, entitlements. Storage concerns: schema migrations (`LocalStoreTest`), migration from the first app version (`LegacyMigrationTest`), JSON settings (`JsonSettingsStoreTest`), backup/challenge import and its sanitising (`TransferRepositoryTest`, `ImportValidationTest`), Clockify import. |
| Notifications | `composeApp/src/commonTest/.../notifications` | 2 / 14 | What reminders are planned and when (`NotificationPlanner`), event reminders. Not the platform scheduler itself. |
| UI state | `composeApp/src/commonTest/.../ui` | 26 / 122 | State builders and ViewModels without Compose: Today and tracker, calendar, time statistics, focus clock, profile mosaic, share cards, settings sections, colour picker maths, money formatting, ad units and ad-free, deep links, theme specs. No composable is rendered here. |
| jvmTest | `composeApp/src/jvmTest` | 5 / 12 | Things that need the JVM: rendering share cards to images, reading Clockify PDFs, bundled resources (sample avatars), and two timing guards (`LargeStateBenchmarkTest`, `PlannerTimingTest`) that fail if screens or the notification planner become much slower. |
| Server | `server/src/test` | 1 / 1 | The Ktor template route only (see below). |

## Thin tests

These tests exist but protect little. They are not wrong, just worth knowing about before relying on them.

| Test | Why it is thin |
|---|---|
| `ui/screens/explore/ExploreSegmentTest` | Only checks the default segment and the three labels. It is a guard against renaming, not a behaviour test; the Explore lists themselves are untested. |
| `ui/navigation/AppLinksTest` | Good on what it checks (unsafe ids, unknown kinds, foreign schemes are refused), but only for the `diary` link. Other entry points (`openToday`, `openDiary`) and consuming a request are not covered. |
| `server/.../ApplicationTest` | The Ktor template test: `GET /` returns a greeting. The server has no real API yet, so there is nothing more to test. |
| `ui/screens/challenge/JoinChallengeTest` | One scenario (joining a sample challenge needs no video ad). The rest of `ChallengeDetailViewModel` (leave, restart, edit rights) is only covered indirectly through `ChallengeRepositoryTest`. |
| `ui/screens/settings/SettingsSectionsTest` | Checks the section list, not anything inside the sections. |
| `jvmTest/.../BundledAvatarTest` | Only checks that the files exist and are not empty. |
| `jvmTest/.../PlannerTimingTest`, `LargeStateBenchmarkTest` | Time limits with generous bounds. They catch large slowdowns only and can be flaky on a very busy machine. |

## Remaining gaps

- **Platform actuals.** The `expect`/`actual` code in `androidMain`, `iosMain`, `jvmMain`, `mobileMain`
  and `webMain` (settings provider, photo and work-lapse storage, video encoder, notification scheduler,
  camera recorder, billing client factory) has no tests. Common tests run against in-memory fakes and
  `MapSettings`.
- **Real billing.** Only `FakeBillingClient` is tested. Google Play Billing and StoreKit flows
  (pending purchases, refunds, restore on a new device) need manual testing or instrumented tests.
- **Compose UI.** No composable is rendered in a test (no `runComposeUiTest`, no screenshot tests).
  Layout, navigation between screens, and accessibility are checked by hand.
- **Android and iOS instrumented tests.** There are no `androidInstrumentedTest` or XCTest targets.
  Notifications, file pickers, camera, sharing, and backup/restore through the OS are untested on devices.
- **Web (wasmJs).** The web app is built but has no tests of its own.
- **Server.** Will need real tests once the Ktor API exists (auth, sync, validation of uploads).
