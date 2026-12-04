# 4. Flows (sequence diagrams)

## 4.1 App start (Android)

```mermaid
sequenceDiagram
    autonumber
    participant OS as Android
    participant CA as ChallengorApp
    participant MA as MainActivity
    participant AC as AppContainer
    participant LS as LocalStore
    participant App as App() (Compose)
    participant Nav as NavHost

    OS->>CA: onCreate()
    CA->>AC: startLoading() – store client on main, container on Dispatchers.Default
    AC->>LS: LocalStore(settings, LegacyMigration, ...)
    LS->>LS: initialState(): load / migrate / fresh
    AC->>AC: seedSamples(), forgetMissingFiles() in the background
    AC->>AC: startBackgroundWork(): saveInBackground, notifications.start, entitlements.start
    OS->>MA: onCreate()
    MA->>MA: initAppContext, FileKit.init, applySystemBars
    opt debug build with demo extras
        MA->>MA: DemoLauncher.applyNow / prepare (demo data)
    end
    MA->>App: setContent { App() }
    App->>AC: awaitShared() – empty screen until the container is built
    App->>App: AdsStartup() (consent, ads SDK)
    App->>AC: auth.currentUser (flow)
    Note over AC: init: profile exists but tutorialSeen is false → markTutorialSeen() (updated installs)
    App->>App: startRoute(hasUser, preferences.tutorialSeen)
    alt profile exists
        App->>Nav: startDestination = DashboardRoute
    else first start (intro not seen)
        App->>Nav: startDestination = IntroRoute
        Nav->>Nav: LogoSplash, then 4 tutorial pages
        Nav->>AC: Let's go / Skip → preferences.markTutorialSeen()
        Nav->>Nav: navigate to WelcomeRoute (intro popped)
    else no profile, intro seen (e.g. after deleting all data)
        App->>Nav: startDestination = WelcomeRoute
    end
    OS->>MA: onResume()
    MA->>AC: notifications.refresh()
```

`tutorialSeen` is a device setting in `AppPreferences` (key `tutorial_seen`), not part of `LocalState`. Settings →
"How Challengor works" opens `IntroRoute(replay = true)`, which goes back to Settings when done.

On iOS, `iOSApp.init` first calls `setUpIosApp(...)` (notification delegate, Live Activities, `startLoading`) and
`setUpAds(...)`. Then `ContentView` shows `MainViewController()`, which renders the same `App()`.
Desktop (`jvmMain/main.kt`) and web (`webMain/main.kt`) call `App()` directly; it loads the container itself.

## 4.2 Ticking off a task (the typical write path)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant TS as TodayScreen
    participant VM as TodayViewModel
    participant CR as ChallengeRepository
    participant D as domain.canEditDay
    participant LS as LocalStore
    participant W as background writer
    participant NC as NotificationCenter

    U->>TS: tap the checkbox
    TS->>VM: setDone(pid, taskId, date, true)
    VM->>CR: setTaskDone(...)
    CR->>D: canEditDay(participation, date, today)?
    alt day not editable (future, over, left)
        CR-->>VM: false
    else ok
        CR->>LS: update { completions = ... + TaskCompletion(done=true) }
        LS-->>W: signal (conflated)
        W->>W: encode JSON and write it to Settings
        LS-->>VM: state flow emits
        VM->>VM: rebuild todayUiState(...) on Dispatchers.Default
        VM-->>TS: uiState updated → recomposition
        LS-->>NC: state flow (debounce 500 ms) → plan() → scheduler.sync()
    end
```

**Remember**: there is no back channel "repository → UI". The UI updates because the store's `StateFlow` emits a new
state.

## 4.3 Timer (time tracking)

```mermaid
stateDiagram-v2
    state "No timer" as Idle
    state "Running for a task" as Task
    state "Running without a challenge" as Free
    [*] --> Idle
    Idle --> Task: startTimer(pid, taskId, date)
    Idle --> Free: startUnassignedTimer(userId, text)
    Task --> Task: startTimer(other task) – the old one is saved
    Free --> Task: startTimer(...)
    Task --> Idle: stopTimer(userId) creates a TimeEntry
    Free --> Idle: stopTimer(userId) creates a TimeEntry without a task
```

There is at most **one** `RunningTimer` per user (`LocalState.runningTimers`). Manual entries:
`addManualEntry` / `addManualMinutes` (the latter as `untimed`, no time of day); edit/delete: `updateTimeEntry` /
`deleteTimeEntry`. In the calendar, tracked time can be dragged to a new time (`domain/CalendarDrag.kt`).

For tasks with `timed = true` the logged amount is the sum of the day's `TimeEntry.durationMillis` (in minutes),
plus time from linked tasks and counted sources (see [3.1](03-data-model.md#31-class-diagram-core-challenges-participation-tasks)).

## 4.4 Scheduling notifications (Android)

```mermaid
sequenceDiagram
    autonumber
    participant LS as LocalStore.state
    participant P as AppPreferences.notifications
    participant NC as NotificationCenter
    participant NP as NotificationPlanner (pure)
    participant AS as AndroidNotificationScheduler
    participant AM as AlarmManager
    participant AR as NotificationAlarmReceiver
    participant ACR as NotificationActionReceiver

    LS-->>NC: change
    P-->>NC: change
    NC->>NC: combine + debounce(500ms)
    NC->>NP: plan(state, settings, now, zone, daysAhead=2)
    NP-->>NC: List<PlannedNotification>
    NC->>AS: sync(plan) (only if changed)
    AS->>AM: cancel old alarms, setAndAllowWhileIdle() new ones
    Note over AM: ...at the planned time...
    AM->>AR: onReceive(slot)
    AR->>NC: current(slot) – current content (open tasks)
    AR->>AR: show the notification
    AR->>NC: syncNow()
    Note over ACR: user taps "Done" / "Timer"
    ACR->>NC: handle(MarkTaskDone | ToggleTimer)
    NC->>NC: challenges.setTaskDone / logAmount / startTimer / stopTimer
    ACR->>NC: current(slot) → update or remove, syncNow()
```

Kinds (`NotificationKind` in `NotificationPlanner.kt`): morning overview, countdown to the end of the day,
reminders per challenge (`ReminderSettings`), calendar events (`reminderMinutes`).
`NotificationRescheduleReceiver` re-plans after a reboot, an app update and a time zone change.

## 4.5 Importing a backup

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant S as SettingsScreen / WelcomeScreen
    participant AC as AppContainer
    participant TR as TransferRepository
    participant IV as ImportValidation (sanitizeBackupState)
    participant LS as LocalStore

    U->>S: pick a file (FileKit)
    S->>AC: importBackup(text)
    AC->>TR: importBackup(text)
    TR->>TR: check the size, read the header (format, version)
    alt challenge file / invalid / too new
        TR-->>S: WrongKind / Invalid / TooNew
    else backup ok
        TR->>TR: JSON → BackupFile
        TR->>IV: check and clean every entry
        IV-->>TR: cleaned state + skipped entries
        TR->>TR: LocalStore.migrate(...) + withoutPersonalChallenges
        TR->>LS: update { restored }
        TR->>TR: preferences.setTheme(backup.theme)
        TR-->>AC: Restored(skipped)
        AC->>AC: stop a running work timelapse, forgetMissingFiles()
    end
```

Export: `TransferRepository.exportBackup()` → JSON text → `rememberFileSender()` (platform specific).
Single challenges: `exportChallenge` / `importChallenge` (format `ChallengeFile`).

## 4.6 Recording a work timelapse (Android)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant St as WorkLapseStarter (UI)
    participant WR as WorkLapseRepository
    participant Rec as WorkLapseRecorder (android actual)
    participant Cam as WorkLapseCamera (CameraX, foreground only)
    participant Cap as WorkLapseCapture (common)
    participant Sto as WorkLapseStorage
    participant Bub as RecordingBubble

    U->>St: start recording (timer of a timed task)
    St->>WR: create(pid, taskId, date, camera) → WorkTimelapse
    St->>Rec: start(id, camera)
    Rec->>Cap: start(id, camera)
    Rec->>Cam: open(context)
    loop for every camera frame
        Cam->>Cap: frameDue()?
        alt due
            Cam->>Cap: saveFrame(jpeg)
            Cap->>Sto: writeFrame(...), halve when there are too many frames
            Cap->>WR: saveProgress(...) now and then
        end
    end
    Cap-->>Bub: state (recording time, frames)
    U->>Bub: stop
    Bub->>Rec: stop() → id
    Rec->>Cap: stop(), then WR.finish(...)
    Bub->>Bub: navigate(WorkLapseRoute(id))
    Note over WR: the video is made on opening/sharing through VideoEncoder (exportVideo)
```

The camera only records while the app is in the foreground (CameraX bound to `ProcessLifecycleOwner`); when the user
leaves the app it pauses and reminds them with a notification, like on iOS. If the app is killed during a recording,
`finished` stays `false`. On the next start `WorkLapseLeftovers` offers to finish the recording
(`WorkLapseRepository.leftovers` / `finishLeftover`).

## 4.7 Computing progress (pure domain)

```mermaid
flowchart LR
    S["LocalState"] --> Q["progressOf(participation, today)<br/>(Queries.kt)"]
    Q --> PC["ProgressCalculator.calculate(...)<br/>domain/Progress.kt"]
    PC --> R["Recurrence: isDueOn, occurrencesOf<br/>domain/Recurrence.kt"]
    PC --> SCH["Schedule: tasksForDay, trackedWindow<br/>domain/Schedule.kt"]
    PC --> CU["CatchUpPlanner<br/>domain/CatchUp.kt"]
    PC --> OUT["ChallengeProgress<br/>(DayProgress per day, GoalProgress, status)"]
    OUT --> ST["StreakCalculator<br/>domain/Streaks.kt"]
    OUT --> BA["BadgeCalculator<br/>domain/Badges.kt"]
```

Amount goals add up over the whole challenge, so a short day can be made up. **Timed tasks** are the exception
while the participant's catch-up is off: each day counts at most its own minutes, so one long day can't finish
the challenge. With a catch-up mode on, extra minutes make up missed days as before.

Every function in `domain/` gets `today` as a parameter and has no side effects. If you change rules (what counts as
"done", how streaks count …), you change them exactly there and test in `shared/src/commonTest/.../domain/`.

## 4.8 Time statistics and earnings

```mermaid
flowchart LR
    E["TimeEntry list<br/>(user, range, filters)"] --> TS["domain/TimeStats.kt<br/>totals per day, challenge, task"]
    E --> B{"Billable filter?"}
    B -->|"Earnings.isBillable(entry, participation)"| EA["domain/Earnings.kt<br/>rateOn(rates, date) × duration"]
    EA --> VM["TimeStatsViewModel<br/>total earned leads the statistics"]
    TS --> VM
    VM --> UI["TimeStatsScreen<br/>(currency from AppPreferences)"]
```
