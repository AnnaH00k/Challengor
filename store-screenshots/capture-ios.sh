#!/bin/zsh
# Store screenshots on an iOS simulator, from a Debug build of iosApp.
# Usage: store-screenshots/capture-ios.sh <simulator udid> <output folder, e.g. ios or ios-ipad> [--no-seed]
# See README.md.
set -e
cd "$(dirname "$0")"
UDID=$1
OUT=$2
BUNDLE=tech.hookin.challengor
DERIVED=${DERIVED:-/tmp/challengor-screenshots-dd}
LOG=$(mktemp)

xcrun simctl boot $UDID 2>/dev/null || true
xcrun simctl bootstatus $UDID -b >/dev/null
if [[ -z "$SKIP_BUILD" ]]; then
  xcodebuild -project ../iosApp/iosApp.xcodeproj -scheme iosApp -configuration Debug \
    -destination "platform=iOS Simulator,id=$UDID" -derivedDataPath $DERIVED CODE_SIGNING_ALLOWED=NO build -quiet
fi
xcrun simctl install $UDID $DERIVED/Build/Products/Debug-iphonesimulator/Challengor.app
xcrun simctl status_bar $UDID override --time 9:41 --batteryState charged --batteryLevel 100 \
  --wifiBars 3 --cellularMode active --cellularBars 4 --dataNetwork wifi

# Starts the app with demo arguments and waits until the demo is ready and the screen has settled.
launch() { # <ad free YES|NO> <route> [extra args...]
  local adfree=$1 route=$2; shift 2
  xcrun simctl terminate $UDID $BUNDLE 2>/dev/null || true
  : > $LOG
  # The console stays attached in the background, so the app's output reaches $LOG.
  xcrun simctl launch --console-pty $UDID $BUNDLE \
    -demo_ad_free $adfree -demo_ads placeholder -screenshot_route $route "$@" > $LOG 2>&1 &
  CONSOLE=$!
  # The console now and then misses the line; after 2 minutes the screen check below decides alone.
  local n=0
  until grep -q "ChallengorDemo: ready" $LOG || (( ++n > 60 )); do sleep 2; done
  # The plain loading screen compresses to a tiny PNG; wait until the app has drawn its screen.
  until xcrun simctl io $UDID screenshot --type=png $LOG.png >/dev/null 2>&1 && (( $(stat -f %z $LOG.png) > 150000 )); do sleep 2; done
  sleep ${SETTLE:-6}
}

shot() { # <ad free YES|NO> <route> <file>
  [[ -n "$ONLY" && " $ONLY " != *" $2 "* ]] && return
  launch $1 $2
  xcrun simctl io $UDID screenshot --type=png "$3" >/dev/null 2>&1
  kill $CONSOLE 2>/dev/null || true
  echo "$3: $(sips -g pixelWidth -g pixelHeight "$3" | tail -2 | awk '{print $2}' | paste -sd x -)"
}

# A fresh year of the demo user "Mia" (photos, collage video, work timelapse).
# The seeder uses the stock photos and clip in demo-media/ (see its CREDITS.md) instead of drawn pictures.
if [[ "$3" != "--no-seed" ]]; then
  DOCS="$(xcrun simctl get_app_container $UDID $BUNDLE data)/Documents"
  mkdir -p "$DOCS" && rm -rf "$DOCS/demo-media" && cp -R demo-media "$DOCS/demo-media"
  launch NO today -seed_demo YES; kill $CONSOLE 2>/dev/null || true
fi

for mode in ${=MODES:-free premium}; do
  adfree=$([[ $mode == premium ]] && echo YES || echo NO)
  dir=$OUT/$mode
  mkdir -p $dir
  shot $adfree today $dir/01-today.png
  shot $adfree challenge $dir/02-challenge-journey.png
  shot $adfree focus $dir/03-focus-recording.png
  shot $adfree worklapse $dir/04-work-timelapse.png
  shot $adfree streak $dir/05-streak-freezes.png
  shot $adfree share $dir/06-share-card.png
  shot $adfree moments $dir/07-moments.png
  if [[ $mode == free ]]; then shot $adfree support $dir/08-support-ad-free.png; fi
done

xcrun simctl status_bar $UDID clear
rm -f $LOG $LOG.png
