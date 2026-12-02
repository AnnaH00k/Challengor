# 3. Datenmodell

Alle Modelle liegen in `shared/src/commonMain/kotlin/tech/hookin/challengor/model/`, der Gesamtzustand in
`composeApp/.../data/LocalState.kt`.

## 3.1 Klassendiagramm: Kern (Challenges, Teilnahme, Tasks)

```mermaid
classDiagram
    direction LR
    class Challenge {
        id: String
        creatorId: String
        title: String
        description: String
        topics: List~String~
        visibility: Visibility
        scheduleMode: ScheduleMode
        timing: Timing
        notesEnabled: Boolean
        photosEnabled: Boolean
        personal: Boolean
        trackingOnly: Boolean
        createdAt, updatedAt: Long
        deleted: Boolean
    }
    class Timing {
        <<sealed interface>>
    }
    class Relative {
        durationDays: Int
    }
    class Fixed {
        startDate, endDate: LocalDate
    }
    class Ongoing {
        startDate: LocalDate
    }
    Timing <|-- Relative
    Timing <|-- Fixed
    Timing <|-- Ongoing

    class Visibility {
        <<enum>>
        PUBLIC
        LINK_ONLY
    }
    class ScheduleMode {
        <<enum>>
        DAILY_REPEAT
        DAY_PLAN
    }

    class TaskTemplate {
        id: String
        challengeId: String
        dayIndex: Int? - null = wiederholend
        title: String
        position: Int
        target: Int? - null = Checkbox
        unit: String?
        timed: Boolean
        recurrence: Recurrence?
        activeFrom, activeUntil: LocalDate?
        updatedAt: Long
        deleted: Boolean
    }
    class Recurrence {
        <<sealed interface>>
    }
    class Daily
    class Weekdays {
        days: Set~DayOfWeek~
    }
    class TimesPerWeek {
        n: Int
    }
    class TimesPerMonth {
        n: Int
    }
    class EveryNDays {
        n: Int
        anchor: LocalDate
    }
    Recurrence <|-- Daily
    Recurrence <|-- Weekdays
    Recurrence <|-- TimesPerWeek
    Recurrence <|-- TimesPerMonth
    Recurrence <|-- EveryNDays

    class Participation {
        id: String
        challengeId: String
        userId: String
        startDate, endDate: LocalDate
        joinedAt, updatedAt: Long
        left: Boolean
        catchUp: CatchUpMode
        reminders: ReminderSettings
        colorIndex: Int?
        trackerHidden: Boolean
        hiddenTaskIds: Set~String~
    }
    class CatchUpMode {
        <<enum>>
        OFF
        NEXT_DAY
        NEXT_WEEK
        REST_OF_CHALLENGE
    }
    class ReminderSettings {
        enabled: Boolean
        minutesOfDay: List~Int~
        weekdays: Set~Int~
    }
    class TaskCompletion {
        participationId: String
        taskTemplateId: String
        date: LocalDate
        done: Boolean
        amount: Int?
        updatedAt: Long
        id = pid:taskId:date
    }

    Challenge "1" *-- "1" Timing
    Challenge "1" --> "*" TaskTemplate : challengeId
    TaskTemplate --> "0..1" Recurrence
    Challenge "1" <-- "*" Participation : challengeId
    Participation *-- ReminderSettings
    Participation --> CatchUpMode
    Participation "1" <-- "*" TaskCompletion : participationId
    TaskTemplate "1" <-- "*" TaskCompletion : taskTemplateId
```

**Merke**:

- Eine **Challenge** ist die Vorlage, eine **Participation** ist „ich mache diese Challenge von Datum A bis B“.
  Neu starten (`restart`) = alte Participation `left = true`, neue anlegen.
- `ScheduleMode.DAILY_REPEAT`: alle Tasks haben `dayIndex = null` und wiederholen sich (laut `recurrence`).
  `ScheduleMode.DAY_PLAN`: Tasks mit `dayIndex = 0, 1, 2 …` gehören zu einem Tag; Tasks mit `dayIndex = null` sind die
  „Repeating tasks“ an Plan-Tagen.
- Task-Arten: **Checkbox** (`target == null`), **messbar** (`target` + `unit`, z. B. 1000 words),
  **zeitbasiert** (`timed = true`, `target` in Minuten, Menge = Summe der `TimeEntry`s des Tages).
- `Participation.colorIndex`: `null` = automatische Farbe, `0…11` = Farbe aus der Palette, **negativ** = eigene
  Farbe als ARGB-Wert (z. B. `0xFF3F6C9E`; ein deckender ARGB-Wert ist als `Int` immer negativ).
- Persönliche „Everyday“-Tasks sind eine versteckte Challenge mit `personal = true` und `Timing.Ongoing`
  (läuft bis `ONGOING_END = 9999-12-31`).

## 3.2 Klassendiagramm: Nutzer, Zeit, Tagebuch, Medien, Kalender

```mermaid
classDiagram
    direction LR
    class LocalAccount {
        id, name, email: String
        role: Role
        passwordHash, salt: String
        avatar: ProfileImage?
        imported: Boolean
        +toProfile() UserProfile
    }
    class UserProfile {
        id, name: String
        role: Role
        email: String?
        avatar: ProfileImage?
        +isAdmin: Boolean
    }
    class Role {
        <<enum>>
        USER
        ADMIN
    }
    class ProfileImage {
        id
        localFile: String?
        remoteKey: String?
    }
    LocalAccount ..> UserProfile : toProfile()
    LocalAccount --> Role
    LocalAccount --> ProfileImage

    class TimeEntry {
        id: String
        userId: String
        participationId: String?
        taskTemplateId: String?
        date: LocalDate
        startedAt, durationMillis: Long
        manual: Boolean
        description: String
        deleted: Boolean
        +isAssigned: Boolean
    }
    class RunningTimer {
        userId: String
        participationId: String?
        taskTemplateId: String?
        date: LocalDate
        startedAt: Long
        description: String
    }
    class DayNote {
        participationId; date: LocalDate
        text: String - max 280
        deleted: Boolean
        id = pid:date
    }
    class ProgressPhoto {
        id; participationId; date
        localFile, thumbnailFile: String?
        width, height: Int
        remoteKey: String?
        deleted: Boolean
    }
    class Timelapse {
        id; participationId
        photoIds: List~String~
        fps: Float
        videoFile, videoFormat: String?
        attachedDate: LocalDate?
        deleted: Boolean
    }
    class WorkTimelapse {
        id; participationId; taskId; date
        camera: CameraFacing
        frameCount: Int
        captureIntervalMs, recordedMs: Long
        finished: Boolean
        videoFile, videoFormat: String?
        deleted: Boolean
    }
    class StreakFreeze {
        id
        userId
        earnedOn: LocalDate
    }
    class CalendarEvent {
        id; ownerId; title; notes
        start, end: Instant
        allDay: Boolean
        recurrence: Recurrence?
        link: TaskLink?
        colorIndex, reminderMinutes: Int?
        deleted: Boolean
    }
    class TaskLink {
        participationId
        taskTemplateId
    }

    Timelapse --> "2..2000" ProgressPhoto : photoIds
    CalendarEvent --> "0..1" TaskLink
```

Bezüge über IDs (alle Strings, kein Fremdschlüssel-Zwang):

```mermaid
erDiagram
    LocalAccount ||--o{ Challenge : "creatorId"
    LocalAccount ||--o{ Participation : "userId"
    Challenge ||--o{ TaskTemplate : "challengeId"
    Challenge ||--o{ Participation : "challengeId"
    Participation ||--o{ TaskCompletion : "participationId"
    TaskTemplate ||--o{ TaskCompletion : "taskTemplateId"
    Participation ||--o{ TimeEntry : "participationId (optional)"
    LocalAccount ||--o{ TimeEntry : "userId"
    LocalAccount ||--o| RunningTimer : "userId (max 1)"
    Participation ||--o{ DayNote : "max 1 pro Tag"
    Participation ||--o{ ProgressPhoto : "max 4 pro Tag"
    Participation ||--o{ Timelapse : "participationId"
    Participation ||--o{ WorkTimelapse : "participationId"
    LocalAccount ||--o{ StreakFreeze : "max 2 gleichzeitig"
    LocalAccount ||--o{ CalendarEvent : "ownerId"
    CalendarEvent }o--o| TaskTemplate : "TaskLink"
```

**Profilbilder:** Ein `ProfileImage` zeigt normalerweise auf eine Datei im Fotoordner (`localFile`).
Die Beispiel-Ersteller haben stattdessen ein mitgeliefertes Bild: Ihre `id` beginnt mit
`SampleData.BUNDLED_AVATAR_PREFIX` (`"bundled:"`), dahinter steht der Ressourcenpfad
(z. B. `bundled:files/avatars/hookbook.jpg`). `SampleData.bundledAvatarPath()` erkennt das,
`ProfilePictureRepository.imageOf()` liest dann aus den Ressourcen statt aus dem Fotoordner.

**Tracking-only-Challenges** (`Challenge.trackingOnly`, Logik in `TrackingOnly.kt`): langfristige Projekte nur
für die Zeiterfassung, z. B. aus dem Clockify-Import. Keine tägliche Checkliste: nicht auf Today, nicht in
Moments, zählen nicht für die Streak (`LocalState.hasChecklist`). Ihre Tasks wählt man im Tracker; dort lassen
sich ganze Challenges (`Participation.trackerHidden`) oder einzelne Tasks (`hiddenTaskIds`) ausblenden.

**Clockify-Import** (`ClockifyFiles.kt`, `ClockifyImport.kt`, PDF-Text in `data/pdf/`): liest beliebig viele
Detailed-Report-Exporte als CSV (englisch/deutsch, `,` oder `;`) oder PDF zusammen ein. Jedes Clockify-Projekt
wird eine Tracking-only-Challenge (ID-Präfix `clockify-c-`), jeder Task (ohne Task: jede Beschreibung) ein
Task, jeder Eintrag ein `TimeEntry`. Die IDs werden aus Nutzer und Namen abgeleitet, daher kann man Monat für
Monat importieren: schon importierte Einträge werden übersprungen, nichts Gespeichertes wird ersetzt.
Im PDF steht unter der Beschreibung „Projekt - Task“; es wird am ersten ` - ` in Projekt und Task geteilt.

Ältere Importe hatten diese Zeile als Projektnamen genommen und so pro Projekt und Task eine eigene Challenge
angelegt (z. B. „Uni - OOP2“). Die App fragt beim Start einmal, ob sie diese zusammenführen soll
(`LocalState.clockifyMergeAsked`); in den Einstellungen bleibt dafür ein Button. Beim Zusammenführen
(`withClockifySplitProjectsMerged`) wandert die Zeit in die Challenge des Projekts, als Task; die Einträge
bekommen die IDs, die der Import heute vergibt, damit ein erneuter Import sie als schon vorhanden erkennt.

**Advent:** Challenges mit dem Thema `#advent` bekommen auf ihrer Karte einen Lichterketten-Rahmen
(`ui/components/AdventFrame.kt`); dazu gibt es Schneefall (`Snowfall.kt`). Die Beispiel-Advent-Challenges laufen
vom 1. bis 24. Dezember des nächsten Advents (`SampleData.adventTiming`).

## 3.3 `LocalState` – der gesamte App-Zustand

```mermaid
classDiagram
    class LocalState {
        accounts: List~LocalAccount~
        challenges: List~Challenge~
        tasks: List~TaskTemplate~
        participations: List~Participation~
        completions: List~TaskCompletion~
        timeEntries: List~TimeEntry~
        runningTimers: List~RunningTimer~
        notes: List~DayNote~
        photos: List~ProgressPhoto~
        timelapses: List~Timelapse~
        workTimelapses: List~WorkTimelapse~
        streakFreezes: List~StreakFreeze~
        adFreezesSince: LocalDate?
        calendarEvents: List~CalendarEvent~
        currentUserId: String?
        schemaVersion: Int
        SCHEMA_VERSION = 8
    }
```

Was **nicht** in `LocalState` steht, sondern separat in `Settings` (`AppPreferences.kt`, `FocusPreferences.kt`):
Theme, Benachrichtigungs-Einstellungen, „heute werbefrei“, gesehene Badges, gecachte Käufe, Fokus-Optionen.
Diese sind gerätebezogen und **nicht** Teil von `LocalState` (das Theme kommt aber mit ins Backup, siehe `BackupFile`).

Bild-, Video- und Frame-**Dateien** liegen ebenfalls nicht im JSON, nur ihre Dateinamen (`PhotoStorage`, `WorkLapseStorage`).
Backups enthalten deshalb **keine Fotos**.

### Lesen: `Queries.kt`

Statt Listen in jedem Screen selbst zu filtern, gibt es Erweiterungsfunktionen auf `LocalState`
(`data/Queries.kt`, `Gamification.kt`, `CalendarRepository.kt`, `TimelapseRepository.kt` …), z. B.:

| Funktion | Liefert |
|---|---|
| `challenge(id)` | nicht gelöschte Challenge |
| `tasksOf(challengeId)` | nicht gelöschte Tasks, sortiert |
| `activeParticipation(challengeId, userId)` | laufende Teilnahme |
| `progressOf(participation, today)` | `ChallengeProgress` (über `ProgressCalculator`) |
| `catchUpPlanOf(participation, today)` | Catch-up-Plan |
| `searchChallenges(query, topic, sort)` | Explore-Suche |
| `streakOf(...)`, `badgesOf(...)` | Gamification |
| `runningTimerOf(userId)`, `timeEntriesOfUser(userId)` | Tracker |
| `photosOf(pid, date)`, `noteOf(pid, date)` | Tagebuch |

## 3.4 Persistenz & Migration

```mermaid
stateDiagram-v2
    [*] --> Laden: LocalStore init
    Laden --> AltdatenMigrieren: kein Schlüssel "state_v2"
    AltdatenMigrieren --> Upgrade: LegacyMigration.migrate()
    Laden --> Dekodieren: Schlüssel vorhanden
    Dekodieren --> Upgrade: JSON ok
    Dekodieren --> Kaputt: JSON nicht lesbar
    Kaputt --> Neu: Rohtext unter state_v2_corrupt_ZEIT sichern
    Neu --> Speichern: leerer LocalState(SCHEMA_VERSION)
    Upgrade --> Speichern: LocalStore.migrate(state, today, now)
    Speichern --> [*]
```

`LocalStore.migrate` (in `data/LocalStore.kt`) hebt alte Schemata schrittweise an:

| Version | Änderung |
|---|---|
| < 3 | `adFreezesSince = today` (Freezes kommen ab jetzt aus Werbung) |
| 4, 5 | nichts zu tun – nur neue Felder mit Default-Werten |
| < 6 | `TimeEntry`/`RunningTimer` bekommen `userId`; die persönliche Everyday-Challenge wird entfernt, ihre Zeit bleibt als nicht zugeordnete Einträge erhalten |
| < 7 | `withTrackingOnlyClockify` (`TrackingOnly.kt`): alte Clockify-Importe werden Tracking-only-Challenges (offen ab dem ersten Tag); Projekte ohne Zeit in den letzten 60 Tagen (`TRACKER_INACTIVE_DAYS`) starten im Tracker ausgeschaltet |
| < 8 | `withDescriptionsAsTasks`: Einträge eines Projekts haben außer ihrem Task keine eigene Beschreibung mehr |

JSON-Einstellungen (`AppJson` in `JsonSettingsStore.kt`): `encodeDefaults = true`, `ignoreUnknownKeys = true`.
Dadurch kann **ein neues Feld mit Default-Wert ohne Migration** hinzugefügt werden.

> ⚠️ Felder **umbenennen oder entfernen** zerstört gespeicherte Daten bzw. Backups – dafür immer
> `SCHEMA_VERSION` erhöhen und einen Schritt in `migrate()` schreiben. Siehe [Änderungsleitfaden](07-aenderungsleitfaden.md).

## 3.5 Wichtige Grenzwerte (Konstanten)

| Konstante | Wert | Datei |
|---|---|---|
| `MAX_CHALLENGE_DAYS` | 366 | `domain/Schedule.kt` |
| `MAX_NOTE_LENGTH` | 280 | `model/DayNote.kt` |
| `MAX_PHOTOS_PER_DAY` | 4 | `model/ProgressPhoto.kt` |
| `MAX_STREAK_FREEZES` | 2 | `model/StreakFreeze.kt` |
| `MAX_TIMELAPSE_FRAMES` / `MIN_…` | 2000 / 2 | `model/Timelapse.kt` |
| Timelapse-FPS | 1 … 60, Standard 8 | `model/Timelapse.kt` |
| `MAX_REMINDERS_PER_DAY` | 4 | `model/Participation.kt` |
| `MAX_EVENT_TITLE_LENGTH` / `NOTES` | 120 / 4000 | `model/CalendarEvent.kt` |
| `MAX_TIMED_TARGET_MINUTES` | 1440 | `domain/ChallengeDraft.kt` |
| `MIN_PASSWORD_LENGTH` | 6 | `domain/Validation.kt` |
