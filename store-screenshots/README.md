# Store screenshots

Screenshots for Google Play and the App Store, of the free version (with ads) and the premium
(ad-free) version. All of them show the demo user "Charlotte" and her four years of use (`DemoData`). The
debug-only launch options below create that data and open each screen directly. Release builds
ignore them.

```
android/{free,premium}/NN-name.png   1080 x 2160, Pixel 9 Pro emulator
ios/{free,premium}/NN-name.png       1320 x 2868, iPhone 17 Pro Max simulator (6.9")
ios-ipad/{free,premium}/NN-name.png  2064 x 2752, iPad Pro 13-inch simulator
web/{free,premium}/NN-name.png       1080 x 2160, Pixel 9 Pro emulator, for the website
```

| #  | Screen                                           | Route        |
|----|--------------------------------------------------|--------------|
| 01 | Today dashboard                                  | `today`      |
| 02 | Challenge page, scrolled to the journey          | `challenge`  |
| 03 | Focus mode with the work timelapse bubble        | `focus`      |
| 04 | Work timelapse player (watermarked when free)    | `worklapse`  |
| 05 | Streak sheet with 2/2 freezes                    | `streak`     |
| 06 | Share card of the whole journey                  | `share`      |
| 07 | Profile with its moments                         | `moments`    |
| 08 | Support Challengor / going ad-free (free only)   | `support`    |
| 09 | Calendar week: events, task badges, tracked time | `calendar`   |
| 10 | Tracker with a running timer and the week total  | `tracker`    |
| 11 | Explore hub, Challenges tab                      | `explore`    |
| 12 | New challenge: day plan with repeating tasks     | `create`     |
| 13 | Time statistics over a custom range              | `stats`      |
| 14 | Today, all done, with the day-complete celebration | `done`     |

The stores take fewer screenshots than there are screens, so each set is a pick (the `PLAY_*` and
`STORE_*` lists in the scripts):

| Set                  | Screens                                    |
|----------------------|--------------------------------------------|
| Google Play premium  | 01 02 03 09 10 13 12 14 (max 8)            |
| Google Play free     | 01 02 03 09 10 13 14 08 (max 8)            |
| App Store premium    | 01 02 03 04 05 09 10 12 13 14 (max 10)     |
| App Store free       | 01 02 03 04 09 10 12 13 14 08 (max 10)     |
| iOS/iPad extra       | 06 07 11 in `premium`, for the framed pictures |
| Website premium      | all but 08                                 |
| Website free         | 01 02 08                                   |

The website's JPEGs in `docs/img/` (`NN-name.jpg`, and `ads/{today,challenge,support}.jpg` with ads)
are made from the `web/` shots, about 506 px wide:

```sh
sips -Z 1012 --setProperty format jpeg --setProperty formatOptions 80 web/premium/01-today.png --out ../docs/img/01-today.jpg
```

The demo data: Charlotte has studied computer science for four years, works part time at a startup
and learns Chinese and Hindi. Today opens with three checkbox-only habits ("Morning routine", "Study
before scrolling", "Evening wind-down"), then her timed and photo challenges: "Portfolio – 6 projects"
(a day plan; `focus`, `worklapse` and `create` use it), "Marathon prep – 16 weeks" (the journey of
`challenge` and `share`), "Chinese – HSK 4", "Hindi basics", "Strong & steady" and "12 peaks with
Chico". "CS studies" and "Startup work" are tracking-only; the job is billable (€15/h as a working
student, €27/h since her promotion 18 months ago), and `tracker` runs its timer. Her colours are
custom blues and creams. There is also time without a challenge (emails, the tax return, trip
planning) and a calendar of weekly slots and one-off plans. The calendar shows the week of three days
ago, so it always has days of tracked time. The `done` screen ticks off all of today's tasks; every
other route puts today back as seeded.

## Demo media

`demo-media/` holds the pictures the demo is seeded with: stock photos for the progress photos
(`photos/<theme>/`, one folder per `DemoData.PhotoTheme`), the profile picture (`avatar.jpg`), and
the frames of a stock clip for the work timelapse (`worklapse/`). The avatar is a hiker seen from
behind, and none of the pictures shows a recognisable face: "Charlotte" is fictional and must not look
like a real person advertising the app. `demo-media/CREDITS.md` lists the source and licence
of each file (Unsplash and Pexels, free for commercial use, no watermark).

The capture scripts copy the folder into the app's files (`files/demo-media` on Android,
`Documents/demo-media` on iOS) before seeding. Without it, the seeder falls back to the drawn
pictures of `DemoPainter`. To change a picture, replace or add a `.jpg` (about 1600 px on the long
side). Timelapse frames are used in file-name order and stretched over the demo's frame count.

## Regenerating

### Android

Start the emulator, install the debug build, then run the script:

```sh
emulator -avd Pixel_9_Pro -no-snapshot-load &
./gradlew :composeApp:installDebug
store-screenshots/capture-android.sh            # add --no-seed to keep the existing demo data
```

The script sets `adb shell wm size 1080x2160` and the SystemUI demo mode (09:41, full battery and
wifi, no notifications). It seeds the demo once and then takes every shot with `adb exec-out
screencap -p`. When it is done, it resets the size and leaves demo mode. A busy emulator sometimes
kills the app while it starts, so each start gets 90 seconds (`LAUNCH_TIMEOUT`) and one retry; after
that the shot is skipped with a warning. To redo only some shots, set `ONLY` (routes) and `MODES`, e.g.
`MODES=premium ONLY="calendar done" store-screenshots/capture-android.sh --no-seed`.

### Android on Windows

`capture-android.ps1` is the same script for Windows PowerShell 5.1 (keep both in step). It takes the
same `--no-seed` switch and the same `ONLY`, `MODES`, `SETTLE` and `LAUNCH_TIMEOUT` options as
environment variables. It finds `adb` on the `PATH` or in `%LOCALAPPDATA%\Android\Sdk\platform-tools`.

```powershell
.\gradlew.bat :composeApp:installDebug
powershell -ExecutionPolicy Bypass -File store-screenshots\capture-android.ps1
$env:MODES = 'premium'; $env:ONLY = 'calendar done'
powershell -ExecutionPolicy Bypass -File store-screenshots\capture-android.ps1 --no-seed
```

PowerShell's `>` turns binary output into text, so the script saves `adb exec-out screencap -p`
through `Start-Process -RedirectStandardOutput` instead. Image sizes come from `System.Drawing`.

### iOS

```sh
store-screenshots/capture-ios.sh <iPhone 17 Pro Max udid> ios
store-screenshots/capture-ios.sh <iPad Pro 13-inch udid> ios-ipad
```

`xcrun simctl list devices` shows the udids. Build once for the iPhone, then reuse it for the iPad:
`SKIP_BUILD=1 store-screenshots/capture-ios.sh <iPad udid> ios-ipad`. In `premium` the script also takes 06, 07
and 11, which only the framed store pictures use. The script builds `iosApp` (Debug) with
`xcodebuild`, installs it, and sets `xcrun simctl status_bar ... override --time 9:41
--batteryState charged --batteryLevel 100`. It then takes every shot with `xcrun simctl io <udid>
screenshot`. Set `SKIP_BUILD=1` to reuse the last build.

### Launch options (debug builds only)

| Android intent extra           | iOS launch argument          | Effect                                                                 |
|--------------------------------|------------------------------|------------------------------------------------------------------------|
| `--ez seed_demo true`          | `-seed_demo YES`             | Replaces all data with the demo user, including drawn photos and both videos |
| `--ez demo_ad_free true/false` | `-demo_ad_free YES/NO`       | Treats the user as ad-free or not, whatever the store says, and shows store prices |
| `--es demo_ads placeholder`    | `-demo_ads placeholder`      | Shows the app's own ad spaces instead of AdMob's "Test Ad" banners     |
| `--es screenshot_route <name>` | `-screenshot_route <name>`   | Opens a screen from the table above                                    |

For example:

```sh
adb shell am start -S -n tech.hookin.challengor/.MainActivity \
  --ez demo_ad_free false --es demo_ads placeholder --es screenshot_route focus
xcrun simctl launch booted tech.hookin.challengor \
  -demo_ad_free NO -demo_ads placeholder -screenshot_route focus
```

When the demo is ready, the app prints `ChallengorDemo: ready` (to logcat on Android, to the console on
iOS). The scripts wait for this line. Focus mode has no camera in the demo, so its recording bubble
is faked and shows a frame of the demo's work timelapse.

## Store pictures (marketing frames)

`frames/` turns the screenshots into the pictures the stores show. The style is plain: each picture
names one function with a short headline and one sub-line, above one whole, upright device in a drawn
frame on a calm forest-green background. No emojis, stickers or tilted and cut-off phones. The header
has a fixed height, so the phone is the same size in every picture; keep headlines to one line.

| #  | id       | Headline               | Screen               |
|----|----------|------------------------|----------------------|
| 01 | today    | Your day at a glance   | 01-today             |
| 02 | create   | Build any challenge    | 12-create            |
| 03 | tracker  | Track your time        | 10-tracker           |
| 04 | calendar | Plan in a calendar     | 09-calendar          |
| 05 | reports  | Reports for every goal | 13-stats             |
| 06 | focus    | Focus mode             | 03-focus-recording   |
| 07 | journey  | Progress in photos     | 02-challenge-journey |
| 08 | private  | Private by design      | 07-moments           |

```
frames/pictures.json   the 8 pictures: headline, sub-line, devices
frames/compose.html    lays out one picture: compose.html?id=<picture id>&size=<android|ios|ipad>
frames/style.css       colours (brand forest green, sage) and the device frames
frames/render.ps1      renders every picture with headless Chrome or Edge (Windows)
frames/render.sh       the same on macOS
store/<size>/NN-id.png the result: android 1080 x 1920, ios 1320 x 2868, ipad 2064 x 2752
```

```powershell
powershell -ExecutionPolicy Bypass -File store-screenshots\frames\render.ps1
powershell -ExecutionPolicy Bypass -File store-screenshots\frames\render.ps1 -Sizes ios -Ids today,tracker
```

On macOS use `render.sh` (zsh, Google Chrome; keep it in step with `render.ps1`):

```sh
store-screenshots/frames/render.sh --sizes ios,ipad
store-screenshots/frames/render.sh --sizes ios --ids today,tracker
```

It flags a picture whose size is wrong or that misses a screenshot. `style.css` uses Segoe UI Variable
Display, which a Mac does not have, so use `render.sh` for previews and render the store pictures on Windows.

The iPhone and iPad pictures use the iOS and iPad shots only (all 8 screens are in `ios/premium` and
`ios-ipad/premium`), so no Android screen ends up in the App Store.

Each size takes its screenshots from the first folder in `sources` that has the file: `android/premium`,
`ios/premium` or `ios-ipad/premium`, then `web/premium`. A device can name another size's sources with
`"from": "ios"`; several devices stand side by side, upright and whole. Items with `"only": ["android"]`
are left out elsewhere, and `"sizes": { "ipad": {...} }` overrides fields for one size. Google Play takes
at most 8 pictures; there are 8.

To look at a picture in a browser, start Chrome with `--allow-file-access-from-files` (the page reads
`pictures.json`).
