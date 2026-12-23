#!/usr/bin/env bash
# הקלטות מסך אמיתיות של FutureOS לסרטוני השיווק: כל קובץ ב-flows/*.flow הוא קטע הקלטה נפרד (<שם>.mp4).
# שורות בקובץ: launch <package> | k <KEY> [שניות] | s <שניות> | home | text <טקסט>
# שימוש: record-flows.sh <apk-dir> <out-dir>
set -uo pipefail
APKS="$1"; OUT="$2"; DIR="$(cd "$(dirname "$0")" && pwd)"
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
adb shell settings put global window_animation_scale 1
adb shell settings put global transition_animation_scale 1
adb shell settings put global animator_duration_scale 1
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000

for f in "$APKS"/*.apk; do
  case "$(basename "$f")" in FutureLauncher*|FutureUI*) continue ;; esac
  r=$(adb install -r -g "$f" 2>&1) && echo "installed $(basename "$f")" || echo "::warning::install failed $(basename "$f"): $(echo "$r" | tail -1)"
done
adb install -r -g "$APKS/FutureUI-release.apk" && \
  adb shell settings put secure enabled_accessibility_services com.future.futureui/com.future.futureui.statusbar.service.StatusBarAccessibilityService && \
  adb shell settings put secure accessibility_enabled 1
adb shell appops set com.future.futureui SYSTEM_ALERT_WINDOW allow
adb install -r -g "$APKS/FutureLauncher-release.apk"
adb shell cmd package set-home-activity com.future.futurelauncher/.MainActivity
# אפליקציות ברירת המחדל של FutureOS (בלי חלון "אפליקציית SMS ברירת מחדל"), והמקלדת של FutureOS
adb shell cmd role add-role-holder android.app.role.SMS com.future.messages 0 || true
adb shell cmd role add-role-holder android.app.role.DIALER com.future.dialer 0 || true
adb shell ime enable com.future.keyboard/.KeyboardService || true
adb shell ime set com.future.keyboard/.KeyboardService || true

# אנשי קשר לדוגמה (שמות כלליים, מספרים לא אמיתיים), כדי שהמסכים לא יהיו ריקים
n=0
for c in "אמא:0501111111" "אבא:0502222222" "סבתא רחל:0503333333" "יונתן:0524444444" "נועה:0545555555" "הרב משה:0526666666"; do
  n=$((n+1)); name="${c%%:*}"; num="${c##*:}"
  adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s: --bind account_name:s:" >/dev/null 2>&1
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$n --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$name'" >/dev/null 2>&1
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$n --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$num --bind data2:i:2" >/dev/null 2>&1
done
now=$(( $(date +%s) * 1000 ))
for m in "0501111111:מה שלומך? מתי אתה מגיע הביתה?" "0524444444:נפגשים בשבע בבית מדרש" "0545555555:תודה רבה!"; do
  adb shell "content insert --uri content://sms/inbox --bind address:s:${m%%:*} --bind body:s:'${m#*:}' --bind date:l:$now --bind read:i:1" >/dev/null 2>&1
  now=$((now - 3600000))
done

adb shell input keyevent KEYCODE_HOME
sleep 8
adb exec-out screencap -p > "$OUT/home.png"

for flow in "$DIR"/flows/*.flow; do
  name="$(basename "$flow" .flow)"
  if [ -n "${ONLY:-}" ] && ! echo "$name" | grep -Eq "$ONLY"; then continue; fi
  adb shell input keyevent KEYCODE_HOME; sleep 2.5
  echo "::group::flow $name"
  adb shell screenrecord --size 640x960 --bit-rate 16000000 --time-limit 170 "/sdcard/$name.mp4" &
  REC=$!
  sleep 1.5
  pkgs=()
  while read -r cmd a b <&3 || [ -n "${cmd:-}" ]; do
    case "$cmd" in
      ''|'#'*) ;;
      launch) pkgs+=("$a"); adb shell monkey -p "$a" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 2.5 ;;
      k) adb shell input keyevent "KEYCODE_$a"; sleep "${b:-0.7}" ;;
      s) sleep "$a" ;;
      home) adb shell input keyevent KEYCODE_HOME; sleep 1.5 ;;
      text) adb shell input text "$a"; sleep 1 ;;
    esac
  done 3< "$flow"
  sleep 1.5
  adb shell pkill -INT screenrecord; wait $REC; sleep 2
  adb pull "/sdcard/$name.mp4" "$OUT/$name.mp4" && adb shell rm "/sdcard/$name.mp4"
  adb exec-out screencap -p > "$OUT/$name-end.png"
  for p in "${pkgs[@]}"; do adb shell am force-stop "$p"; done
  echo "::endgroup::"
done
ls -la "$OUT"
