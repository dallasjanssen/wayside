#!/usr/bin/env bash
# Car screen sizes: builds Wayside's car screen at the sizes, densities and margins real cars use (taken from the
# car_session_start sizes, Dec 2026) and checks sidebar buttons, taps, swipes and home tiles at each one
# (CarSelfTestActivity). Pictures and a summary come out as the "car-screens" artifact. Any FAIL fails the job.
set -u
APK=$(ls Wayside-*.apk | head -1)
PKG=com.dallas.wayside
a() { timeout 90 adb "$@"; }
mkdir -p grid
a root >/dev/null; sleep 3
a install -r -g "$APK"
a shell settings put system system_locales en-US >/dev/null 2>&1
a logcat -G 8M >/dev/null 2>&1
a logcat -c
# name width height dpi [margins l,t,r,b in dp] [Android Auto free area l,t,r,b in px]
cases=(
  "800x400-120 800 400 120" "800x400-180 800 400 180"
  "800x480-120 800 480 120" "800x480-180 800 480 180"
  "800x374-120 800 374 120" "800x374-180 800 374 180"
  "720x448-120 720 448 120" "720x448-180 720 448 180"
  "852x400-120 852 400 120" "852x400-180 852 400 180"
  "702x711-160 702 711 160" "702x711-240 702 711 240"
  "1190x460-160 1190 460 160" "1190x460-240 1190 460 240"
  "1190x700-160 1190 700 160" "1190x700-240 1190 700 240"
  "1280x600-160 1280 600 160" "1280x600-240 1280 600 240"
  "1280x720-160 1280 720 160" "1280x720-240 1280 720 240"
  "1344x696-213 1344 696 213" "1344x696-320 1344 696 320"
  "1680x816-240 1680 816 240" "1680x816-360 1680 816 360"
  "1785x690-240 1785 690 240" "1785x690-360 1785 690 360"
  "1824x612-240 1824 612 240" "1824x612-360 1824 612 360"
  "1920x720-240 1920 720 240" "1920x720-360 1920 720 360"
  "2400x720-240 2400 720 240" "2400x720-360 2400 720 360"
  "1920x1080-240 1920 1080 240" "1920x1080-360 1920 1080 360"
  "1058x1339-213 1058 1339 213" "1058x1339-320 1058 1339 320"
  "865x1920-240 865 1920 240" "865x1920-360 865 1920 360"
  "cupra-margin100 1344 696 213 100,0,0,0"
  "cupra-margin100-big 1344 696 320 100,0,0,0"
  "800x480-margin100 800 480 160 100,0,0,0"
  "800x400-margins50 800 400 180 50,50,50,50"
  "1344x696-sidepanel 1344 696 213 0,0,0,0 0,0,900,696"
  "1680x816-sidepanel 1680 816 240 0,0,0,0 18,148,1137,783"
  "1920x720-bottombar 1920 720 240 0,0,0,0 0,0,1920,620"
  "1280x720-sidepanel-margin 1280 720 160 60,0,0,0 400,0,1280,720"
)
# Only this machine's share of the sizes (PART of PARTS).
PART=${PART:-0}; PARTS=${PARTS:-1}; mine=()
for i in "${!cases[@]}"; do [ $((i % PARTS)) -eq "$PART" ] && mine+=("${cases[$i]}"); done
cases=("${mine[@]}")
# Opens the test screen and waits until the app has reported on it (20 s at most), then lets it close. A start that
# Android dropped because the last one was still closing is tried once more; a crash still fails the check below.
run() {
  local what="$1"; shift
  for try in 1 2; do
    a shell am start -W -n "$PKG/app.wayside.CarSelfTestActivity" "$@" >/dev/null
    for _ in $(seq 1 40); do a logcat -d -s WaysideGrid:* | grep -q " $what: " && { sleep 1; return; }; sleep 0.5; done
    echo "No report from $what (try $try)"
  done
}
for c in "${cases[@]}"; do
  set -- $c
  extra=()
  [ -n "${5:-}" ] && extra+=(--eia margins "$5")
  [ -n "${6:-}" ] && extra+=(--eia area "$6")
  run "$1" --es name "$1" --ei w "$2" --ei h "$3" --ei dpi "$4" "${extra[@]}"
done
# Pictures of the main screens, to look at.
scenes=""
[ "$PART" -eq 0 ] && for s in "home 1280 720 160" "home-full 1280 720 160" "home-full-escape 1920 1080 240" "home-full-short 800 400 180" "home-full-tall 702 711 160" "music 1280 720 160" "clock 1280 720 160"; do
  set -- $s; scene=${1%-escape}; scene=${scene%-short}; scene=${scene%-tall}
  run "scene-$1" --es name "$1" --es scene "$scene" --ei w "$2" --ei h "$3" --ei dpi "$4"; scenes="$scenes $1"
done
a pull "/sdcard/Android/data/$PKG/files/grid/." grid/ >/dev/null 2>&1 || echo "::warning::No pictures"
a logcat -d -s WaysideGrid:* | grep -oE "[^ ]+: (OK|FAIL).*" > grid/summary.txt
echo "---- crashes ----"; a logcat -d -b crash | tail -40
cat grid/summary.txt
fail=0
for s in $scenes; do [ -s "grid/scene-$s.png" ] || { echo "::error::No picture of $s"; fail=1; }; done
if a logcat -d -b crash | grep -q "$PKG"; then echo "::error::The car screen crashed"; fail=1; fi
for c in "${cases[@]}"; do set -- $c
  grep -q "^$1: OK" grid/summary.txt || { echo "::error::Car screen $1: $(grep "^$1:" grid/summary.txt || echo 'no result')"; fail=1; }
done
exit $fail
