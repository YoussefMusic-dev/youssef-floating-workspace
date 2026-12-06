#!/bin/bash
# Launch + drive smoke test for Floating Workspace on an emulator.
# Installs, grants overlay, launches MainActivity, starts the workspace service,
# then drives the sidebar, floating windows and the tools that matter.
set -u
APK="$1"; PKG=com.youssef.floatingworkspace; ACT=com.youssef.floatingworkspace/.MainActivity
OUT=smoke-out; mkdir -p "$OUT"
fail() {
  echo "SMOKE FAIL: $1"
  adb logcat -d > "$OUT/logcat.txt" 2>&1
  adb exec-out screencap -p > "$OUT/screen.png" 2>/dev/null
  echo "RESULT=FAIL: $1" > "$OUT/result.txt"
  exit 1
}

adb wait-for-device
adb install -r -g "$APK" || fail "install failed"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow || fail "could not grant SYSTEM_ALERT_WINDOW"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell dumpsys package $PKG > "$OUT/package.txt" 2>&1
grep -q "A11ySplitService" "$OUT/package.txt" || fail "the accessibility split helper is missing from the installed app"
grep -q "BIND_ACCESSIBILITY_SERVICE" "$OUT/package.txt" || fail "the split helper is not bound to BIND_ACCESSIBILITY_SERVICE"
echo "appops: $(adb shell appops get $PKG SYSTEM_ALERT_WINDOW | tr -d '\r')"

SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/usr/local/lib/android/sdk}}"
AAPT2=$(find "$SDK/build-tools" -name aapt2 | sort | tail -1)
"$AAPT2" dump badging "$APK" > "$OUT/badging.txt" 2>&1
grep -E "^package:|^application-label:|^launchable-activity:" "$OUT/badging.txt" | tee "$OUT/label.txt"
grep -q "^application-label:'Floating Workspace'$" "$OUT/badging.txt" || fail "launcher label is not exactly 'Floating Workspace'"
ICON=$(grep -o "application-icon-640:'[^']*'" "$OUT/badging.txt" | head -1 | sed "s/.*:'//; s/'$//")
[ -n "$ICON" ] && unzip -p "$APK" "$ICON" > "$OUT/launcher-icon-from-apk.${ICON##*.}" 2>/dev/null
echo "icon resource: $ICON"

adb logcat -c
adb shell am start -W -n "$ACT" > "$OUT/start.txt" 2>&1
cat "$OUT/start.txt"
grep -q 'Status: ok' "$OUT/start.txt" || fail "am start did not report Status: ok"
sleep 8
PID=$(adb shell pidof "$PKG" | tr -d '\r')
[ -n "$PID" ] || fail "process $PKG is not alive after launch"
echo "process alive, pid $PID"
FG=$(adb shell dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -3 | tr -d '\r')
echo "$FG"
echo "$FG" | grep -q "$ACT" || fail "$ACT is not the resumed activity"
echo "launch check passed, now driving the sidebar, windows and tools"
adb logcat -c
python3 ci/drive.py || { echo "SMOKE FAIL: app drive failed"; cat "$OUT/result.txt" 2>/dev/null; exit 1; }
cat "$OUT/result.txt"
