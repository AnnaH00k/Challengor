# 3. Data model

All models live in `shared/src/commonMain/kotlin/tech/hookin/challengor/model/`, the whole state in
`composeApp/.../data/LocalState.kt`. The complete class diagram with **every** field, generated from the code, is in
[generated/models.md](generated/models.md). The diagrams below are hand-made and explain the meaning.

## 3.1 Class diagram: core (challenges, participation, tasks)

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
        dayIndex: Int? - null = repeating
        title: String
        position: Int
        target: Int? - null = checkbox
        unit: String?
        timed: Boolean
        recurrence: Recurrence?
        activeFrom, activeUntil: LocalDate?
        linkedTaskId: String?
        ownSources: Boolean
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
        countedFrom: Map~String, CountedSources~
        billable: Boolean
        rates: List~HourlyRate~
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
    class CountedSources {
        challengeIds: Set~String~
        taskIds: Set~String~
    }
    class HourlyRate {
        from: LocalDate? - null = since always
        centsPerHour: Long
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
    Participation *-- "*" CountedSources
    Participation *-- "*" HourlyRate
    Participation --> CatchUpMode
    Participation "1" <-- "*" TaskCompletion : participationId
    TaskTemplate "1" <-- "*" TaskCompletion : taskTemplateId
```

**Remember**:

- A **Challenge** is the template, a **Participation** is "I do this challenge from date A to B".
  Restarting (`restart`) = the old participation gets `left = true`, a new one is created.
- `ScheduleMode.DAILY_REPEAT`: all tasks have `dayIndex = null` and repeat (according to `recurrence`).
  `ScheduleMode.DAY_PLAN`: tasks with `dayIndex = 0, 1, 2 …` belong to one day; tasks with `dayIndex = null` are the
  "repeating tasks" on plan days.
- Task kinds: **checkbox** (`target == null`), **measurable** (`target` + `unit`, e.g. 1000 words),
  **timed** (`timed = true`, `target` in minutes, amount = sum of the day's `TimeEntry`s).
- **Linked tasks** (`TaskTemplate.linkedTaskId`): the task counts the time tracked on a task of *another* challenge
  (e.g. a long-term project task used in a 24-day challenge). The time stays on that task; this one's day result
  follows it. Only for participants who are in the other challenge too.
- **Counted time** (`TaskTemplate.ownSources` + `Participation.countedFrom`): for a timed, unlinked task the
  participant picks their own challenges and tasks whose time also fills it (`CountedFromSheet.kt`). Nothing is
  copied, so nothing counts twice. The creator can pick in the form (`TaskDraft.countedFrom`, only in the form,
  saved on their participation). The coding presets (24 / 100 Days of Code) allow it. On a **fixed-date** challenge
  with such a task, a late joiner's run starts on the challenge's first day (`ChallengeRepository.joinDayOf`), and
  saving a choice moves a late run back there too, so the earlier days fill in from tracked time.
- **Billing** (`Participation.billable`, `Participation.rates`, `TimeEntry.billable`): a participation can bill its
  time with hourly rates, each valid from a day on (a raise is a new rate, past time keeps the old one). Entries follow
  the challenge's switch unless switched off one by one. Earnings are never stored: `domain/Earnings.kt` computes them
  from duration and the rate valid on the entry's day. The currency is one app-wide setting (`AppPreferences.currency`).
- `Participation.colorIndex`: `null` = automatic colour, `0…11` = colour from the palette, **negative** = own colour
  as an ARGB value (e.g. `0xFF3F6C9E`; an opaque ARGB value is always negative as an `Int`).
- Personal "everyday" tasks are a hidden challenge with `personal = true` and `Timing.Ongoing`
  (runs until `ONGOING_END = 9999-12-31`).

## 3.2 Class diagram: users, time, diary, media, calendar

```mermaid
classDiagram
    direction LR
    class LocalAccount {
        id, name, email: String
        role: Role
        passwordHash, salt: String
        avatar: ProfileImage?
        imported: Boolean
        updatedAt: Long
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
        untimed: Boolean
        billable: Boolean?
        description: String
        deleted: Boolean
        +isAssigned: Boolean
        +hasTimeOfDay: Boolean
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
        remoteKey, remoteVideoFormat: String?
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
        remoteKey, remoteVideoFormat: String?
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

References by id (all strings, no enforced foreign keys):

```mermaid
erDiagram
    LocalAccount ||--o{ Challenge : "creatorId"
    LocalAccount ||--o{ Participation : "userId"
    Challenge ||--o{ TaskTemplate : "challengeId"
    Challenge ||--o{ Participation : "challengeId"
    Participation ||--o{ TaskCompletion : "participationId"
    TaskTemplate ||--o{ TaskCompletion : "taskTemplateId"
    TaskTemplate }o--o| TaskTemplate : "linkedTaskId"
    Participation ||--o{ TimeEntry : "participationId (optional)"
    LocalAccount ||--o{ TimeEntry : "userId"
    LocalAccount ||--o| RunningTimer : "userId (max 1)"
    Participation ||--o{ DayNote : "max 1 per day"
    Participation ||--o{ ProgressPhoto : "max 4 per day"
    Participation ||--o{ Timelapse : "participationId"
    Participation ||--o{ WorkTimelapse : "participationId"
    LocalAccount ||--o{ StreakFreeze : "max 2 at once"
    LocalAccount ||--o{ CalendarEvent : "ownerId"
    CalendarEvent }o--o| TaskTemplate : "TaskLink"
```

**Time without a time of day** (`TimeEntry.untimed`): only a length was logged (e.g. "30 minutes" typed in). It counts
in the statistics but gets no slot in the calendar (`hasTimeOfDay`). The calendar's "hit" check
(`domain/CalendarCoverage.kt`) compares planned events with tracked time that has a time of day.

**Profile pictures:** a `ProfileImage` normally points to a file in the photo folder (`localFile`). The sample
creators have a bundled picture instead: their `id` starts with `SampleData.BUNDLED_AVATAR_PREFIX` (`"bundled:"`),
followed by the resource path (e.g. `bundled:files/avatars/hookbook.jpg`). `SampleData.bundledAvatarPath()`
recognises that and `ProfilePictureRepository.imageOf()` then reads from the resources instead of the photo folder.

**Tracking-only challenges** (`Challenge.trackingOnly`, logic in `TrackingOnly.kt`): long-term projects only for
time tracking, e.g. from the Clockify import. No daily checklist: not on Today, not in Moments, they don't count for
the streak (`LocalState.hasChecklist`). Their tasks are picked in the tracker; there, whole challenges
(`Participation.trackerHidden`) or single tasks (`hiddenTaskIds`) can be switched off.

**Clockify import** (`ClockifyFiles.kt`, `ClockifyImport.kt`, PDF text in `data/pdf/`): reads any number of
Detailed Report exports as CSV (English/German, `,` or `;`) or PDF together. Every Clockify project becomes a
tracking-only challenge (id prefix `clockify-c-`), every task (without a task: every description) a task, every
entry a `TimeEntry`. Billable entries and hourly rates are taken over (`TimeEntry.billable`, `Participation.rates`).
The ids are derived from user and names, so you can import month by month: entries already imported are skipped,
nothing saved is replaced. In the PDF, "Project - Task" is under the description; it is split at the first ` - `.

Older imports had taken this line as the project name and so created a challenge per project and task (e.g.
"Uni - OOP2"). The app asks once at start whether to merge them (`LocalState.clockifyMergeAsked`); a button in
Settings stays for it. Merging (`withClockifySplitProjectsMerged`) moves the time into the project's challenge, as a
task; the entries get the ids today's import would give, so a new import recognises them as already there.

**Advent:** challenges with the topic `#advent` get a fairy-light frame on their card
(`ui/components/AdventFrame.kt`), plus snowfall (`Snowfall.kt`). The sample advent challenges run from 1 to
24 December of the next Advent (`SampleData.adventTiming`).

## 3.3 `LocalState` – the whole app state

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
        timerUpdatedAt: Map~String, Long~
        notes: List~DayNote~
        photos: List~ProgressPhoto~
        timelapses: List~Timelapse~
        workTimelapses: List~WorkTimelapse~
        streakFreezes: List~StreakFreeze~
        adFreezesSince: LocalDate?
        calendarEvents: List~CalendarEvent~
        currentUserId: String?
        clockifyMergeAsked: Boolean
        schemaVersion: Int
        SCHEMA_VERSION = 10
    }
```

What is **not** in `LocalState` but separately in `Settings` (`AppPreferences.kt`, `FocusPreferences.kt`):
theme and custom theme colours, notification settings, "ad-free today", badges seen, cached purchases, the currency of
earnings, focus options. These belong to the device and are **not** part of `LocalState` (the theme does go into the
backup, see `BackupFile`).

Image, video and frame **files** are not in the JSON either, only their file names (`PhotoStorage`,
`WorkLapseStorage`). That is why backups contain **no photos**.

### Reading: `Queries.kt`

Instead of filtering lists in every screen, there are extension functions on `LocalState`
(`data/Queries.kt`, `Gamification.kt`, `CalendarRepository.kt`, `TimelapseRepository.kt` …), for example:

| Function | Returns |
|---|---|
| `challenge(id)` | a challenge that is not deleted |
| `tasksOf(challengeId)` | tasks that are not deleted, sorted |
| `activeParticipation(challengeId, userId)` | the running participation |
| `progressOf(participation, today)` | `ChallengeProgress` (through `ProgressCalculator`) |
| `catchUpPlanOf(participation, today)` | the catch-up plan |
| `searchChallenges(query, topic, sort)` | Explore search |
| `streakOf(...)`, `badgesOf(...)` | gamification |
| `runningTimerOf(userId)`, `timeEntriesOfUser(userId)` | tracker |
| `photosOf(pid, date)`, `noteOf(pid, date)` | diary |

## 3.4 Persistence and migration

```mermaid
stateDiagram-v2
    [*] --> Load: LocalStore init
    Load --> MigrateLegacy: no key "state_v2"
    MigrateLegacy --> Upgrade: LegacyMigration.migrate()
    Load --> Decode: key present
    Decode --> Upgrade: JSON ok
    Decode --> Broken: JSON not readable
    Broken --> Fresh: keep the raw text under state_v2_corrupt_TIME
    Fresh --> Save: empty LocalState(SCHEMA_VERSION)
    Upgrade --> Save: LocalStore.migrate(state, today, now)
    Save --> [*]
```

`LocalStore.migrate` (in `data/LocalStore.kt`) upgrades old schemas step by step:

| Version | Change |
|---|---|
| < 3 | `adFreezesSince = today` (freezes come from ads from now on) |
| 4, 5 | nothing to do – only new fields with default values |
| < 6 | `TimeEntry`/`RunningTimer` get a `userId`; the personal everyday challenge is removed, its time stays as unassigned entries |
| < 7 | `withTrackingOnlyClockify` (`TrackingOnly.kt`): old Clockify imports become tracking-only challenges (open from their first day); projects without time in the last 60 days (`TRACKER_INACTIVE_DAYS`) start switched off in the tracker |
| < 8 | `withDescriptionsAsTasks`: entries of a project have no description apart from their task any more |
| 9 | nothing to do – billing fields (`Participation.billable`, `rates`, `TimeEntry.billable`) have defaults |
| 10 | nothing to do – `LocalAccount.updatedAt` (0) and `LocalState.timerUpdatedAt` (empty) have defaults; they prepare a later sync |
| 11 | nothing to do – `LocalAccount.mergedInto` (`null`) has a default; set when the user merges two profiles (see 3.6) |

`timerUpdatedAt` maps a user id to the time of the last start, stop or change of that user's timer. Every change of
`runningTimers` goes through `LocalState.withRunningTimers(timers, now)`, which sets it. `LocalAccount.updatedAt`
follows renames and picture changes.

JSON settings (`AppJson` in `JsonSettingsStore.kt`): `encodeDefaults = true`, `ignoreUnknownKeys = true`.
That is why **a new field with a default value can be added without a migration**.

> ⚠️ **Renaming or removing** fields destroys saved data and backups – for that, always raise `SCHEMA_VERSION`
> and write a step in `migrate()`. See the [change guide](07-change-guide.md#73-add-a-field-to-a-model).

## 3.5 Important limits (constants)

| Constant | Value | File |
|---|---|---|
| `MAX_CHALLENGE_DAYS` | 366 | `domain/Schedule.kt` |
| `MAX_NOTE_LENGTH` | 280 | `model/DayNote.kt` |
| `MAX_PHOTOS_PER_DAY` | 4 | `model/ProgressPhoto.kt` |
| `MAX_STREAK_FREEZES` | 2 | `model/StreakFreeze.kt` |
| `MAX_TIMELAPSE_FRAMES` / `MIN_…` | 2000 / 2 | `model/Timelapse.kt` |
| Timelapse FPS | 1 … 60, default 8 | `model/Timelapse.kt` |
| `MAX_REMINDERS_PER_DAY` | 4 | `model/Participation.kt` |
| `MAX_EVENT_TITLE_LENGTH` / `NOTES` | 120 / 4000 | `model/CalendarEvent.kt` |
| `MAX_EVENT_REMINDER_MINUTES` | 7 days | `model/CalendarEvent.kt` |
| `MAX_ENTRY_DESCRIPTION_LENGTH` | 80 | `model/TimeEntry.kt` |
| `MAX_TIMED_TARGET_MINUTES` | 1440 | `domain/ChallengeDraft.kt` |
| `MIN_PASSWORD_LENGTH` | 6 | `domain/Validation.kt` |

## 3.6 Sync between devices

Code: `composeApp/src/commonMain/.../data/sync/`. Each device writes **only its own** file to a sync root (a picked
folder, the app's OneDrive folder or a "Challengor" folder in Google Drive) and reads all the others, so no device ever overwrites
another one's file.

```
<sync root>/
  sync.json                 {"format":"challengor-sync","version":1}, written by the first device if missing
  devices/<deviceId>.json   SyncSnapshot of one device
  media/<name>              photo and video files (media sync, see below)
```

`SyncSnapshot` (`SyncSnapshot.kt`): `format = "challengor-sync-device"`, `version = 1`, `deviceId`, `deviceName`,
`platform`, `writtenAt`, `state` (a `LocalState`), `schemaVersion`, `theme`, `customTheme`. The theme is carried but
**never applied** on other devices: `SyncEngine` only takes `state` from other devices' files, so each device keeps its
own look. A snapshot with a newer `version` or `schemaVersion` is skipped and the status says
"Update the app to sync with <device>". Remote states go through `sanitizeBackupState` and `LocalStore.migrate`, like a
backup import.

Kept in `Settings`, never in `LocalState`: `sync_link` (a `SyncLink` as JSON), `sync_device_id` (`newId()`, made once),
`sync_device_name` (trimmed, at most 40 characters, `SyncEngine.MAX_DEVICE_NAME_LENGTH`), `sync_media` (Boolean),
`sync_last_hash` (SHA-256 of the last uploaded snapshot, without `writtenAt`), `sync_keep_separate` (comma-separated
profile ids the user answered "Keep separate" for).

**Device-local fields** never leave the device (`withoutDeviceLocalFields`) and are never taken from a remote:
`ProgressPhoto.localFile` / `thumbnailFile`, `Timelapse.videoFile` / `videoFormat`, `WorkTimelapse.videoFile` /
`videoFormat` and `ProfileImage.localFile` of accounts (bundled sample pictures excepted).

**Merge rules** (`mergeStates(local, remotes)` in `StateMerge.kt`, pure, deterministic, idempotent, order-independent;
returns `local` itself when nothing changed):

| What | Rule |
|---|---|
| Lists with `id` + `updatedAt` (accounts, challenges, tasks, participations, completions, time entries, notes, photos, timelapses, work timelapses, calendar events) | union by id; higher `updatedAt` wins; a tie keeps the local record (two remotes that tie: the smaller text form, so the order never matters); new records are added sorted by id |
| Deletions | soft deletes (`deleted`, `left`, `done = false`) are ordinary newer edits |
| Device-local fields | always from the local record; empty for a record that is new here |
| `sample-*` challenges, their tasks, sample accounts | always local; every device seeds its own |
| `streakFreezes` | union by id |
| `runningTimers` | per user, the side with the newer `timerUpdatedAt[user]` wins (its timer, or none); the newest stamp is kept |
| `adFreezesSince` / `clockifyMergeAsked` / `currentUserId` | earliest / set anywhere / local (moved along if that profile was merged) |
| Merged profiles (`LocalAccount.mergedInto`) | resolved after the merge (`withMergedAccountsResolved`): chains point at the final profile, links to unknown accounts are dropped, a cycle keeps the newest merge; records still under a merged profile (written by a device that was offline during the merge) move to the target **with their change times kept**, so every device makes the same records and a later edit still wins |
| Timed and linked day results | worked out again (`withTimedAmounts`) for every task day whose time entries changed, stamped one after the newest change in the state, so all devices make the same records |

"Use the folder's data" on first connect uses `stateFromRemotes`: the merge of the remote snapshots only, plus this
device's sample records and the file names of records that are still there. Name duplicates (two "Work" projects
made offline on two devices) are not merged.

**Same person on two devices** (`data/AccountMerge.kt`, `data/sync/ProfileMerge.kt`). Each device makes its own
profile on first start, so after "Merge" a device can hold two profiles of one person. Each snapshot's
`currentUserId` tells which profile a device uses (`SyncDeviceInfo.userId`). When another device uses a real profile
(not a sample, not an imported creator, not merged) that differs from this device's, `ProfileMergeRepository.offer`
asks "Is <name> you?" over the whole app (`ProfileMergePrompt`):

- **Merge into one profile**: the profile that stays is the one with data; if both have data the user picks
  (suggested: the one with more data, else the older one). `LocalState.withAccountMerged(fromId, intoId, now)` moves
  participations, time entries, the running timer, streak freezes, own challenges and calendar events to the target
  (completions, notes, photos and timelapses follow their participation), gives the target the old picture if it has
  none, stamps every moved record with `now`, sets `mergedInto` + `updatedAt = now` on the old account (it stays, so
  the merge syncs) and moves the current user along. Pure and idempotent. Merged accounts are hidden by
  `activeAccounts()` (`Queries.kt`) and can't be logged into; their names and emails are free again.
- **Keep separate**: never asked again for that profile (`sync_keep_separate`). **Not now**: asked again after the next
  app start.
- Two devices answering the other way round at the same time form a cycle; `mergeTargets` keeps the newer choice.
  Imports and snapshots go through the same resolution in `sanitizeBackupState`.

**Delete and restore while synced** (Settings asks when sync is on):

- *Disconnect and delete on this device* (`AppContainer.disconnectSyncAndDeleteAllData`): `disconnect(deleteOwnFile =
  true)`, then the usual `deleteAllData()`. The other devices keep their data.
- *Delete everywhere* (`AppContainer.deleteAllDataEverywhere`, `withAllDataDeletedEverywhere(now)`): every synced
  record is soft-deleted with `updatedAt = now` (participations `left`, completions `done = false`, every user's timer
  stopped and stamped), so it wins on the other devices. Samples, profiles (no soft delete for accounts) and streak
  freezes (append-only) stay.
- *Disconnect and restore* (`disconnectSyncAndImportBackup`): checks the backup first (`TransferRepository.backupProblem`),
  then disconnects and restores. *Restore and sync* (`importBackup`): restores, then `SyncEngine.mergeAgain()` merges
  the other devices' data in again at the next sync; the newer change of each record wins.

**Sync loop** (`SyncEngine`, one `Mutex`, in `AppContainer`'s background scope): push = `store.state` debounced
(folder 3 s, cloud 15 s), uploaded only if the hash changed; pull = on start, on `ON_RESUME`, on "Sync now" and every
30 s (folder) / 60 s (cloud), reading only files whose `RemoteEntry.version` changed; one `store.update` only if the
merge changed something. Errors (`SyncException`: `Offline`, `NoPermission`, `AuthExpired`, `NotFound`, `Other`) only
change the status; waits get longer after errors (up to 10 minutes).

**Photos and videos** (`MediaSync.kt`, a `SyncExtension` with `handlesMedia = true`). Runs after each sync, only when
"Text + photos & videos" is on (`sync_media`); text is always pulled and pushed first, so it never waits for files.

- Files: `media/<photoId>.jpg` and `media/<photoId>-thumb.jpg` (progress photos), `media/<file>` (profile pictures,
  not the bundled sample ones), `media/<timelapseId>.mp4` (collage videos) and `media/<workLapseId>.mp4` (finished
  work recordings only, never frames).
- `remoteKey` (`ProgressPhoto`, `ProfileImage`, `Timelapse`, `WorkTimelapse`) = `media/<name>`: the file is in the
  sync folder. It is synced data. Set once after the upload, **with** an `updatedAt` bump, so other devices learn about
  it. `remoteVideoFormat` carries the video's `videoFormat`, so a device that downloads the video can reuse it for
  export. Both are new fields with defaults (no schema change); imports keep only safe `media/` keys.
- Upload: a file that is here but not in `media/`. A collage whose frames or speed change loses its `remoteKey` (and
  its video, also on the other devices: `withDeviceLocalFieldsFrom` keeps a local video only for the same frames and
  speed); its next export goes up again.
- Download: a record with a `remoteKey` and no file here. `PhotoStorage.write` / `WorkLapseStorage.writeVideo`, then
  only the device-local file fields are set, **without** an `updatedAt` bump. Previews first, then full photos and
  profile pictures, videos last. A photo with only its preview so far already shows (`photosOf`, `imageOf`). Collage
  videos are only downloaded where videos can be exported; work recordings only where they can be played (phones).
- Delete: a soft-deleted record's remote files are deleted (already missing is fine) and its `remoteKey` cleared.
  Files no record points to are deleted only after one day (first seen time in `Settings` `sync_media_orphans`) and
  only when every device's file was read in this sync (`SyncContext.allDevicesRead`).
- Limits (`MediaSyncLimits`): 200 MB per file (bigger ones are skipped), about 50 MB or 30 files or 60 s per run; the
  rest follows in the next syncs. Progress goes to the status line ("Uploading photos 3/40"). A single failure is
  counted and skipped; a lost connection or login stops the media run but the text was already synced.
- `forgetMissingFiles` (diary, profile pictures) and `cleanUpVideos` only clear device-local file names; records and
  their `remoteKey` stay, so media sync downloads the files again. Photos still to come count towards the day's limit
  and don't make a collage video stale.
- Web: `PhotoStorage.web.kt` keeps files in the browser's private storage (OPFS, folder `photos`). `canCapture` is
  `false` there: synced photos, profile pictures and collages show, but new ones are added in the apps. Work recordings
  aren't stored on the web or desktop.

**Plug-in points**: `SyncProvider` + `SyncConnector` per platform (`provideSyncProviders()` /
`rememberSyncConnectors()` in `SyncProviders.<platform>.kt`), and `SyncExtension`s in the `AppContainer` constructor
(run after every sync with the open `SyncBackend`, e.g. media sync).
A provider whose access can only come back from a user tap implements `NeedsUserGesture`; "Sync now" calls
`SyncEngine.requestAccess()` before it syncs. Providers with `askOnlyWhenLost = true` (the clouds) are only asked when
the status is `NeedsPermission`, so a tap doesn't open a login page every time. `SyncProvider.forget(link)` runs on
disconnect (the clouds delete their tokens there).

**Paths**: every backend checks paths with `SyncPaths.segments` (relative, "/"-separated; no "..", ".", empty parts,
absolute paths, `\`, `:` or control characters). Half-written files (`*.tmp`, Chrome's `*.crswap`) are never listed.

**Folder backends** (`SyncProviderKind.FOLDER`, `FolderSync.<platform>.kt`):

| Platform | Picker and `SyncLink.token` | Writes | Version |
|---|---|---|---|
| Desktop | folder picker; absolute path | `<name>.tmp`, then an atomic move | change time + size |
| Android | SAF `OpenDocumentTree` with a lasting permission (works with the OneDrive and Google Drive apps); tree URI | `<name>.tmp`, delete the old file, rename; providers that can't rename get the file written in place (`"wt"`) | change time + size + document id; without a change time a SHA-256 of files up to 4 MB |
| iOS | Files folder picker; a bookmark in base64 (a stale one is refreshed in the user defaults) | `NSFileCoordinator` + atomic `NSData` write; reads are coordinated too, which downloads cloud files (fails → `Offline`) | change time + size |
| Web (Chrome, Edge) | `showDirectoryPicker`; the handle is kept in IndexedDB (`challengor-sync` / `handles`), the token is its key | `createWritable()` (atomic by spec) | `lastModified` + size |

Other browsers (Safari, Firefox) have no folder access, so the folder button is hidden there. After a reload the
browser may forget the permission: the status asks to tap **Sync now**, which shows the browser's prompt.

**Cloud backends** (`data/sync/cloud/`, `data/sync/auth/`; registering the app: [Cloud sync setup](sync-cloud-setup.md)).
Both are `CloudSyncProvider`s built once in `CloudSync` and use the Ktor client (`cloudHttpClient()`: OkHttp, Darwin,
Java, fetch). `SyncLink.token` is only an **account key** (`onedrive-<id>`, `gdrive-<permissionId>`); the tokens live in
the `SecretStore` (`sync_tokens_<key>`) and are deleted on disconnect. A cloud without a client id in `sync.properties`
(→ generated `SyncCloudConfig`) has `isSupported = false` and its button is hidden.

| | OneDrive (`OneDriveBackend`) | Google Drive (`GoogleDriveBackend`) |
|---|---|---|
| API and scopes | Microsoft Graph; `Files.ReadWrite.AppFolder User.Read offline_access` | Drive v3; `drive.file` |
| Sync root | `/me/drive/special/approot` (shown as Apps/Challengor) | a visible folder "Challengor" in My Drive, found by `appProperties` `challengorRoot=1`; its id is kept in the `SecretStore` |
| Addressing | by path (`approot:/devices/x.json:`); Graph makes missing folders | by id: names are looked up per parent and cached; a stale id (404) is looked up again once |
| Listing | `children`, pages followed via `@odata.nextLink` | `files.list` with `'<id>' in parents`, pages via `nextPageToken` |
| Upload | ≤ 4 MB one `PUT …/content`; above an upload session in 5 MiB pieces (no token on the session URL) | ≤ 5 MB `multipart`; above `resumable` in 8 MiB pieces (`308` + `Range` says how much arrived) |
| Download | the short-lived `@microsoft.graph.downloadUrl` (no token) | `alt=media` |
| Version | `eTag` | `version` |

| Platform | OneDrive login | Google login | Tokens kept in |
|---|---|---|---|
| Android | Custom Tab via `OAuthActivity`, redirect `msauth://<package>/<signature hash>` | Play services `Identity.getAuthorizationClient` (access token only, renewed silently) | `KeystoreSecretStore` (AES-GCM key in the Android Keystore, prefs file `sync_secrets`, left out of backups) |
| iOS | `ASWebAuthenticationSession`, redirect `msauth.<bundle id>://auth` | same, redirect `com.googleusercontent.apps.<id>:/oauth2redirect` | `KeychainSecretStore` (after first unlock, this device only) |
| Desktop | system browser + one-shot server on `127.0.0.1`, redirect `http://localhost:<port>/` | same, `http://127.0.0.1:<port>/` | `SettingsSecretStore` (`secret_` keys in java.util.prefs) |
| Web | popup → `oauth-callback.html` (same origin; `postMessage` with an origin check, or a `BroadcastChannel`) | Google Identity Services token client (no refresh token: after about an hour "Sync now" shows the popup again) | `SettingsSecretStore` (`secret_` keys in localStorage) |

Logins are OAuth 2.0 with PKCE (`Pkce.kt`, S256; public clients, no secret except Google's non-secret desktop one).
Errors (`CloudHttp`): no connection → `Offline`; 401 → renew the token once and retry, then `AuthExpired`; 403 →
`NoPermission` (Google's 403 rate limits excepted); 429 and 5xx → wait (`Retry-After`, at most 2 min, else 1, 2, 4, 8 s)
and retry up to five tries. A refresh the server refuses (`invalid_grant`) and `AuthExpired` both show as
`NeedsPermission`: **Sync now** shows the login again for the same account (another account is refused).
