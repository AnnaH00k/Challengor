# 7. Change guide – where do I start?

For typical changes, this lists **which files** to touch in which **order** and what to watch out for.

```mermaid
flowchart TD
    Q{"What do you want to change?"}
    Q -->|look / text / layout| UI["ui/screens/... or ui/components/...<br/>→ 7.1"]
    Q -->|a rule: progress, streak,<br/>recurrence, catch-up, badges, earnings| DOM["shared/domain/...<br/>→ 7.2"]
    Q -->|a new stored field| MOD["shared/model + maybe a migration<br/>→ 7.3"]
    Q -->|a new user action| ACT["repository → ViewModel → screen<br/>→ 7.4"]
    Q -->|a new screen| SCR["Routes.kt → App.kt → screen + VM<br/>→ 7.5"]
    Q -->|a platform feature| PLAT["expect in commonMain + actual per platform<br/>→ 7.6"]
    Q -->|notifications| NOT["notifications/NotificationPlanner.kt<br/>→ 7.7"]
    Q -->|ads / purchases| MON["AdsConfig, AdUnits, BillingClient<br/>→ 7.8"]
    Q -->|the docs| DOC["documentation/*.md or tools/docgen<br/>→ 7.10"]
```

## 7.1 Change the UI

- Find the screen: [9. Pages](09-pages.md) or the table in [UI and navigation](05-ui-navigation.md#52-screens--viewmodels--repositories).
- Reusable building blocks are in `ui/components/`. Look there before building something new (`MainButton`, `MainTextInput`, `TopBars`, …).
- Colours only through `MaterialTheme.colorScheme` or `ui/theme/` – never hard-coded, or light/dark won't match.
- Values the screen shows come from `uiState`. If something is missing, extend the UI state class and its `build`
  function instead of searching `LocalState` in the composable.
- Quick try-out: desktop (`./gradlew :composeApp:run`) starts fastest; Compose Hot Reload is set up.

## 7.2 Change a rule (domain)

| Rule | File |
|---|---|
| When is a task due on a day? | `shared/.../domain/Recurrence.kt` (`isDueOn`, `tasksForDay`) |
| Time window of a participation, editable days | `domain/Schedule.kt` (`windowFor`, `canEditDay`) |
| Progress, "done", goals | `domain/Progress.kt` (`ProgressCalculator`) |
| Making up missed work | `domain/CatchUp.kt` (`CatchUpPlanner`) |
| Streaks and freezes | `domain/Streaks.kt` (`StreakCalculator`) |
| Badges | `domain/Badges.kt` (`Badge` enum + `BadgeCalculator`) |
| Validation when creating | `domain/ChallengeDraft.kt` (`validate()`), `domain/Validation.kt`, `domain/RecurrenceDraft.kt` |
| Time statistics, tracker day list | `domain/TimeStats.kt`, `domain/TimeLog.kt` |
| Billing: rates, billable, earnings | `domain/Earnings.kt` |
| Calendar recurrence, dragging, "hit" share, .ics | `domain/CalendarEvents.kt`, `domain/CalendarDrag.kt`, `domain/CalendarCoverage.kt`, `domain/IcsWriter.kt` |

Steps: adapt or write the test in `shared/src/commonTest/.../domain/<Name>Test.kt` → change the rule →
`./gradlew :shared:jvmTest`. Domain functions have no side effects, so the test is enough.

## 7.3 Add a field to a model

```mermaid
flowchart LR
    A["1. field with a default value<br/>in shared/model/X.kt"] --> B{"Old data without<br/>this field ok?"}
    B -->|yes, the default fits| C["done – no migration<br/>(ignoreUnknownKeys + defaults)"]
    B -->|no: rename, remove,<br/>convert values| D["2. LocalState.SCHEMA_VERSION + 1<br/>3. a step in LocalStore.migrate()<br/>4. comment at SCHEMA_VERSION"]
    C --> E["5. ImportValidation.kt:<br/>check/limit the new field"]
    D --> E
    E --> F["6. the repository sets the field,<br/>the UI state shows it"]
    F --> G["7. tests: SerializationTest,<br/>LocalStoreTest, TransferRepositoryTest"]
```

> ⚠️ **Always give a default value.** Without one, existing data and old backups can no longer be read.
> `LocalStore` then keeps a copy of the raw text (`state_v2_corrupt_…`), but the user sees empty data.

> ⚠️ **Never change** `@SerialName` values of sealed classes (`"relative"`, `"daily"`, …) – they are in saved data.

> ⚠️ Backups come from outside. Every new field must be limited in `data/ImportValidation.kt` (length, range, references).

The generated class diagram ([generated/models.md](generated/models.md)) picks up the new field by itself.

## 7.4 A new user action (write path)

1. **Repository** (`composeApp/.../data/XRepository.kt`): write a method that
   - checks the preconditions (does the object exist? does it belong to the user? `canEditDay`?),
   - uses `clock.nowMillis()` for `updatedAt` and `newId()` for new ids,
   - calls `store.update { state -> state.copy(...) }` **exactly once**,
   - returns a `Boolean` or a result object (no exceptions for expected cases).
2. **ViewModel**: a thin method that calls the repository (`suspend` → `viewModelScope.launch`).
3. **Screen**: a callback on the button or gesture.
4. **Test**: `composeApp/src/commonTest/.../data/XRepositoryTest.kt` with `testContainer()` from `TestSupport.kt`
   (fixed `AppClock`, `MapSettings`, no samples).

A new repository? → Add it to `AppContainer` as a `val` and wire it up.

## 7.5 Add a new screen

1. Route in `ui/navigation/Routes.kt`: `@Serializable data object FooRoute` or `data class FooRoute(val id: String)`
   (pass dates as ISO strings, not as `LocalDate`). Give it a KDoc line: the generated pages list shows it.
2. ViewModel `ui/screens/foo/FooViewModel.kt` with `uiStateOf(container.store) { ... }`.
3. Composable `ui/screens/foo/FooScreen.kt(viewModel, onBack, ...)`.
4. In `App.kt` inside the `NavHost`: `composable<FooRoute> { entry -> val route = entry.toRoute<FooRoute>(); FooScreen(viewModel { FooViewModel(container, ...) }, onBack = navController::goBack) }`.
5. Navigate from another screen through a callback (`navController.navigate(FooRoute(...))`). Screens don't know the `NavController`.
6. A new **dashboard tab** instead of a screen? → extend the `DashboardSection` enum in `ui/screens/dashboard/DashboardScreen.kt`.
7. Add an entry to [9. Pages](09-pages.md); run `./gradlew :tools:docgen:run` (or just commit: the hook does it).

## 7.6 Add a platform feature

1. In `commonMain` an interface + `expect fun provideX(): X` (or `@Composable expect fun rememberX()`) and a `NoX` object with `isSupported = false`.
2. An `actual` in **every** leaf source set that doesn't inherit it through a group: `androidMain`, `iosMain`, `jvmMain`, `webMain`
   (or once in `nonWebMain` / `mobileMain` if it is the same for the whole group).
3. If a repository needs it: a constructor parameter of `AppContainer` with default `provideX()`, so tests can pass a fake.
4. An iOS API only available as a Swift package? → bridge interface in `iosMain`, Swift implementation in `iosApp/`, registration in `iOSApp.swift` (see `AdsBridge`).
5. Android permission/component → `AndroidManifest.xml`.
6. Check [generated/platforms.md](generated/platforms.md) after running docgen: every platform column should be ticked.

## 7.7 Change notifications

- **What/when** is notified: `notifications/NotificationPlanner.kt` (pure logic, test: `NotificationPlannerTest`).
- **Settings** (morning time, countdown): `notifications/NotificationSettings.kt` + `ui/components/notifications/NotificationSettingsUi.kt`.
- **Buttons** in notifications: `NotificationAction` + `NotificationCenter.handle(...)`.
- **Display**: Android `AndroidNotifications.kt`, iOS `IosNotifications.kt` / `LiveActivities.swift`.

## 7.8 Ads and purchases

| What | Where |
|---|---|
| Ads on/off globally, mode per platform | `ui/components/AdSlot.kt` → `AdsConfig` (`mode`, `adFree`, `activeMode`) |
| Ad unit ids (one per kind of spot; Tracker and Calendar have their own banner units; `web` = the AdSense slot) | `ui/components/AdUnits.kt` (`AdUnit`, `AdUnits.forPlacement`) |
| Space for a banner | `AdSlot(placement, format)` in the screen; a new spot = an `AdPlacement` entry + a line in `AdUnits.forPlacement` |
| Banner spots | Today (between challenges), Explore (medium rectangle every `FEED_INTERVAL` cards + bottom banner), My challenges, challenge page, Time stats (after the totals and at the end), Tracker (under the week total + every `FEED_INTERVAL` day groups), Calendar (under the month grid, or fixed under the day/week grid) |
| Rewarded ads (file export, file import, save video, streak freeze, ad-free day) | `ui/components/RewardedAd.kt` (`rememberAdGate`); the gate preloads the video (`RewardedPreloader` in `Ads.kt`), and a failed load lets the action through at once. Not on the web (`platformHasVideoAds = false`) |
| Products, prices | `data/billing/BillingClient.kt` (`SupportProduct`) |
| Ad-free status | `EntitlementRepository` → `syncAdFree` → `AdsConfig.setAdFree` |
| Store connection | `androidMain/.../GooglePlayBilling.kt`, `iosMain/.../StoreKitBridge.kt` + `iosApp/iosApp/Store.swift` |

## 7.9 Pitfalls (checklist)

- [ ] **Do queries filter `deleted`/`left`?** Best use only the helpers from `Queries.kt`.
- [ ] **No `Clock.System` calls** in repositories or domain – always `AppClock` or `today` as a parameter.
- [ ] **No second `AppContainer`** outside tests.
- [ ] **Personal challenge** (`personal = true`) excluded wherever challenges are listed, counted or exported.
- [ ] **Expensive calculation in a UI state?** It already runs on `Dispatchers.Default`, but is recomputed on *every* data change.
- [ ] **Don't just update `kotlinx-datetime`** (the reason is in `libs.versions.toml`).
- [ ] **Secrets** (`keystore.properties`, `Secrets.xcconfig`, `docs.password`) are never committed.
- [ ] **`docs/`** is public (GitHub Pages); only `docs/dev/index.html` is encrypted.
- [ ] **Raise the version** before every store upload (see [Build and release](08-tests-build-release.md)).
- [ ] **`.claude/worktrees/`** holds old working copies of earlier sessions – don't change anything there; the real code is in `composeApp/`, `shared/`, `server/`, `iosApp/`.
- [ ] **Don't edit `documentation/generated/`** – it is overwritten by `tools/docgen`.

## 7.10 Change the documentation

| What | Where |
|---|---|
| Explanations, hand-made diagrams | `documentation/0*.md` (Markdown + Mermaid) |
| Generated diagrams, tables, mind map, wall map, class map | `tools/docgen/src/main/kotlin/.../docgen/` (`Models.kt`, `Navigation.kt`, `Platforms.kt`, `Repositories.kt`, `Writers.kt`, `MindMap.kt`, `WallMap.kt`, `ClassMap.kt`; the A4 pages of both maps in `A4Tiles.kt`) |
| Portal page (tabs, unlock form, print view) | `tools/docgen/src/main/resources/portal.html` |
| Vendored scripts (d3, markmap-view, mermaid) | `tools/docgen/vendor/` (see its README) |

Run `./gradlew :tools:docgen:run` and `./gradlew :tools:docgen:test`. The generator only reads text (regexes and
bracket matching on comment-free source), so keep declarations conventional (one `composable<Route>` per destination,
`val x = Type(...)` in `AppContainer`) and it keeps up by itself.
