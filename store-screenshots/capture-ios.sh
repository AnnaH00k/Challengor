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

# Every screen: number, route and file name (see README.md).
SCREENS=(
  01:today:01-today
  02:challenge:02-challenge-journey
  03:focus:03-focus-recording
  04:worklapse:04-work-timelapse
  05:streak:05-streak-freezes
  06:share:06-share-card
  07:moments:07-moments
  08:support:08-support-ad-free
  09:calendar:09-calendar
  10:tracker:10-tracker
  11:explore:11-explore
  12:create:12-create
  13:stats:13-stats
  14:done:14-done
)
# The App Store takes at most 10 per set.
STORE_PREMIUM=(01 02 03 04 05 09 10 12 13 14)
STORE_FREE=(01 02 03 04 09 10 12 13 14 08)
# Premium also takes the screens the framed store pictures need (frames/pictures.json), so they never fall back to Android shots.
FRAMES_EXTRA=(06 07 11)
route_of() { for s in $SCREENS; do [[ ${s%%:*} == $1 ]] && { echo ${${s#*:}%%:*}; return; }; done; }
name_of() { for s in $SCREENS; do [[ ${s%%:*} == $1 ]] && { echo ${s##*:}; return; }; done; }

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

shot() { # <ad free YES|NO> <nn> <file>
  local route=$(route_of $2)
  [[ -n "$ONLY" && " $ONLY " != *" $route "* ]] && return
  launch $1 $route
  xcrun simctl io $UDID screenshot --type=png "$3" >/dev/null 2>&1
  kill $CONSOLE 2>/dev/null || true
  echo "$3: $(sips -g pixelWidth -g pixelHeight "$3" | tail -2 | awk '{print $2}' | paste -sd x -)"
}

# Four fresh years of the demo user "Charlotte" (photos, collage video, work timelapse).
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
  [[ -z "$ONLY" ]] && rm -f $dir/*.png(N)
  if [[ $mode == premium ]]; then set=($STORE_PREMIUM $FRAMES_EXTRA); else set=($STORE_FREE); fi
  for nn in $set; do shot $adfree $nn $dir/$(name_of $nn).png; done
done

xcrun simctl status_bar $UDID clear
rm -f $LOG $LOG.png
