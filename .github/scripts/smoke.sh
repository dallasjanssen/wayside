#!/usr/bin/env bash
# Start-up check on a real Android system (emulator): install the APK, open Wayside's screens, and fail if it
# closes. Added after 3.1.2, which compiled fine but closed at start on every phone.
# Every adb call has a time limit, so a stuck command fails the check instead of hanging the build.
set -u
APK=$(ls Wayside-*.apk | head -1)
PKG=com.dallas.wayside
a() { timeout 90 adb "$@"; }
echo "Installing $APK"
a install -r -g "$APK" || { echo "::error::Install failed"; exit 1; }
a logcat -c
fail=0
# Waits for a line in the app's log, 60 s at most (the first start on a fresh emulator can be slow).
logged() { for _ in $(seq 1 60); do a logcat -d -v raw -s "$1:*" | grep -q "$2" && return 0; sleep 1; done; return 1; }
check() {
  local what="$1"
  sleep 8
  if ! a shell pidof "$PKG" >/dev/null; then echo "::error::Wayside is not running after opening $what"; fail=1; fi
  if a logcat -d -b crash | grep -q "$PKG"; then echo "::error::Wayside crashed after opening $what"; fail=1; fi
}
# Wayside's launcher entries (Wayside and Wayside TV).
acts=$(a shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | tr -d '\r' | grep "^ *$PKG/" | tr -d ' ')
[ -z "$acts" ] && acts=$(a shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$PKG" | tr -d '\r' | grep "$PKG/" | tr -d ' ')
[ -z "$acts" ] && { echo "::error::No launcher entry found"; exit 1; }
echo "Launcher entries: $acts"
first=$(echo "$acts" | head -1)
for act in $acts; do
  a shell am force-stop "$PKG"
  a shell am start -n "$act" >/dev/null
  check "$act"
done
# A second cold start of the main entry (first-run screens are done by now).
a shell am force-stop "$PKG"
a shell am start -n "$first" >/dev/null
check "a second start"
# The car screen, built off-screen (no Android Auto on the emulator): it must build without errors.
a shell am force-stop "$PKG"
a logcat -c
a shell am start -n "$PKG/app.wayside.CarSelfTestActivity" >/dev/null
logged WaysideCarTest "OK\|FAIL"; sleep 2
if a logcat -d -b crash | grep -q "$PKG"; then echo "::error::The car screen crashed while being built"; fail=1; fi
if ! a logcat -d -s WaysideCarTest:I | grep -q "WaysideCarTest: OK"; then echo "::error::The car screen did not report OK"; a logcat -d -s WaysideCarTest:* | tail -20; fail=1; fi
# "Fix with Shizuku" (Android 15+): run the app's own command with a computer's rights (what Shizuku gives), tap Update,
# and check Android recorded both things Android Auto looks at.
if [ "$(a shell getprop ro.build.version.sdk | tr -d '\r')" -ge 35 ]; then
  a shell input keyevent KEYCODE_WAKEUP; a shell wm dismiss-keyguard; a shell input keyevent KEYCODE_HOME
  a shell am start -n "$PKG/app.wayside.CarSelfTestActivity" --ez installer true >/dev/null; logged WaysideInstaller "^am start"
  cmd=$(a logcat -d -v raw -s WaysideInstaller:I | grep '^am start' | tail -1 | tr -d '\r')
  echo "Installer command: $cmd"
  a shell "$cmd"
  for i in 1 2 3 4 5 6; do
    sleep 6
    a shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    xy=$(a shell cat /sdcard/ui.xml | tr '>' '\n' | grep -iE 'text="(update|install|update anyway|install anyway)"' | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | tail -1 | grep -oE '[0-9]+' | tr '\n' ' ')
    set -- $xy
    [ $# -eq 4 ] && { echo "Tapping the installer's button"; a shell input tap $((($1+$3)/2)) $((($2+$4)/2)); }
    a shell dumpsys package "$PKG" | grep -q "installerPackageName=com.android.vending" && break
  done
  rec=$(a shell dumpsys package "$PKG" | grep -E "installerPackageName|initiatingPackageName" | tr -d '\r'); echo "$rec"
  echo "$rec" | grep -q "installerPackageName=com.android.vending" && echo "$rec" | grep -q "initiatingPackageName=com.google.android.packageinstaller" \
    || { echo "::error::The reinstall wasn't recorded the way Android Auto needs"; a shell cat /sdcard/ui.xml | grep -oE 'text="[^"]+"' | head -20; a logcat -d | grep -E "InstallStart|InstallRepository|InstallStaging|InstallLaunch" | tail -20; fail=1; }
fi
echo "---- crash log ----"; a logcat -d -b crash | tail -60
echo "---- Wayside log ----"; a logcat -d | grep -iE "wayside|AndroidRuntime" | tail -80
if [ $fail -ne 0 ]; then exit 1; fi
echo "Wayside starts and stays open."
