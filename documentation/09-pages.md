# 9. Pages

One entry per screen: its route (`ui/navigation/Routes.kt`), the composable and ViewModel (`ui/screens/*`), what it
shows, where it leads, on which platforms it exists, and store screenshots where there are some. The generated
counterpart with exact line numbers and every navigation callback is [generated/pages.md](generated/pages.md); the
graph is [generated/navigation.md](generated/navigation.md).

All screens are shared code (`commonMain`) and exist on Android, iOS, desktop and web unless a platform note says
otherwise. Screenshots show the demo user "Charlotte" (`store-screenshots/README.md`); "web" shots are taken on a phone
emulator for the website, the iPad and iPhone shots in the simulators.

| Route | Composable | ViewModel | Screenshot |
|---|---|---|---|
| [`IntroRoute`](#introroute) | `IntroScreen` | – | – |
| [`WelcomeRoute`](#welcomeroute) | `WelcomeScreen` | – | – |
| [`DashboardRoute`](#dashboardroute) | `DashboardScreen` | `TodayViewModel`, `ProfileViewModel` | 01 |
| ↳ [Today tab](#today-tab) | `TodayScreen` | `TodayViewModel` | 01, 05, 14 |
| ↳ [Calendar tab](#calendar-tab-and-tracker) | `CalendarScreen` / `TrackerScreen` | `CalendarViewModel`, `TrackerViewModel` | 09, 10 |
| ↳ [Explore tab](#explore-tab) | `ExploreHub` | `ExploreViewModel`, `MyChallengesViewModel`, `PeopleViewModel` | 11 |
| ↳ [Profile tab](#profile-tab) | `ProfileScreen` | `ProfileViewModel` | 07 |
| [`ChallengeRoute`](#challengeroute) | `ChallengeDetailScreen` | `ChallengeDetailViewModel` | 02 |
| [`CreateChallengeRoute`](#createchallengeroute-and-editchallengeroute) | `CreateChallengeScreen` | `CreateChallengeViewModel` | 12 |
| [`EditChallengeRoute`](#createchallengeroute-and-editchallengeroute) | `CreateChallengeScreen` | `CreateChallengeViewModel` | – |
| [`FocusRoute`](#focusroute) | `FocusScreen` | `FocusViewModel` | 03 |
| [`WorkLapseRoute`](#worklapseroute) | `WorkLapseScreen` | `WorkLapseViewModel` | 04 |
| [`TimelapseRoute`](#timelapseroute) | `TimelapseEditorScreen` | `TimelapseEditorViewModel` | – |
| [`ShareRoute`](#shareroute) | `ShareScreen` | `ShareViewModel` | 06 |
| [`TimeStatsRoute`](#timestatsroute) | `TimeStatsScreen` | `TimeStatsViewModel` | 13 |
| [`UserRoute`](#userroute) | `ProfileScreen` | `ProfileViewModel` | – |
| [`SettingsRoute`](#settingsroute) | `SettingsScreen` | `ProfileViewModel` | – |
| [`SupportRoute`](#supportroute) | `SupportScreen` | `SupportViewModel` | 08 |
| [`ContactRoute`](#contactroute) | `ContactScreen` | – | – |
| [`AdminRoute`](#adminroute) | `AdminBoardScreen` | `AdminViewModel` | – |
| [Dashboard view](#dashboard-view-overviewscreen) | `OverviewScreen` | `TodayViewModel`, `CalendarViewModel`, `TrackerViewModel`, `TimeStatsViewModel`, `ExploreViewModel` | – |

## IntroRoute

- **Composable**: `ui/screens/intro/IntroScreen.kt` (+ `IntroIllustrations.kt`, `ui/components/LogoSplash.kt`) – no
  ViewModel; `App.kt` passes `onDone`.
- **Shows**: the welcome animation (`LogoSplash`: a spinner arc that slows down and opens into the logo's "C", about
  2 s, tap to skip), then "Welcome to Challengor" and a 4-page `HorizontalPager` with page dots, Skip and Next /
  "Let's go": Create challenges, Calendar & time, Save & share, Support the future. Each page has a small looping
  drawing made of shapes and icons.
- **Leads to**: on first start `WelcomeRoute` (the intro is removed from the back stack); with `replay = true`
  (Settings → Help → "How Challengor works", right under Account) back to Settings. Finish and Skip both set `AppPreferences.tutorialSeen`.
- **Start destination** on a fresh device: no profile and `tutorialSeen` is false (`startRoute()` in `App.kt`).
  `AppContainer` sets `tutorialSeen` for devices that already have a profile, so updated installs skip it.
  The web demo (`app/?demo`) skips it too: it logs in "Charlotte" and opens on Today (see [6. Platforms](06-platforms.md#web-webmain-jsmain-wasmjsmain)).

## WelcomeRoute

- **Composable**: `ui/screens/WelcomeScreen.kt` – no ViewModel; `App.kt` passes lambdas (`auth.isNameTaken`,
  `auth.createLocalProfile`, `container.importBackup`).
- **Shows**: the first start without a profile: asks only for a name, which creates a profile on this device, or
  restores a backup from another device.
- **Leads to**: the dashboard, by itself – when the user changes, `App.kt` replaces the back stack (`resetTo`).
- **Start destination** when no profile exists and the intro was seen.

## DashboardRoute

- **Composable**: `ui/screens/dashboard/DashboardScreen.kt`. It creates `TodayViewModel` (shared by the top bar's
  day navigation and the Today tab) and the own `ProfileViewModel`.
- **Shows**: the logged-in home with four tabs (`DashboardSection`): Today, Calendar, Explore, Profile. A bottom bar on
  phones, a navigation rail on wide screens, a "new challenge" action everywhere (create or import a file), the badge
  celebration and the Advent snowfall.
- **Leads to**: `ChallengeRoute`, `CreateChallengeRoute`, `UserRoute`, `TimeStatsRoute`, `ShareRoute`,
  `SettingsRoute` (gear on the Profile tab), `SupportRoute`, `AdminRoute`.
- **Start destination** when a profile exists.
- **Screenshots**: see the Today tab.

### Today tab

- **Composable**: `ui/screens/today/TodayScreen.kt` (+ `DayTaskList.kt`, `DayNavigator.kt`, `DiaryShortcut.kt`).
  **ViewModel**: `TodayViewModel` (`challenges`, `diary`, `gamification`).
- **Shows**: the day's checklist of every running challenge (checkbox, amount and timed tasks), personal everyday
  tasks, upcoming challenges, the streak (sheet with freezes), the diary shortcut and a collapsible "done" section with
  the day-complete celebration. Days can be switched in the top bar.
- **Leads to**: `ChallengeRoute`, `CreateChallengeRoute`, the Explore tab, `ShareRoute` (share the day), `FocusRoute`
  (from any timed task).
- **Screenshots**: today –
  [web](../store-screenshots/web/premium/01-today.png) ·
  [Android](../store-screenshots/android/premium/01-today.png) ·
  [iPhone](../store-screenshots/ios/premium/01-today.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/01-today.png) ·
  [with ads](../store-screenshots/android/free/01-today.png);
  streak freezes – [web](../store-screenshots/web/premium/05-streak-freezes.png) ·
  [iPhone](../store-screenshots/ios/premium/05-streak-freezes.png);
  all done – [web](../store-screenshots/web/premium/14-done.png) ·
  [Android](../store-screenshots/android/premium/14-done.png) ·
  [iPhone](../store-screenshots/ios/premium/14-done.png).

### Calendar tab and tracker

- **Composable**: `ui/screens/calendar/CalendarScreen.kt` in one of three modes (`CalendarTabMode`): the calendar,
  the tracker `ui/screens/today/tracker/TrackerScreen.kt` or the reports (`TimeStatsScreen(embedded = true)`, without
  its own top bar). The small Calendar · Tracker · Reports switch (`CalendarModeSwitch`, 32dp tall) sits in the
  dashboard's top bar while the Calendar tab shows; `DashboardScreen` keeps the mode. Debug screenshots of the tracker
  start in tracker mode (`initialCalendarTabMode`). **ViewModels**: `CalendarViewModel` (`calendar`, `challenges`),
  `TrackerViewModel` (`challenges`), `TimeStatsViewModel` (all challenges).
- **Shows**: *calendar* – one header row (previous / month and year / next, Today, a "Month ▾" menu for Day · Week ·
  Month, new event), then the month grid or day/week time grid, which gets most of the screen. Events, task badges and
  tracked time; drag events and tracked time to new times, resize by the edges, duplicate, colours, "hit" checks (how
  much of a plan was tracked), event sheet with recurrence, reminders and a link to a task, export to the device
  calendar or `.ics`. *Tracker* – Clockify-style time tracking: timer bar, this week's total, entries grouped by day,
  manual entries, billable switch per entry, switching challenges and tasks off for the tracker. *Reports* – the same
  content as `TimeStatsRoute` for all challenges.
- **Ads**: calendar – one banner (`AdPlacement.CALENDAR`) under the month grid, or fixed under the day/week grid, outside
  its scroll and drag area. Tracker – one banner (`AdPlacement.TRACKER`) under the week total and one after every 5th
  day group (never after the last). Reports – the `TimeStatsRoute` banners. Not in the Dashboard view's calendar.
- **Leads to**: `TimeStatsRoute` of a single challenge (from the reports' breakdown).
- **Platforms**: everywhere; dragging works with touch and mouse; the resize cursor differs per platform.
- **Screenshots**: calendar –
  [web](../store-screenshots/web/premium/09-calendar.png) ·
  [Android](../store-screenshots/android/premium/09-calendar.png) ·
  [iPhone](../store-screenshots/ios/premium/09-calendar.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/09-calendar.png);
  tracker – [web](../store-screenshots/web/premium/10-tracker.png) ·
  [Android](../store-screenshots/android/premium/10-tracker.png) ·
  [iPhone](../store-screenshots/ios/premium/10-tracker.png).

### Explore tab

- **Composable**: `ui/screens/explore/ExploreHub.kt` with three segments (`ExploreSegment`): Challenges
  (`ExploreScreen`, `ExploreViewModel`), Mine (`mychallenges/MyChallengesScreen`, `MyChallengesViewModel`), People
  (`people/PeopleScreen`, `PeopleViewModel`). All read `Queries.kt` (`searchChallenges`, `topicCounts`).
  The segment switch is the small `TopBarSwitch` (`ui/components/TopBarSwitch.kt`) in the dashboard's top bar, like
  the Calendar tab's.
- **Shows**: public challenges under one quiet header: a search field with a sort menu (Newest, Most joined, A–Z),
  one row of topic chips, and a result count only while searching or filtering by topic. Mine shows your own
  challenges (running, finished, created, time tracking); People the people on this device and the sample creators.
- **Leads to**: `ChallengeRoute`, `UserRoute`, `CreateChallengeRoute`, `SupportRoute` (why there is no social part yet).
- **Screenshots**: [web](../store-screenshots/web/premium/11-explore.png).

### Profile tab

- **Composable**: `ui/screens/profile/ProfileScreen.kt` (+ `EditableAvatar.kt`, `ProfileMosaic.kt`, `MosaicGrid.kt`).
  **ViewModel**: `ProfileViewModel` (`profilePictures`, gamification queries).
- **Shows**: the own public profile: picture, numbers, moments (photo mosaic of challenges with photos), badges and
  challenges; the gear opens Settings.
- **Leads to**: `ChallengeRoute`, `SettingsRoute`.
- **Screenshots**: moments – [web](../store-screenshots/web/premium/07-moments.png).

## ChallengeRoute

- **Parameters**: `id` (challenge id); `chooseCounted` (right after creating: opens "what counts" for the first task
  that still needs a choice). Also opened by shared links (`#/challenge/<id>` on the web, `challengor://` in
  the apps).
- **Composable**: `ui/screens/challenge/ChallengeDetailScreen.kt` (+ `BillingCard.kt`, `CountedFromSheet.kt`).
  **ViewModel**: `ChallengeDetailViewModel`.
- **Shows**: the challenge page: description, tasks, join/leave/restart, progress and the journey (diary lines,
  photos, timelapses, work timelapses per day), catch-up, reminders, colour, "choose what counts" (counted time),
  billing (billable switch, hourly rates and their history), export as a file.
- **Leads to**: `EditChallengeRoute` (creator), `UserRoute` (creator), `TimeStatsRoute` (this challenge),
  `ShareRoute` (day or journey), `TimelapseRoute`, `WorkLapseRoute`, `FocusRoute` (timed tasks).
- **Platforms**: on the web, photos and timelapses only show when they come in through media sync (no new ones);
  work timelapses on Android and iOS only.
- **Screenshots**: journey –
  [web](../store-screenshots/web/premium/02-challenge-journey.png) ·
  [Android](../store-screenshots/android/premium/02-challenge-journey.png) ·
  [iPhone](../store-screenshots/ios/premium/02-challenge-journey.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/02-challenge-journey.png) ·
  [with ads](../store-screenshots/web/free/02-challenge-journey.png).

## CreateChallengeRoute and EditChallengeRoute

- **Parameters**: none / `id` of the challenge to edit.
- **Composable**: `ui/screens/create/CreateChallengeScreen.kt`, one file per step (`BasicsSection`, `TypeSection`,
  `TimingSection`, `TasksSection` + `TaskCard`, `ExtrasSection`; shared parts in `FormSection.kt`, pure helpers in
  `CreateForm.kt`). **ViewModel**: `CreateChallengeViewModel`
  (`editChallengeId` for editing); rules in `domain/ChallengeDraft.kt` and `domain/RecurrenceDraft.kt`.
- **Shows**: the challenge form as one page of boxed, numbered steps, each with its own look: (1) title,
  description, topics as removable chips plus suggested known topics; (2) kind as three tiles (every day / day plan
  / time tracking); (3) when it runs as a segmented choice with a summary line ("No end" is off for day plans);
  (4) tasks, each in its own box with move up/down, remove, a tick · amount · time choice, repeat rule and
  counted time; day plans add a tinted box of repeating tasks and a day picker; (5) diary switches (not for
  tracking-only); (6) who can find it. Save and the error stay in a bar at the bottom. "Use existing tasks" opens `CountedFromSheet`: everything ticked
  (whole challenges or single tasks) fills **one** new timed task. The sheet first lists tasks with time in the last
  30 days (plus what is chosen); "Show all challenges" or searching loads the rest. Save stays at the bottom. Old linked tasks still show and save, but the form
  no longer makes new ones.
- **Leads to**: after creating, `ChallengeRoute(id, chooseCounted = true)` (with `popUpTo(DashboardRoute)`); after
  editing, back.
- **Screenshots**: day plan with repeating tasks –
  [web](../store-screenshots/web/premium/12-create.png) ·
  [Android](../store-screenshots/android/premium/12-create.png) ·
  [iPhone](../store-screenshots/ios/premium/12-create.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/12-create.png).

## FocusRoute

- **Parameters**: `participationId`, `taskId`, `date` (ISO). Opened from any timed task through `LocalFocusLauncher`.
- **Composable**: `ui/screens/focus/FocusScreen.kt`. **ViewModel**: `FocusViewModel` (`challenges`, `focusPreferences`).
- **Shows**: a distraction-free split-flap clock counting down to the daily target (then the time beyond it); the
  timer keeps running when leaving. Work timelapse recording can run on top (`RecordingBubble`).
- **Leads to**: back only.
- **Platforms**: everywhere; muting and pinning on Android only (`FocusController`), a hint on iOS.
- **Screenshots**: with the recording bubble –
  [web](../store-screenshots/web/premium/03-focus-recording.png) ·
  [Android](../store-screenshots/android/premium/03-focus-recording.png) ·
  [iPhone](../store-screenshots/ios/premium/03-focus-recording.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/03-focus-recording.png).

## WorkLapseRoute

- **Parameters**: `id` of the work timelapse. Also opened by `RecordingBubble` (stop) and `WorkLapseLeftovers`
  (finishing a recording that was cut off), which float above every screen.
- **Composable**: `ui/screens/worklapse/WorkLapseScreen.kt`. **ViewModel**: `WorkLapseViewModel` (`workLapses`).
- **Shows**: plays the video (made after stopping), saves it to the gallery (after a short ad unless ad-free; free
  version watermarked), shares or deletes it.
- **Platforms**: Android and iOS (recording needs the camera).
- **Screenshots**: [web](../store-screenshots/web/premium/04-work-timelapse.png) ·
  [iPhone](../store-screenshots/ios/premium/04-work-timelapse.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/04-work-timelapse.png) ·
  [iPhone with ads](../store-screenshots/ios/free/04-work-timelapse.png).

## TimelapseRoute

- **Parameters**: `participationId`, optional `timelapseId` (edit an existing one).
- **Composable**: `ui/screens/timelapse/TimelapseEditorScreen.kt`. **ViewModel**: `TimelapseEditorViewModel`
  (`timelapses`, `entitlements`).
- **Shows**: makes a timelapse from the journey's photos: pick the frames, set the speed while watching the preview,
  save it, show it on a diary day, share it as a video.
- **Platforms**: Android, iOS, desktop; on the web only with photos from media sync; video export on Android and iOS only.

## ShareRoute

- **Parameters**: `participationId`, `date` (ISO), `journey` (day or whole journey; switchable on the screen).
- **Composable**: `ui/share/ShareScreen.kt`. **ViewModel**: `ShareViewModel` (`ShareCardData`, `JourneyCardData`).
- **Shows**: a preview of the share image with format (Story / Square) and colour choice; the button hands the PNG to
  the share sheet (save dialog on desktop, download on the web).
- **Screenshots**: journey card – [web](../store-screenshots/web/premium/06-share-card.png).

## TimeStatsRoute

- **Parameters**: optional `challengeId` (`null` = all challenges together).
- **Composable**: `ui/screens/stats/TimeStatsScreen.kt` (+ `RangeSheet.kt`). **ViewModel**: `TimeStatsViewModel`;
  rules in `domain/TimeStats.kt`, `domain/Earnings.kt`.
- **Shows**: tracked time by day, week, month, year or a custom range: total, bar chart by challenge or task,
  breakdown, a day's entries; with the Billable filter the total earned leads.
- **Ads**: one banner (`AdPlacement.TIME_STATS`) after the totals, and a second one at the end when there is a breakdown.
- **Opened from**: challenge detail, My Challenges and the Dashboard view's report card. For all challenges it is
  also the Calendar tab's *Reports* mode, shown in place without the back bar (`embedded = true`).
- **Leads to**: `TimeStatsRoute` of a single challenge.
- **Screenshots**: custom range –
  [web](../store-screenshots/web/premium/13-stats.png) ·
  [Android](../store-screenshots/android/premium/13-stats.png) ·
  [iPhone](../store-screenshots/ios/premium/13-stats.png) ·
  [iPad](../store-screenshots/ios-ipad/premium/13-stats.png).

## UserRoute

- **Parameters**: `id` of the user.
- **Composable**: `ProfileScreen` inside a `Scaffold` with a back bar (in `App.kt`). **ViewModel**: `ProfileViewModel`.
- **Shows**: someone's public profile – it looks the same as the own Profile tab.
- **Leads to**: `ChallengeRoute`.

## SettingsRoute

- **Composable**: `ui/screens/settings/SettingsScreen.kt` (+ `ThemeSetting.kt`, `CurrencySetting.kt`,
  `SyncSetting.kt`, `ClockifyImportSetting.kt`, `support/AdFreeSetting.kt`). **ViewModel**: `ProfileViewModel` +
  `SettingsActions`; the Sync section has its own `SyncViewModel`.
- **Shows**: name and picture, theme (incl. Individualised colours), currency of earnings, reminders, ads and
  privacy options, Sync (see below), backup export/import, Clockify import and merge, contact and legal pages, the admin board (admins),
  deleting all data, and "Main view" (Tabs / Dashboard) on desktop and web (`MainViewSetting.kt`, see below).
- **Leads to**: `SupportRoute`, `ContactRoute`, `AdminRoute`, `IntroRoute(replay = true)` ("How Challengor works").

### Sync section

`SyncSetting.kt` + `SyncViewModel.kt` (state builder `syncUiState(...)`, unit-tested), backed by
`container.sync` (`data/sync/SyncEngine.kt`). The data format and merge rules are in
[3.6 Sync](03-data-model.md#36-sync-between-devices).

- **Not connected**: one button per connector of the platform (`rememberSyncConnectors()`, unsupported ones hidden).
  "Choose folder" on desktop, Android, iOS and in Chrome or Edge (the system or browser folder picker).
  **Connect OneDrive** and **Connect Google Drive** on every platform, each only when its client id is set up
  ([Cloud sync setup](sync-cloud-setup.md)); they open the cloud's login and link that account. Without any
  supported connector the section says sync isn't available there yet.
- **First connect**: an empty folder connects at once. A folder with other devices' data asks first:
  **Merge (recommended)** / **Use the folder's data** (replaces this device's data, sample challenges stay) / **Cancel**.
- **Connected**: where it syncs to, the status line ("Synced 12:04", "Offline…", "Update the app to sync with …"),
  **Sync now** (if access was lost it first asks again: the browser's folder prompt after a reload, or the cloud's
  login when it ran out), **Disconnect** (asks; optional "Also delete this device's file"; local data always stays),
  the content choice **Text only** / **Text + photos & videos** (stored as `sync_media`; labelled "coming soon" until
  a media `SyncExtension` exists; `MediaSync` is plugged in by default) with the line "Photos and videos use more space
  in your cloud. Work recordings sync between phones only.", **This device's name** (text field + Save; trimmed, at most 40 characters, blank =
  the platform default) and the device list (name, platform, last written).
- **"Is <name> you?"** (`ProfileMergePrompt.kt`, shown over the whole app while logged in and synced): another device
  uses a different profile. **Merge into one profile** (if both profiles hold data, the user picks which one stays,
  with names and item counts) / **Keep separate** (remembered) / **Not now** (asks again after the next start).
  See [3.6 Sync](03-data-model.md#36-sync-between-devices).
- **"New: sync your devices"** (`ui/components/WhatsNewPrompt.kt`, shown once over the whole app): explains sync in
  four short lines. **Set up sync** opens Settings scrolled to this section (`SettingsRoute(section = "SYNC")`);
  **Not now** closes it for good. Skipped on the very first start (it shows on the next one), when sync isn't
  available on the device, when sync is already on, and in screenshot demos. Stored per device in Settings
  `whats_new_seen`; for a later feature, change `WHATS_NEW_SYNC`.
- **Delete all my data** and **Import backup** ask one more thing while sync is on, because other devices would send
  their data back: **Disconnect and delete on this device** / **Delete everywhere** (profiles stay), and
  **Disconnect and restore** / **Restore and sync** (the backup is merged with the other devices' data; newer wins).
- One info line: synced files contain all data, including password hashes, in the chosen folder or cloud.
- With **Text + photos & videos**, the status line shows file progress ("Uploading photos 3/40", "Downloading
  previews 1/12"). Photos, profile pictures and collage videos then also show on the web (stored in the browser's
  private files); adding new ones there stays off ("Photos are available in the app"). Details:
  [3.6 Sync](03-data-model.md#36-sync-between-devices).

## SupportRoute

- **Composable**: `ui/screens/support/SupportScreen.kt` in a `Scaffold`. **ViewModel**: `SupportViewModel` (`entitlements`).
- **Shows**: why connecting with others isn't there yet and how to help pay for it: a tip (one-time purchase) or the
  monthly ad-free subscription.
- **Platforms**: purchases on Android (Google Play Billing) and iOS (StoreKit 2); elsewhere "Purchases are not
  available yet".
- **Screenshots**: (free version) [Android](../store-screenshots/android/free/08-support-ad-free.png) ·
  [iPhone](../store-screenshots/ios/free/08-support-ad-free.png) ·
  [iPad](../store-screenshots/ios-ipad/free/08-support-ad-free.png) ·
  [web](../store-screenshots/web/free/08-support-ad-free.png).

## ContactRoute

- **Composable**: `ui/screens/contact/ContactScreen.kt` in a `Scaffold`; texts in `LegalTexts.kt`.
- **Shows**: contact details, Impressum and privacy policy (Datenschutzerklärung) on one page.

## AdminRoute

- **Composable**: `ui/screens/admin/AdminBoardScreen.kt`. **ViewModel**: `AdminViewModel` (`store`).
- **Shows**: the admin board – only for `Role.ADMIN`; `App.kt` shows nothing for other users.

## Routes without a screen yet

`LandingRoute`, `LoginRoute` and `RegisterRoute` are declared in `Routes.kt` and have composables
(`LandingScreen`, `LoginScreen`, `RegisterScreen`), but they are not in the NavHost: accounts and login come with the
server. Until then `WelcomeScreen` creates a local profile.

## Dashboard view (OverviewScreen)

Not a route: a layout of the home screen. `ui/screens/overview/OverviewScreen.kt` shows the day at a glance on one
page instead of the tabs.

- **When**: `AppPreferences.mainView == MainView.DASHBOARD`, on desktop or web (`isDesktopOrWeb`), and the window is at
  least `OVERVIEW_MIN_WIDTH_DP` (1000dp) wide. The rule is `resolveHomeLayout()` in `overview/HomeLayout.kt`; otherwise
  the usual tabs show. Phones never see the setting.
- **Shell**: `DashboardScreen` keeps the top bar ("Dashboard"), the FAB and the snackbar; the rail shows
  Dashboard / Explore / Profile.
- **Shows**: a challenge search across the top (`SearchField` + its own `ExploreViewModel`, results in a dropdown);
  below it three columns: Today with the day arrows (shares the shell's `TodayViewModel`), the calendar's week
  (`CalendarView` with its own key, so the Calendar tab keeps its view), and the tracker (same `tracker-$userId`
  ViewModel as the tab) above a "This week" report card (`ReportSummary` in `overview/ReportSummary.kt`: hours,
  earnings when billable, top 3 challenges).
- **Leads to**: `ChallengeRoute` (search result, Today), `TimeStatsRoute` ("Open full report", tracker).
- **Tests**: `HomeLayoutTest`, `ReportSummaryTest`, `MainViewPreferenceTest`, `MainViewSettingTest`.

## Floating elements (above every screen)

| Element | File | Leads to |
|---|---|---|
| `RecordingBubble` | `ui/components/worklapse/` | `WorkLapseRoute` when a recording is stopped |
| `WorkLapseLeftovers` | `ui/components/worklapse/` | `WorkLapseRoute` after finishing a cut-off recording |
| `ClockifyMergeOffer` | `ui/screens/settings/ClockifyImportSetting.kt` | – (one-time "Merge / Not now" dialog) |
| `BadgeCelebrationHost` | `ui/components/gamification/` | – |
