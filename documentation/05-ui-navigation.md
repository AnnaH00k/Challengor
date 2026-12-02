# 5. UI & Navigation

## 5.1 Navigationsgraph

Alle Ziele sind typsichere `@Serializable`-Routes in `ui/navigation/Routes.kt`. Der Graph steht in `App.kt` (`NavHost { composable<...> }`).

```mermaid
flowchart TB
    Welcome["WelcomeRoute<br/>Name wählen / Backup laden"]
    Dash["DashboardRoute<br/>Tabs: Today · Calendar · Explore · Profile"]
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
    Admin["AdminRoute (nur ADMIN)"]

    Welcome -->|Profil erstellt| Dash
    Dash --> Challenge
    Dash --> Create
    Dash --> User
    Dash --> Stats
    Dash --> Share
    Dash --> Settings
    Dash --> Support
    Dash --> Admin
    Create -->|erstellt, popUpTo Dashboard| Challenge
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
    AnyTimed(("jede timed Task<br/>LocalFocusLauncher")) --> Focus
    Bubble(("RecordingBubble<br/>über allen Screens")) --> WL
```

Besonderheiten in `App.kt`:

- Ändert sich der eingeloggte Nutzer (Profil erstellt, alle Daten gelöscht), wird der Backstack komplett ersetzt (`resetTo`).
- Ein geteilter Link (Web: `#/challenge/<id>`, Apps: `challengor://…` über `AppLinks`) öffnet die Challenge, sobald ein Profil existiert.
- `goBack()` entfernt nie den letzten Screen (Doppeltipp auf „Zurück“ würde sonst einen leeren Screen zeigen).
- `LocalFocusLauncher` (CompositionLocal) lässt jede Komponente den Fokusmodus öffnen, ohne Callbacks durchzureichen.
- Die Dashboard-Tabs sind **keine** eigenen Routes, sondern `DashboardSection` innerhalb von `DashboardScreen`.

## 5.2 Screens ↔ ViewModels ↔ Repositories

| Screen (`ui/screens/...`) | ViewModel | nutzt vor allem |
|---|---|---|
| `WelcomeScreen` | – (Lambdas aus `App.kt`) | `auth`, `importBackup` |
| `dashboard/DashboardScreen` | hostet Tabs | – |
| ↳ Tab Today: `today/TodayScreen` | `TodayViewModel` | `challenges`, `diary`, `gamification` |
| ↳ Tracker: `today/tracker/TrackerScreen` | `TrackerViewModel` | `challenges` (Timer, TimeEntries) |
| ↳ Tab Calendar: `calendar/CalendarScreen` | `CalendarViewModel` | `calendar` |
| ↳ Tab Explore: `explore/ExploreHub`, `ExploreScreen`, `people/PeopleScreen` | `ExploreViewModel`, `PeopleViewModel` | `Queries.kt` |
| ↳ Tab Profile: `profile/ProfileScreen` | `ProfileViewModel` | `profilePictures`, `Gamification.kt` |
| ↳ Explore-Segment „Mine“: `mychallenges/MyChallengesScreen` | `MyChallengesViewModel` | `Queries.kt` |
| `challenge/ChallengeDetailScreen` | `ChallengeDetailViewModel` | `challenges`, `diary`, `timelapses`, `workLapses`, `transfer` |
| `create/CreateChallengeScreen` | `CreateChallengeViewModel` | `domain/ChallengeDraft`, `challenges.create/update` |
| `focus/FocusScreen` | `FocusViewModel` | `challenges` (Timer), `FocusController` |
| `timelapse/TimelapseEditorScreen` | `TimelapseEditorViewModel` | `timelapses` |
| `worklapse/WorkLapseScreen` | `WorkLapseViewModel` | `workLapses` |
| `stats/TimeStatsScreen` | `TimeStatsViewModel` | `domain/TimeStats` |
| `ui/share/ShareScreen` | `ShareViewModel` | `ShareCardData`, `JourneyCardData` |
| `settings/SettingsScreen` | `ProfileViewModel` + `SettingsActions` | `auth`, `preferences`, `transfer` |
| `support/SupportScreen` | `SupportViewModel` | `entitlements` |
| `admin/AdminBoardScreen` | `AdminViewModel` | `store` |
| `contact/ContactScreen` | – | `LegalTexts.kt` (Impressum, Datenschutz) |

## 5.3 Das UI-State-Muster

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

So sieht praktisch jedes ViewModel aus (`ui/ViewModels.kt`):

```kotlin
class XyzViewModel(private val container: AppContainer, private val userId: String) : ViewModel() {
    // 1. UI-State = reine Funktion von LocalState (+ ggf. lokale Eingaben wie Suchtext)
    val uiState = uiStateOf(container.store) { state -> state.xyzUiState(userId, container.clock.today()) }

    // 2. Aktionen delegieren an Repositories
    fun doSomething(id: String) = container.challenges.something(id)
}
```

- `uiStateOf(store) { build }` mappt den Store-Flow auf `Dispatchers.Default` → `stateIn(viewModelScope)`.
- Für Tabs, die im Hintergrund lebendig bleiben, `started = WhileShown` übergeben (rechnet nur, wenn sichtbar).
- Die `build`-Funktion ist meist eine **Erweiterungsfunktion auf `LocalState`** (z. B. `LocalState.todayUiState(...)`)
  und wird direkt getestet (`TodayStateTest`, `TrackerStateTest`, `CalendarStateTest`, …).
- Screens bekommen das ViewModel per `viewModel { XyzViewModel(container, ...) }` aus `App.kt` und lesen
  `uiState.collectAsStateWithLifecycle()`.
- `LocalAppContainer` (CompositionLocal) gibt tief verschachtelten Komponenten Zugriff auf den Container.

## 5.4 Theme & Komponenten

| Datei | Inhalt |
|---|---|
| `ui/theme/Color.kt` | Farben: `#C5CDB6` Salbei · `#1F2C13` Waldgrün · `#000702` Fast-Schwarz · `#A94802` Fehler |
| `ui/theme/Theme.kt` | `ChallengorTheme(theme, custom)` – stellt `LocalThemeSpec` bereit; `OnCard` (Kartenfarben), `logoPainter()` |
| `ui/theme/ThemeSpecs.kt` | Pro `AppTheme` eine `ThemeSpec`: Seiten- und Kartenfarben, Schatten, `isLight`, Hintergrund. `schemeOf()` baut ein ColorScheme aus Fläche, Text und Akzent; `readableOn()` wählt lesbare Textfarben (mind. 4,5:1, siehe `ThemeSpecsTest`) |
| `ui/theme/ThemeBackdrop.kt` | Hintergrund hinter allen Screens (in `App.kt` hinter dem `NavHost`): Regenbogen-Verlauf (animiert) oder Foto (Ozean, Papier) mit halbtransparenter Schicht in der Seitenfarbe. Der Kalender ruft `PlainBackdrop()` auf: dort statt Regenbogen und Ozean nur die Seitenfarbe. Bei Themes mit Hintergrund ist `colorScheme.background` transparent, `surface` bleibt deckend |
| `ui/theme/Neumorphic.kt` | Neumorphe Schatten-Modifier (Farben aus der `ThemeSpec`) |
| `ui/screens/settings/ThemeSetting.kt` | Theme-Auswahl als Dropdown; beim Theme „Individualised" drei Farbzeilen (Seite, Karten, Akzent) mit `ColorPickerSheet` |
| `ui/components/` | Wiederverwendbare Bausteine: `MainButton`, `MainTextInput`, `ChallengeCard`, `DayStrip`, `Progress`, `RepeatPicker`, `TopBars`, `TimedTask`, … |
| `ui/components/diary/` | Tagebuch, Fotos, Timelapse-Player, Journey-Mosaik |
| `ui/components/gamification/` | Streak-Anzeige, Badges, Badge-Feier |
| `ui/utils/WindowSize.kt` | Breite Screens → NavigationRail statt BottomBar |
| `ui/utils/Formatting.kt` | Datum, Dauer, Zahlen formatieren |

**Themes:** 7 Stück – Mid (intern `DARK`), Light, Dark (intern `UNDERGROUND`, früher „Shadowy underground"), Black, Rainbow fade, Ocean, Individualised (`AppTheme`, nach Namen gespeichert – nie umbenennen, nur die Anzeigenamen in `ThemeSpecs.kt` ändern; ein entfernter Name fällt auf DARK („Mid") zurück, auch im Backup, wo `BackupFile.theme` darum Text ist). Die eigenen Farben von „Individualised" liegen als `CustomThemeColors` in `AppPreferences` und im Backup (`BackupFile.customTheme`, optional). Ob die Seite hell ist (`isLightPage`), steuert Statusleiste, App-Icon und Logo auf allen Plattformen.

**Hintergrundbilder** (`composeResources/drawable/theme_*.jpg`): `theme_ocean.jpg` – Ausschnitt aus „Drone view of ocean waves (Unsplash).jpg" (Wikimedia Commons, CC0, ohne Strand zugeschnitten, leicht blau getönt).
