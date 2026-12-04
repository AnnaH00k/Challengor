#!/bin/zsh
# Renders the store pictures of pictures.json with headless Chrome (macOS twin of render.ps1; keep both in step).
# Usage:  store-screenshots/frames/render.sh [--sizes android,ios,ipad] [--ids today,time] [--browser <path>]
# Output: store-screenshots/store/<size>/<nn>-<id>.png (nn = position in pictures.json).
set -e
FRAMES=${0:A:h}
OUT_ROOT=${FRAMES:h}/store
SIZES=android,ios,ipad
IDS=
BROWSER="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
while (( $# )); do
  case $1 in
    --sizes) SIZES=$2; shift 2 ;;
    --ids) IDS=$2; shift 2 ;;
    --browser) BROWSER=$2; shift 2 ;;
    *) echo "Unknown option $1" >&2; exit 1 ;;
  esac
done
[[ -x $BROWSER ]] || { echo "Chrome not found. Pass --browser <path>." >&2; exit 1; }

# A separate profile, so a running Chrome window does not take over the job.
PROFILE=$(mktemp -d)
trap 'rm -rf $PROFILE' EXIT

# One line per size and picture: "<size> <w> <h> <nn> <id>".
python3 -I - "$FRAMES/pictures.json" "$SIZES" "$IDS" <<'EOF' |
import json, sys
data = json.load(open(sys.argv[1], encoding="utf-8"))
ids = [i for i in sys.argv[3].split(",") if i]
for size in [s for s in sys.argv[2].split(",") if s]:
    if size not in data["sizes"]:
        sys.exit("Unknown size " + size)
    w, h = data["sizes"][size]
    for n, pic in enumerate(data["pictures"], 1):
        if not ids or pic["id"] in ids:
            print(size, w, h, "%02d" % n, pic["id"])
EOF
while read size w h nn id; do
  mkdir -p $OUT_ROOT/$size
  out=$OUT_ROOT/$size/$nn-$id.png
  rm -f $out
  "$BROWSER" --headless=new --disable-gpu --hide-scrollbars --mute-audio --no-first-run \
    --no-default-browser-check --user-data-dir=$PROFILE --allow-file-access-from-files \
    --force-device-scale-factor=1 --default-background-color=00000000 --virtual-time-budget=5000 \
    --enable-logging=stderr --v=0 --window-size=$w,$h --screenshot=$out \
    "file://$FRAMES/compose.html?id=$id&size=$size" 2> $PROFILE.log </dev/null || true
  if [[ ! -f $out ]]; then echo "WARNING $size/$id: no picture" >&2; continue; fi
  got=$(sips -g pixelWidth -g pixelHeight $out | tail -2 | awk '{print $2}' | paste -sd x -)
  flag=; [[ $got != ${w}x$h ]] && flag="  (expected ${w}x$h)"
  grep -q "missing screenshot" $PROFILE.log && flag="$flag  (missing screenshot)"
  printf "%-7s %s  %s%s\n" $size ${out:t} $got "$flag"
done
rm -f $PROFILE.log
