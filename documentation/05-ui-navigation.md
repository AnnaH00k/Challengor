# 5. UI and navigation

## 5.1 Navigation graph

All destinations are type-safe `@Serializable` routes in `ui/navigation/Routes.kt`. The graph is in `App.kt`
(`NavHost { composable<...> }`). The generated, always-current graph with every `navigate(...)` call and its callback
is [generated/navigation.md](generated/navigation.md); every page is described in [9. Pages](09-pages.md).

```mermaid
flowchart TB
    Welcome["WelcomeRoute<br/>pick a name / load a backup"]
    Dash["DashboardRoute<br/>tabs: Today · Calendar · Explore · Profile"]
    Challenge["ChallengeRoute(id)"]
    Edit["EditChallengeRoute(id)"]
    Create["CreateChallengeRoute"]
    User["UserRoute(id)"]
    Stats["TimeStatsRoute(challengeId?)"]
    Share["ShareRoute(pid, date, journey)"]
    Tl["TimelapseRoute(pid, timelapseId?)"]
    WL["WorkLapseRoute(id)"]
    Focus["FocusRoute(pid, taskId, date)"]
    Settings["SettingsRoute"]
    Support["SupportRoute"]
    Contact["ContactRoute"]
    Admin["AdminRoute (ADMIN only)"]

    Welcome -->|profile created| Dash
    Dash --> Challenge
    Dash --> Create
    Dash --> User
    Dash --> Stats
    Dash --> Share
    Dash --> Settings
    Dash --> Support
    Dash --> Admin
    Create -->|created, popUpTo Dashboard| Challenge
    Challenge --> Edit
    Challenge --> User
    Challenge --> Stats
    Challenge --> Share
    Challenge --> Tl
    Challenge --> WL
    User --> Challenge
    Stats --> Stats
    Settings --> Support
    Settings --> Contact
    Settings --> Admin
    AnyTimed(("any timed task<br/>LocalFocusLauncher")) --> Focus
    Bubble(("RecordingBubble<br/>above all screens")) --> WL
```

Details in `App.kt`:

- When the logged-in user changes (profile created, all data deleted), the back stack is replaced completely (`resetTo`).
- A shared link (web: `#/challenge/<id>`, apps: `challengor://…` through `AppLinks`) opens the challenge as soon as a profile exists.
- `goBack()` never removes the last screen (a double tap on "back" would otherwise show an empty screen).
- `LocalFocusLauncher` (CompositionLocal) lets any component open focus mode without passing callbacks down.
- The dashboard tabs are **not** routes of their own but `DashboardSection` entries inside `DashboardScreen`.
- `LandingRoute`, `LoginRoute` and `RegisterRoute` exist in `Routes.kt` but are not in the NavHost yet (accounts come with the server).
- **Dashboard view**: the one-page "Overview" main view (`ui/screens/overview/OverviewScreen.kt`) that desktop and web
  users pick in Settings → Appearance → "Main view". `resolveHomeLayout()` (`overview/HomeLayout.kt`) decides when
  `DashboardScreen` shows it instead of the tabs; see [9. Pages](09-pages.md#dashboard-view-overviewscreen).

## 5.2 Screens ↔ ViewModels ↔ repositories

| Screen (`ui/screens/...`) | ViewModel | mainly uses |
|---|---|---|
| `WelcomeScreen` | – (lambdas from `App.kt`) | `auth`, `importBackup` |
| `dashboard/DashboardScreen` | hosts the tabs; creates `TodayViewModel`, `ProfileViewModel` | – |
| ↳ Today tab: `today/TodayScreen` | `TodayViewModel` | `challenges`, `diary`, `gamification` |
| ↳ Tracker: `today/tracker/TrackerScreen` (inside the calendar) | `TrackerViewModel` | `challenges` (timer, time entries) |
| ↳ Calendar tab: `calendar/CalendarScreen` | `CalendarViewModel` | `calendar`, `challenges` |
| ↳ Explore tab: `explore/ExploreHub`, `ExploreScreen`, `people/PeopleScreen` | `ExploreViewModel`, `PeopleViewModel` | `Queries.kt` |
| ↳ Profile tab: `profile/ProfileScreen` | `ProfileViewModel` | `profilePictures`, `Gamification.kt` |
| ↳ Explore segment "Mine": `mychallenges/MyChallengesScreen` | `MyChallengesViewModel` | `Queries.kt` |
| `challenge/ChallengeDetailScreen` | `ChallengeDetailViewModel` | `challenges`, `diary`, `timelapses`, `workLapses`, `transfer` |
| `create/CreateChallengeScreen` | `CreateChallengeViewModel` | `domain/ChallengeDraft`, `challenges.create/update` |
| `focus/FocusScreen` | `FocusViewModel` | `challenges` (timer), `FocusController` |
| `timelapse/TimelapseEditorScreen` | `TimelapseEditorViewModel` | `timelapses` |
| `worklapse/WorkLapseScreen` | `WorkLapseViewModel` | `workLapses` |
| `stats/TimeStatsScreen` | `TimeStatsViewModel` | `domain/TimeStats`, `domain/Earnings` |
| `ui/share/ShareScreen` | `ShareViewModel` | `ShareCardData`, `JourneyCardData` |
| `settings/SettingsScreen` | `ProfileViewModel` + `SettingsActions` | `auth`, `preferences`, `transfer`, `clockify` |
| `support/SupportScreen` | `SupportViewModel` | `entitlements` |
| `admin/AdminBoardScreen` | `AdminViewModel` | `store` |
| `contact/ContactScreen` | – | `LegalTexts.kt` (Impressum, privacy policy) |

Which container properties each ViewModel really uses is generated: [generated/pages.md](generated/pages.md#viewmodels).

## 5.3 The UI state pattern

```mermaid
classDiagram
    direction LR
    class ViewModel {
        <<androidx.lifecycle>>
        viewModelScope
    }
    class TodayViewModel {
        -container: AppContainer
        +userId: String
        -selectedDate: MutableStateFlow~LocalDate~
        +uiState: StateFlow~TodayUiState~
        +setDone(pid, taskId, date, done)
        +logAmount(pid, taskId, date, amount)
        +setNote(pid, date, text)
        +addPhoto(pid, date, bytes)
        +shiftDays(n)
        +earnFreeze()
    }
    class TodayUiState {
        today: LocalDate
        selectedDate: LocalDate
        active: List~DayChecklist~
        upcoming: List~DayChecklist~
        personal: DayChecklist?
        streak: StreakInfo
    }
    class DayChecklist {
        challenge: Challenge
        participation: Participation
        progress: ChallengeProgress
        date: LocalDate
        tasks: List~DayTask~
        editable: Boolean
        note: String
        photos: List~ProgressPhoto~
    }
    class DayTask {
        task: TaskTemplate
        done: Boolean
        amount: Int?
        entries: List~TimeEntry~
        runningSince: Long?
        catchUp: Int
        +isComplete: Boolean
    }
    ViewModel <|-- TodayViewModel
    TodayViewModel --> TodayUiState
    TodayUiState *-- DayChecklist
    DayChecklist *-- DayTask
```

Practically every ViewModel looks like this (`ui/ViewModels.kt`):

```kotlin
class XyzViewModel(private val container: AppContainer, private val userId: String) : ViewModel() {
    // 1. UI state = a pure function of LocalState (+ local input such as a search text)
    val uiState = uiStateOf(container.store) { state -> state.xyzUiState(userId, container.clock.today()) }

    // 2. Actions delegate to repositories
    fun doSomething(id: String) = container.challenges.something(id)
}
```

- `uiStateOf(store) { build }` maps the store flow on `Dispatchers.Default` → `stateIn(viewModelScope)`.
- For tabs that stay alive in the background, pass `started = WhileShown` (only computes while visible).
- The `build` function is usually an **extension function on `LocalState`** (e.g. `LocalState.todayUiState(...)`)
  and is tested directly (`TodayStateTest`, `TrackerStateTest`, `CalendarStateTest`, …).
- Screens get their ViewModel with `viewModel { XyzViewModel(container, ...) }` from `App.kt` and read
  `uiState.collectAsStateWithLifecycle()`.
- `LocalAppContainer` (CompositionLocal) gives deeply nested components access to the container.

## 5.4 Theme and components

| File | Content |
|---|---|
| `ui/theme/Color.kt` | Colours: `#C5CDB6` sage · `#1F2C13` forest green · `#000702` near black · `#A94802` error |
| `ui/theme/Theme.kt` | `ChallengorTheme(theme, custom)` – provides `LocalThemeSpec`; `OnCard` (card colours), `logoPainter()` |
| `ui/theme/ThemeSpecs.kt` | One `ThemeSpec` per `AppTheme`: page and card colours, shadows, `isLight`, background. `schemeOf()` builds a colour scheme from surface, text and accent; `readableOn()` picks readable text colours (at least 4.5:1, see `ThemeSpecsTest`) |
| `ui/theme/ThemeBackdrop.kt` | Background behind all screens (in `App.kt` behind the `NavHost`): rainbow gradient (animated) or photo (ocean) with a translucent layer in the page colour. The calendar calls `PlainBackdrop()`: only the page colour there. With themes that have a background, `colorScheme.background` is transparent, `surface` stays opaque |
| `ui/theme/Neumorphic.kt` | Neumorphic shadow modifiers (colours from the `ThemeSpec`) |
| `ui/screens/settings/ThemeSetting.kt` | Theme picker as a dropdown; with "Individualised", colour rows (page, cards, accent, text) with `ColorPickerSheet` |
| `ui/components/` | Reusable building blocks: `MainButton`, `MainTextInput`, `ChallengeCard`, `DayStrip`, `Progress`, `RepeatPicker`, `TopBars`, `TimedTask`, … |
| `ui/components/diary/` | Diary, photos, timelapse player, journey mosaic |
| `ui/components/gamification/` | Streak display, badges, badge celebration |
| `ui/utils/WindowSize.kt` | Wide screens → navigation rail instead of bottom bar |
| `ui/utils/Formatting.kt` | Formatting of dates, durations, numbers, money |

**Themes:** 7 – Mid (internally `DARK`), Light, Dark (internally `UNDERGROUND`, formerly "Shadowy underground"), Black,
Rainbow fade, Ocean, Individualised (`AppTheme`, stored by name – never rename an entry, only change the display names
in `ThemeSpecs.kt`; a removed name falls back to DARK ("Mid"), also in backups, which is why `BackupFile.theme` is
text). The own colours of "Individualised" are stored as `CustomThemeColors` in `AppPreferences` and in the backup
(`BackupFile.customTheme`, optional). Whether the page is light (`isLightPage`) controls the status bar, app icon and
logo on all platforms.

**Background images** (`composeResources/drawable/theme_*.jpg`): `theme_ocean.jpg` – a crop of "Drone view of ocean
waves (Unsplash).jpg" (Wikimedia Commons, CC0, cropped without beach, slightly tinted blue).
