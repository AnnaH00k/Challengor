# 4. Abläufe (Sequenzdiagramme)

## 4.1 App-Start (Android)

```mermaid
sequenceDiagram
    autonumber
    participant OS as Android
    participant MA as MainActivity
    participant AC as AppContainer.shared
    participant LS as LocalStore
    participant App as App() (Compose)
    participant Nav as NavHost

    OS->>MA: onCreate()
    MA->>MA: initAppContext, FileKit.init, applySystemBars
    opt Debug-Build mit Demo-Extras
        MA->>MA: DemoLauncher.applyNow / prepare (Demo-Daten)
    end
    MA->>App: setContent { App() }
    App->>AC: erster Zugriff (lazy)
    AC->>LS: LocalStore(settings, LegacyMigration, ...)
    LS->>LS: initialState(): laden / migrieren / neu
    AC->>AC: seedSamples(), forgetMissingFiles() im Hintergrund
    AC->>AC: startBackgroundWork(): saveInBackground, notifications.start, entitlements.start
    App->>App: AdsStartup() (Consent, Ads-SDK)
    App->>AC: auth.currentUser (Flow)
    alt Profil vorhanden
        App->>Nav: startDestination = DashboardRoute
    else erster Start
        App->>Nav: startDestination = WelcomeRoute
    end
    OS->>MA: onResume()
    MA->>AC: notifications.refresh()
```

Auf iOS ruft `iOSApp.init` zuerst `setUpIosApp(...)` (Benachrichtigungs-Delegate, Live Activities) und `setUpAds(...)` auf.
Danach zeigt `ContentView` `MainViewController()`. Dieser rendert dasselbe `App()`.

## 4.2 Task abhaken (der typische Schreibpfad)

```mermaid
sequenceDiagram
    autonumber
    actor U as Nutzer
    participant TS as TodayScreen
    participant VM as TodayViewModel
    participant CR as ChallengeRepository
    participant D as domain.canEditDay
    participant LS as LocalStore
    participant W as Hintergrund-Schreiber
    participant NC as NotificationCenter

    U->>TS: Checkbox antippen
    TS->>VM: setDone(pid, taskId, date, true)
    VM->>CR: setTaskDone(...)
    CR->>D: canEditDay(participation, date, today)?
    alt Tag nicht bearbeitbar (Zukunft, vorbei, verlassen)
        CR-->>VM: false
    else ok
        CR->>LS: update { completions = ... + TaskCompletion(done=true) }
        LS-->>W: Signal (conflated)
        W->>W: JSON kodieren und in Settings schreiben
        LS-->>VM: state-Flow emittiert
        VM->>VM: todayUiState(...) auf Dispatchers.Default neu bauen
        VM-->>TS: uiState aktualisiert → Recomposition
        LS-->>NC: state-Flow (debounce 500 ms) → plan() → scheduler.sync()
    end
```

**Merke**: Es gibt keinen Rückkanal „Repository → UI“. Die UI aktualisiert sich, weil der `StateFlow` des Stores einen
neuen Zustand ausgibt.

## 4.3 Timer (Zeit-Tracking)

```mermaid
stateDiagram-v2
    state "Kein Timer" as Idle
    state "Läuft für eine Task" as Task
    state "Läuft ohne Challenge" as Free
    [*] --> Idle
    Idle --> Task: startTimer(pid, taskId, date)
    Idle --> Free: startUnassignedTimer(userId, text)
    Task --> Task: startTimer(andere Task) – alter wird gespeichert
    Free --> Task: startTimer(...)
    Task --> Idle: stopTimer(userId) erzeugt TimeEntry
    Free --> Idle: stopTimer(userId) erzeugt TimeEntry ohne Task
```

Pro Nutzer gibt es höchstens **einen** `RunningTimer` (`LocalState.runningTimers`). Manuelle Einträge:
`addManualEntry` / `addManualMinutes`; bearbeiten/löschen: `updateTimeEntry` / `deleteTimeEntry`.

Bei Tasks mit `timed = true` ist die geloggte Menge = Summe der `TimeEntry.durationMillis` des Tages (in Minuten).

## 4.4 Benachrichtigungen planen (Android)

```mermaid
sequenceDiagram
    autonumber
    participant LS as LocalStore.state
    participant P as AppPreferences.notifications
    participant NC as NotificationCenter
    participant NP as NotificationPlanner (rein)
    participant AS as AndroidNotificationScheduler
    participant AM as AlarmManager
    participant AR as NotificationAlarmReceiver
    participant ACR as NotificationActionReceiver

    LS-->>NC: Änderung
    P-->>NC: Änderung
    NC->>NC: combine + debounce(500ms)
    NC->>NP: plan(state, settings, now, zone, daysAhead=2)
    NP-->>NC: List<PlannedNotification>
    NC->>AS: sync(plan) (nur wenn geändert)
    AS->>AM: alte Alarme abbrechen, neue setAndAllowWhileIdle()
    Note over AM: ...zur geplanten Zeit...
    AM->>AR: onReceive(slot)
    AR->>NC: current(slot) – aktueller Inhalt (offene Tasks)
    AR->>AR: Notification anzeigen
    AR->>NC: syncNow()
    Note over ACR: Nutzer tippt "Erledigt" / "Timer"
    ACR->>NC: handle(MarkTaskDone | ToggleTimer)
    NC->>NC: challenges.setTaskDone / logAmount / startTimer / stopTimer
    ACR->>NC: current(slot) → aktualisieren oder entfernen, syncNow()
```

Arten (`NotificationKind` in `NotificationPlanner.kt`): Morgen-Übersicht, Countdown bis Tagesende,
Erinnerungen pro Challenge (`ReminderSettings`), Kalender-Termine (`reminderMinutes`).
`NotificationRescheduleReceiver` plant nach Neustart, Update und Zeitzonenwechsel neu.

## 4.5 Backup importieren

```mermaid
sequenceDiagram
    autonumber
    actor U as Nutzer
    participant S as SettingsScreen / WelcomeScreen
    participant AC as AppContainer
    participant TR as TransferRepository
    participant IV as ImportValidation (sanitizeBackupState)
    participant LS as LocalStore

    U->>S: Datei wählen (FileKit)
    S->>AC: importBackup(text)
    AC->>TR: importBackup(text)
    TR->>TR: Größe prüfen, Header lesen (format, version)
    alt Challenge-Datei / ungültig / zu neu
        TR-->>S: WrongKind / Invalid / TooNew
    else Backup ok
        TR->>TR: JSON → BackupFile
        TR->>IV: jeden Eintrag prüfen + bereinigen
        IV-->>TR: bereinigter State + übersprungene Einträge
        TR->>TR: LocalStore.migrate(...) + withoutPersonalChallenges
        TR->>LS: update { restored }
        TR->>TR: preferences.setTheme(backup.theme)
        TR-->>AC: Restored(skipped)
        AC->>AC: laufende Work-Timelapse stoppen, forgetMissingFiles()
    end
```

Export: `TransferRepository.exportBackup()` → JSON-Text → `rememberFileSender()` (plattformspezifisch).
Einzelne Challenges: `exportChallenge` / `importChallenge` (Format `ChallengeFile`).

## 4.6 Work-Timelapse aufnehmen (Android)

```mermaid
sequenceDiagram
    autonumber
    actor U as Nutzer
    participant St as WorkLapseStarter (UI)
    participant WR as WorkLapseRepository
    participant Rec as WorkLapseRecorder (android actual)
    participant Svc as WorkLapseService (Foreground, CameraX)
    participant Cap as WorkLapseCapture (common)
    participant Sto as WorkLapseStorage
    participant Bub as RecordingBubble

    U->>St: Aufnahme starten (Timer einer timed Task)
    St->>WR: create(pid, taskId, date, camera) → WorkTimelapse
    St->>Rec: start(id, camera)
    Rec->>Cap: start(id, camera)
    Rec->>Svc: startForegroundService
    loop für jedes Kamerabild
        Svc->>Cap: frameDue()?
        alt fällig
            Svc->>Cap: saveFrame(jpeg)
            Cap->>Sto: writeFrame(...), bei zu vielen Frames halbieren
            Cap->>WR: saveProgress(...) ab und zu
        end
    end
    Cap-->>Bub: state (Aufnahmezeit, Frames)
    U->>Bub: Stop
    Bub->>Rec: stop() → id
    Rec->>Cap: stop(), danach WR.finish(...)
    Bub->>Bub: navigate(WorkLapseRoute(id))
    Note over WR: Video wird beim Öffnen/Teilen über VideoEncoder erzeugt (exportVideo)
```

Wird die App während der Aufnahme beendet, bleibt `finished = false`. Beim nächsten Start bietet `WorkLapseLeftovers` an,
die Aufnahme fertigzustellen (`WorkLapseRepository.leftovers` / `finishLeftover`).

## 4.7 Fortschritt berechnen (reine Domäne)

```mermaid
flowchart LR
    S["LocalState"] --> Q["progressOf(participation, today)<br/>(Queries.kt)"]
    Q --> PC["ProgressCalculator.calculate(...)<br/>domain/Progress.kt"]
    PC --> R["Recurrence: isDueOn, occurrencesOf<br/>domain/Recurrence.kt"]
    PC --> SCH["Schedule: tasksForDay, trackedWindow<br/>domain/Schedule.kt"]
    PC --> CU["CatchUpPlanner<br/>domain/CatchUp.kt"]
    PC --> OUT["ChallengeProgress<br/>(DayProgress pro Tag, GoalProgress, Status)"]
    OUT --> ST["StreakCalculator<br/>domain/Streaks.kt"]
    OUT --> BA["BadgeCalculator<br/>domain/Badges.kt"]
```

Alle Funktionen in `domain/` bekommen `today` als Parameter und haben keine Seiteneffekte. Wenn du Regeln änderst
(was zählt als „geschafft“, wie Streaks zählen …), änderst du genau dort und testest in `shared/src/commonTest/.../domain/`.
