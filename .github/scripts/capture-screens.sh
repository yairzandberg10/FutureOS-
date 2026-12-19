#!/usr/bin/env bash
# צילומי מסך אמיתיים של אפליקציה על אמולטור 640x960 בעברית (לאתר התמיכה, למדריך ולסרטונים).
# שימוש: capture-screens.sh <App> <package> <apk> <out-dir>
# רק מקשים (DPAD, OK, BACK, MENU), בלי מגע. כל צילום נשמר כ-<App>_NN.png.
set -uo pipefail
APP="$1"; PKG="$2"; APK="$3"; OUT="$4"
mkdir -p "$OUT"

wait_boot() {
  for _ in $(seq 1 90); do
    if [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && adb shell pm path android >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
}

# עברית, מימין לשמאל (צריך root באמולטור; אם לא עובד, ממשיכים באנגלית)
adb root >/dev/null 2>&1 && sleep 3
adb wait-for-device
adb shell setprop persist.sys.locale he-IL
adb shell stop; sleep 2; adb shell start
sleep 20; wait_boot
adb shell wm size 640x960
adb shell wm density 240
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true

# נתוני הדגמה (שמות ומספרים מומצאים) לאפליקציות שמציגות אנשי קשר
add_contact() {
  local name="$1" phone="$2"
  adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:" >/dev/null 2>&1
  local id
  id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | grep -oE '_id=[0-9]+' | tail -1 | cut -d= -f2)
  [ -z "$id" ] && return
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$name'" >/dev/null 2>&1
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$phone --bind data2:i:2" >/dev/null 2>&1
}
case "$APP" in
  Contact|Dialer|Messages|Assistant)
    add_contact "דנה\\ כהן" 0501234567
    add_contact "יוסי\\ לוי" 0529876543
    add_contact "רות\\ מזרחי" 0541112233 ;;
esac

adb install -r -g "$APK" || { echo "::error::install failed for $APP"; exit 1; }

n=0
shot() { n=$((n+1)); sleep "${1:-3}"; adb exec-out screencap -p > "$OUT/${APP}_$(printf %02d $n).png"; }
key() { for k in "$@"; do adb shell input keyevent "KEYCODE_$k"; sleep 0.6; done; }

launch() {
  local act
  act=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "$PKG" | tr -d '\r' | tail -1)
  if [[ "$act" != */* ]]; then
    act=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME "$PKG" | tr -d '\r' | tail -1)
  fi
  if [[ "$act" == */* ]]; then adb shell am start -W -n "$act" >/dev/null; else adb shell monkey -p "$PKG" 1 >/dev/null 2>&1; fi
}

launch
shot 6                       # המסך הראשון
key DPAD_DOWN DPAD_DOWN; shot 2
key DPAD_CENTER; shot 3      # הפריט המסומן נפתח
key BACK; sleep 1
key MENU; shot 2             # תפריט הפעולות
key BACK
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot 2
ls -la "$OUT"
