#!/usr/bin/env bash
# הקלטת מסך אמיתית של FutureOS על אמולטור 640x960, 320dpi, בעברית, עם האנימציות האמיתיות (לסרטוני השיווק).
# שימוש: record-flow.sh <apk-dir> <out-dir>
# מתקין את אפליקציות ה-release, את מסך הבית (FutureLauncher) ואת שורת המצב (FutureUI), ומקליט ניווט במקשים בלבד.
set -uo pipefail
APKS="$1"; OUT="$2"
mkdir -p "$OUT"

wait_boot() {
  for _ in $(seq 1 90); do
    if [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && adb shell pm path android >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
}

adb root >/dev/null 2>&1 && sleep 3
adb wait-for-device
adb shell setprop persist.sys.locale he-IL
adb shell stop; sleep 2; adb shell start
sleep 20; wait_boot
adb shell wm size 640x960
adb shell wm density 320
# האנימציות האמיתיות של המערכת (לא מכבים אותן כמו בצילומי המסך)
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000

# קודם האפליקציות, אחר כך מסך הבית: הפריסה הראשונה של מסך הבית נבנית מהאפליקציות המותקנות
for f in "$APKS"/*.apk; do
  case "$(basename "$f")" in FutureLauncher*|FutureUI*) continue ;; esac
  adb install -r -g "$f" >/dev/null 2>&1 && echo "installed $(basename "$f")" || echo "::warning::install failed $(basename "$f")"
done
adb install -r -g "$APKS/FutureUI-release.apk" && \
  adb shell settings put secure enabled_accessibility_services com.future.futureui/com.future.futureui.statusbar.service.StatusBarAccessibilityService && \
  adb shell settings put secure accessibility_enabled 1
adb shell appops set com.future.futureui SYSTEM_ALERT_WINDOW allow
adb install -r -g "$APKS/FutureLauncher-release.apk"
adb shell cmd package set-home-activity com.future.futurelauncher/.MainActivity
adb shell input keyevent KEYCODE_HOME
sleep 8
adb exec-out screencap -p > "$OUT/home.png"

key() { adb shell input keyevent "KEYCODE_$1"; sleep "${2:-0.9}"; }

# הקלטה בקצב של טלפון אמיתי: מסך הבית, לוח השנה, מעבר בין ימים, חזרה, המדריך למשתמש, גלילה וחזרה לבית
FLOW="${FLOW:-calendar_guide}"
adb shell screenrecord --size 640x960 --bit-rate 16000000 --time-limit 40 /sdcard/flow.mp4 &
REC=$!
sleep 1.5
key DPAD_DOWN 0.5; key DPAD_DOWN 0.7
key DPAD_CENTER 1.8
key DPAD_LEFT 0.45; key DPAD_LEFT 0.45; key DPAD_DOWN 0.45; key DPAD_LEFT 0.9
key BACK 1.2
key DPAD_LEFT 0.7
key DPAD_CENTER 1.8
key DPAD_DOWN 0.45; key DPAD_DOWN 0.45; key DPAD_DOWN 0.45; key DPAD_DOWN 0.9
key BACK 1.2
key DPAD_UP 0.5; key DPAD_LEFT 0.5; key DPAD_LEFT 1.5
sleep 4
adb shell pkill -INT screenrecord; wait $REC; sleep 2
adb pull /sdcard/flow.mp4 "$OUT/flow.mp4"
adb exec-out screencap -p > "$OUT/end.png"
ls -la "$OUT"
