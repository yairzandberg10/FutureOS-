#!/usr/bin/env bash
# בדיקת מסך הנעילה של FutureUI על אמולטור, במקשים: נעילה, חיוג חירום מתוך מסך הקוד, חזרה לנעילה
# ביציאה ממנו, ופתיחה בקוד הנכון. ואימון GPS של Fitness ממשיך כשירות קדמי.
# שימוש: lock-smoke.sh <futureui.apk> <futureui-test.apk> <fitness.apk> <out-dir>
set -uo pipefail
UI_APK="$1"; TEST_APK="$2"; FIT_APK="$3"; OUT="$4"
mkdir -p "$OUT"
SVC=com.future.futureui/com.future.futureui.statusbar.service.StatusBarAccessibilityService
failed=0

dump() {
  adb shell dumpsys window windows > "$OUT/$1-windows.txt" 2>&1
  adb shell dumpsys activity activities > "$OUT/$1-activities.txt" 2>&1
  adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null
}
# חלון הנעילה הוא החלון היחיד של FutureUI שמסומן SECURE בגובה מלא
lock_shown() {
  adb shell dumpsys window windows | tr -d '\r' | awk '
    /^  Window #/ { mine = /com\.future\.futureui/ }
    mine && /SECURE/ { found = 1 }
    END { exit !found }'
}
in_emergency() { adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q "EmergencyDialer"; }
not() { ! "$@"; }
expect() { # שם, ואז התנאי. עד 15 שניות.
  local name="$1"; shift
  for _ in $(seq 1 15); do if "$@"; then echo "OK    $name"; dump "$name"; return 0; fi; sleep 1; done
  echo "::error::lock smoke: $name"; dump "$name"; failed=1
  # ה-artifact לא תמיד נגיש: העיקר גם ביומן
  grep -E "ResumedActivity|mFocusedApp" "$OUT/$name-activities.txt" | head -4
  grep -E "Window #|fl=.*SECURE" "$OUT/$name-windows.txt" | grep -A1 futureui | head -12
  adb logcat -d | grep -E " (LockScreen|LockPin) *:|EmergencyDialer|FATAL|ActivityTaskManager: START" | tail -15
  return 1
}
# מקלדת וירטואלית ב-uinput: מקש "אמיתי" מבחינת המערכת. input keyevent לא עובר במסנן המקשים של
# שירות הנגישות, ומסך הנעילה מקבל מקשים רק משם. קודים של לינוקס (Generic.kl): 169 = CALL.
declare -A CODE=([1]=2 [2]=3 [3]=4 [4]=5 [9]=10 [CALL]=169)
start_keypad() {
  rm -f /tmp/keypad; mkfifo /tmp/keypad
  adb shell uinput - < /tmp/keypad > "$OUT/uinput.txt" 2>&1 &
  exec 3> /tmp/keypad
  echo '{"id":1,"command":"register","name":"Smoke keypad","vid":6353,"pid":11330,"bus":"usb","configuration":[{"type":100,"data":[1]},{"type":101,"data":[2,3,4,5,6,7,8,9,10,11,28,102,103,105,106,108,139,158,169]}]}' >&3
  sleep 4
  adb shell getevent -pl | grep -A3 "Smoke keypad" || { echo "::error::lock smoke: no virtual keypad"; cat "$OUT/uinput.txt"; }
}
press() {
  for k in "$@"; do
    echo "{\"id\":1,\"command\":\"inject\",\"events\":[1,${CODE[$k]},1,0,0,0]}" >&3; sleep 0.15
    echo "{\"id\":1,\"command\":\"inject\",\"events\":[1,${CODE[$k]},0,0,0,0]}" >&3; sleep 0.5
  done
}

adb wait-for-device
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 600000
adb install -r -g "$UI_APK" && adb install -r -t "$TEST_APK" || exit 1
adb logcat -c
adb shell am instrument -w -e class com.future.futureui.LockSetupTest com.future.futureui.test/androidx.test.runner.AndroidJUnitRunner | tee "$OUT/setup.txt"
grep -q "^OK (1 test)" "$OUT/setup.txt" || { echo "::error::lock smoke: PIN setup"; exit 1; }

adb shell settings put secure enabled_accessibility_services "$SVC"
adb shell settings put secure accessibility_enabled 1
expect 1-locked-when-service-starts lock_shown
start_keypad
adb shell cmd package query-activities --brief -a android.intent.action.DIAL_EMERGENCY
press 9; sleep 1
press CALL
expect 2-emergency-dialer-opens in_emergency
expect 3-lock-makes-room not lock_shown
sleep 3; expect 4-emergency-dialer-stays in_emergency
adb shell input keyevent KEYCODE_HOME
expect 5-home-locks-again lock_shown
press 1 2 3 4
expect 6-right-code-unlocks not lock_shown
adb shell input keyevent KEYCODE_SLEEP; sleep 2; adb shell input keyevent KEYCODE_WAKEUP
expect 7-screen-off-locks lock_shown
press 4 3 2 1; sleep 2
expect 8-wrong-code-stays-locked lock_shown
press 1 2 3 4
expect 9-unlocks-after-a-wrong-code not lock_shown

adb install -r -g "$FIT_APK" || failed=1
adb shell am start -W -n com.future.fitness/.MainActivity >/dev/null
exec 3>&-
adb root >/dev/null 2>&1; sleep 3; adb wait-for-device
adb shell am startservice -n com.future.fitness/.location.WorkoutService
sleep 2
workout_runs() { adb shell dumpsys activity services com.future.fitness | tr -d '\r' | grep -q "isForeground=true"; }
expect 10-workout-service-in-foreground workout_runs

adb logcat -d > "$OUT/logcat.txt"
if grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -E "Process: com\.future\."; then echo "::error::lock smoke: a FutureOS app crashed"; failed=1; fi
exit $failed
