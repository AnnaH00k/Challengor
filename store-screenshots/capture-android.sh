#!/bin/zsh
# Store screenshots on a running Android emulator or device with the debug build installed.
# Usage: store-screenshots/capture-android.sh [--no-seed]
# See README.md.
set -e
cd "$(dirname "$0")"
PKG=tech.hookin.challengor
ACTIVITY=$PKG/.MainActivity

# Starts the app with demo extras and waits until the demo is ready and the screen has settled.
launch() { # <ad free true|false> <route> [extra args...]
  local adfree=$1 route=$2; shift 2
  adb logcat -c
  adb shell am start -S -n $ACTIVITY --ez demo_ad_free $adfree --es demo_ads placeholder --es screenshot_route $route "$@" >/dev/null
  until adb logcat -d -s System.out | grep -q "ChallengorDemo: ready"; do sleep 2; done
  # The plain loading screen compresses to a tiny PNG; wait until the app has drawn its screen.
  until adb exec-out screencap -p > "$TMP_SHOT" && (( $(stat -f %z "$TMP_SHOT") > 60000 )); do sleep 2; done
  sleep ${SETTLE:-8}
}

TMP_SHOT=$(mktemp)

shot() { # <ad free true|false> <route> <file>
  [[ -n "$ONLY" && " $ONLY " != *" $2 "* ]] && return
  launch $1 $2
  adb exec-out screencap -p > "$3"
  echo "$3: $(sips -g pixelWidth -g pixelHeight "$3" | tail -2 | awk '{print $2}' | paste -sd x -)"
}

# 1080 x 2160 (2:1, within Google Play's limits), clean status bar.
adb shell wm size 1080x2160
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 0941
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e fully true
demo network -e mobile hide
demo notifications -e visible false
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
# Focus mode hides the system bars; skip Android's one-time "Viewing full screen" hint.
adb shell settings put secure immersive_mode_confirmations confirmed

# A fresh year of the demo user "Mia" (photos, collage video, work timelapse). Takes a few minutes on an emulator.
# The seeder uses the stock photos and clip in demo-media/ (see its CREDITS.md) instead of drawn pictures.
if [[ "$1" != "--no-seed" ]]; then
  adb shell rm -rf /data/local/tmp/demo-media
  adb push demo-media /data/local/tmp/demo-media >/dev/null
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'rm -rf files/demo-media && cp -r /data/local/tmp/demo-media files/'"
  adb shell rm -rf /data/local/tmp/demo-media
  launch false today --ez seed_demo true
fi

for mode in ${=MODES:-free premium}; do
  adfree=$([[ $mode == premium ]] && echo true || echo false)
  dir=android/$mode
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

demo exit
adb shell wm size reset
