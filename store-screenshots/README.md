# Store screenshots

Screenshots for Google Play and the App Store, of the free version (with ads) and the premium
(ad-free) version. All of them show the demo user "Mia" and her year of use (`DemoData`). The
debug-only launch options below create that data and open each screen directly. Release builds
ignore them.

```
android/{free,premium}/NN-name.png   1080 x 2160, Pixel 9 Pro emulator
ios/{free,premium}/NN-name.png       1320 x 2868, iPhone 17 Pro Max simulator (6.9")
ios-ipad/{free,premium}/NN-name.png  2064 x 2752, iPad Pro 13-inch simulator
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

## Demo media

`demo-media/` holds the pictures the demo is seeded with: stock photos for the progress photos
(`photos/<theme>/`, one folder per `DemoData.PhotoTheme`), the profile picture (`avatar.jpg`), and
the frames of a stock clip for the work timelapse (`worklapse/`). The avatar is a frame of that
clip, so "Mia" is the same person in both. `demo-media/CREDITS.md` lists the source and licence
of each file (Unsplash and Pexels, free for commercial use, no watermark).

The capture scripts copy the folder into the app's files (`files/demo-media` on Android,
`Documents/demo-media` on iOS) before seeding. Without it, the seeder falls back to the drawn
pictures of `DemoPainter`. To change a picture, replace or add a `.jpg` (about 1080 px on the long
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
screencap -p`. When it is done, it resets the size and leaves demo mode.

### iOS

```sh
store-screenshots/capture-ios.sh <iPhone 17 Pro Max udid> ios
store-screenshots/capture-ios.sh <iPad Pro 13-inch udid> ios-ipad
```

`xcrun simctl list devices` shows the udids. The script builds `iosApp` (Debug) with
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
