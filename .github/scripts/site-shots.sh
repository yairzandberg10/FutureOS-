#!/usr/bin/env bash
# צילומי מסך אמיתיים של FutureOS לאתר (640x960, עברית), עם תוכן לדוגמה: ספרייה קטנה של ספרים אמיתיים,
# בית ועבודה שמורים בניווט, ושיחת הודעות עם שמות ומספרים מומצאים.
# כל קובץ ב-site-shots/*.flow: launch <package> | k <KEY> [שניות] | s <שניות> | home | shot <שם>
# אחרי כל k נשמר גם צילום <flow>-NN.png, כדי שאפשר יהיה לבחור את הרגע הנכון.
# שימוש: site-shots.sh <apk-dir> <sefaria.db> <out-dir>
set -uo pipefail
APKS="$1"; LIB="$2"; OUT="$3"; DIR="$(cd "$(dirname "$0")" && pwd)"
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
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell settings put system time_12_24 24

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
adb shell cmd role add-role-holder android.app.role.SMS com.future.messages 0 || true
adb shell cmd role add-role-holder android.app.role.DIALER com.future.dialer 0 || true
adb shell ime enable com.future.keyboard/.KeyboardService || true
adb shell ime set com.future.keyboard/.KeyboardService || true

echo "::group::contacts and messages"
add_contact() {
  adb shell "content insert --uri content://com.android.contacts/raw_contacts --bind account_type:n: --bind account_name:n:" >/dev/null 2>&1
  local id
  id=$(adb shell "content query --uri content://com.android.contacts/raw_contacts --projection _id" | grep -oE '_id=[0-9]+' | tail -1 | cut -d= -f2)
  [ -z "$id" ] && { echo "::warning::no raw contact id for $1"; return; }
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'$1'"
  adb shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$2 --bind data2:i:2"
}
add_contact "נועה כהן" 0545550101
add_contact "יונתן לוי" 0525550102
add_contact "אמא" 0505550103
add_contact "הרב משה" 0525550104
# הודעות נכנסות דרך המודם של האמולטור (כמו SMS אמיתי), כך ש-Messages כאפליקציית ברירת המחדל שומרת אותן בעצמה.
# (content insert ל-content://sms לא נשמר באמולטור הזה.)
sms_in() { adb emu sms send "$1" "$2" || echo "::warning::sms send failed"; sleep 4; }
sms_in 0505550103 "תזכור לקנות חלות לשבת"
sms_in 0525550102 "השיעור מתחיל בשמונה וחצי"
sms_in 0525550104 "שבוע טוב. ניפגש ביום שלישי אחרי מנחה"
sms_in 0545550101 "היי, אתה מגיע היום לשיעור?"
sms_in 0545550101 "תביא את הספר של אבא"
sms_in 0545550101 "שמרתי לך מקום בשורה השנייה"
sleep 5
adb shell "content query --uri content://sms --projection address:body:thread_id" | head -20
echo "::endgroup::"

echo "::group::navigation: home and work"
adb shell monkey -p com.future.navigation -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 10
adb shell am force-stop com.future.navigation; sleep 2
NDB=/data/data/com.future.navigation/databases
adb shell ls -la $NDB
mkdir -p nav
for x in navigation.db navigation.db-wal navigation.db-shm; do adb pull "$NDB/$x" nav/ 2>/dev/null || true; done
python3 - nav/navigation.db <<'PY'
import sqlite3, sys
c = sqlite3.connect(sys.argv[1])
cols = [r[1] for r in c.execute("PRAGMA table_info(saved_places)")]
print("saved_places columns:", cols)
c.execute("DELETE FROM saved_places")
rows = [
    ("בית", "רחוב יפו 97, ירושלים", 31.7853, 35.2121, 1, 0, 0),
    ("עבודה", "רחוב הברזל 30, תל אביב", 32.1086, 34.8389, 0, 1, 0),
    ("הכותל המערבי", "הכותל המערבי, ירושלים", 31.7767, 35.2345, 0, 0, 1),
    ("בית הספר", "רחוב הנביאים 54, ירושלים", 31.7840, 35.2205, 0, 0, 1),
]
c.executemany("INSERT INTO saved_places(label,address,lat,lon,isHome,isWork,isFavorite) VALUES (?,?,?,?,?,?,?)", rows)
c.commit()
c.execute("PRAGMA wal_checkpoint(TRUNCATE)")
print(c.execute("SELECT * FROM saved_places").fetchall())
c.close()
PY
owner=$(adb shell stat -c %U $NDB | tr -d '\r')
adb shell rm -f $NDB/navigation.db-wal $NDB/navigation.db-shm
adb push nav/navigation.db $NDB/navigation.db
adb shell chown "$owner:$owner" $NDB/navigation.db
adb shell restorecon $NDB/navigation.db
# המיקום: התחנה המרכזית בירושלים
adb emu geo fix 35.2033 31.7890 || true
echo "::endgroup::"

echo "::group::sfarim library"
SDIR=/sdcard/Android/data/com.future.sfarim/files
adb shell monkey -p com.future.sfarim -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
adb shell am force-stop com.future.sfarim
# הקובץ נכתב ישירות לאחסון שמתחת ל-/sdcard, עם הבעלים של תיקיית האפליקציה, כדי שהאפליקציה תוכל לקרוא אותו
LDIR=/data/media/0/Android/data/com.future.sfarim/files
adb shell mkdir -p $LDIR
adb push "$LIB" $LDIR/sefaria.db
own=$(adb shell stat -c %u:%g $LDIR | tr -d '\r')
adb shell chown "$own" $LDIR/sefaria.db
adb shell chmod 660 $LDIR/sefaria.db
adb shell ls -lan $LDIR
adb shell ls -la $SDIR
echo "::endgroup::"

adb shell input keyevent KEYCODE_HOME
sleep 6
adb exec-out screencap -p > "$OUT/home.png"

for flow in "$DIR"/site-shots/*.flow; do
  name="$(basename "$flow" .flow)"
  if [ -n "${ONLY:-}" ] && ! echo "$name" | grep -Eq "$ONLY"; then continue; fi
  adb shell input keyevent KEYCODE_HOME; sleep 2.5
  echo "::group::flow $name"
  n=0; pkgs=()
  while read -r cmd a b <&3 || [ -n "${cmd:-}" ]; do
    case "$cmd" in
      ''|'#'*) ;;
      launch) pkgs+=("$a"); adb shell monkey -p "$a" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 3 ;;
      k) adb shell input keyevent "KEYCODE_$a"; sleep "${b:-1.2}"; n=$((n+1)); adb exec-out screencap -p > "$OUT/$name-$(printf %02d $n)-$a.png" ;;
      s) sleep "$a" ;;
      home) adb shell input keyevent KEYCODE_HOME; sleep 1.5 ;;
      shot) adb exec-out screencap -p > "$OUT/$name-$a.png" ;;
    esac
  done 3< "$flow"
  for p in "${pkgs[@]}"; do adb shell am force-stop "$p"; done
  echo "::endgroup::"
done
ls -la "$OUT"
