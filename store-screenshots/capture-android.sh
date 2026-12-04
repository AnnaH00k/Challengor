#!/bin/zsh
# Store and website screenshots on a running Android emulator or device with the debug build installed.
# Usage: store-screenshots/capture-android.sh [--no-seed]
# See README.md.
set -e
cd "$(dirname "$0")"
PKG=tech.hookin.challengor
ACTIVITY=$PKG/.MainActivity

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
# Google Play takes at most 8 per set.
PLAY_PREMIUM=(01 02 03 09 10 13 12 14)
PLAY_FREE=(01 02 03 09 10 13 14 08)
# The website: every screen ad-free, and a few with ads.
WEB_PREMIUM=(01 02 03 04 05 06 07 09 10 11 12 13 14)
WEB_FREE=(01 02 08)

# Starts the app with demo extras and waits until the demo is ready and the screen has settled.
# A busy emulator now and then kills the app while it starts ("failed to complete startup"), so each
# start gets $LAUNCH_TIMEOUT seconds (90 by default; seeding more) and one retry. Fails if both time out.
launch() { # <ad free true|false> <route> [extra args...]
  local adfree=$1 route=$2 timeout=${LAUNCH_TIMEOUT:-90} attempt deadline; shift 2
  for attempt in 1 2; do
    adb logcat -c
    adb shell am start -S -n $ACTIVITY --ez demo_ad_free $adfree --es demo_ads placeholder --es screenshot_route $route "$@" >/dev/null
    deadline=$(( SECONDS + timeout ))
    until adb logcat -d -s System.out | grep -q "ChallengorDemo: ready" || (( SECONDS > deadline )); do sleep 2; done
    # The plain loading screen compresses to a tiny PNG; wait until the app has drawn its screen.
    until { adb exec-out screencap -p > "$TMP_SHOT" && (( $(stat -f %z "$TMP_SHOT") > 60000 )) } || (( SECONDS > deadline )); do sleep 2; done
    if (( SECONDS <= deadline )); then sleep ${SETTLE:-8}; return 0; fi
    echo "warning: $route did not start within ${timeout}s (attempt $attempt)" >&2
  done
  return 1
}

TMP_SHOT=$(mktemp)

# The route and file name of screen number <nn>.
route_of() { for s in $SCREENS; do [[ ${s%%:*} == $1 ]] && { echo ${${s#*:}%%:*}; return; }; done; }
name_of() { for s in $SCREENS; do [[ ${s%%:*} == $1 ]] && { echo ${s##*:}; return; }; done; }

shot() { # <ad free true|false> <nn> <file>
  local route=$(route_of $2)
  [[ -n "$ONLY" && " $ONLY " != *" $route "* ]] && return
  launch $1 $route || { echo "warning: skipped $(name_of $2) ($1)" >&2; return 0; }
  adb exec-out screencap -p > "$3"
  echo "$(name_of $2) ($1): $(sips -g pixelWidth -g pixelHeight "$3" | tail -2 | awk '{print $2}' | paste -sd x -)"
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

# Four fresh years of the demo user "Charlotte" (photos, collage video, work timelapse). Takes a few minutes on an emulator.
# The seeder uses the stock photos and clip in demo-media/ (see its CREDITS.md) instead of drawn pictures.
if [[ "$1" != "--no-seed" ]]; then
  adb shell rm -rf /data/local/tmp/demo-media
  adb push demo-media /data/local/tmp/demo-media >/dev/null
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'rm -rf files/demo-media && cp -r /data/local/tmp/demo-media files/'"
  adb shell rm -rf /data/local/tmp/demo-media
  LAUNCH_TIMEOUT=900 launch false today --ez seed_demo true
fi

# Each screen is taken once per mode, for the website and Google Play, and copied where else it goes.
for mode in ${=MODES:-free premium}; do
  adfree=$([[ $mode == premium ]] && echo true || echo false)
  if [[ $mode == premium ]]; then web=($WEB_PREMIUM); play=($PLAY_PREMIUM); else web=($WEB_FREE); play=($PLAY_FREE); fi
  mkdir -p web/$mode android/$mode
  [[ -z "$ONLY" ]] && rm -f web/$mode/*.png(N) android/$mode/*.png(N)
  for nn in ${(u)web[@]} ${play:|web}; do
    file=$(name_of $nn).png
    shot $adfree $nn "$TMP_SHOT.png"
    [[ -f "$TMP_SHOT.png" ]] || continue
    (( ${web[(Ie)$nn]} )) && cp "$TMP_SHOT.png" web/$mode/$file
    (( ${play[(Ie)$nn]} )) && cp "$TMP_SHOT.png" android/$mode/$file
    rm -f "$TMP_SHOT.png"
  done
done

demo exit
adb shell wm size reset
