#!/bin/bash
# FutureOS - create the private platform key of the phones that are sold. Run ONCE, by the owner, on
# their own computer (Git Bash). Read aosp/keys/README.md first: this is option 2 there.
#
#   bash aosp/keys/new_platform_key.sh [folder for the private key]     default: ~/futureos-keys
#
# Private, stays outside the repo:  <folder>/platform.keystore
# Public, goes into the repo:       aosp/keys/platform-history.bin   the platform key vouches for the release key
#                                   aosp/keys/platform-cert.sha256   fingerprint of the platform certificate
# With the history inside an app's signature Android gives it the platform's permissions, while the app
# stays signed with the release key, so updates keep working. The platform key gets no rights of its own
# over the apps (every --set-* below is false).
set -euo pipefail
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
OUT="${1:-$HOME/futureos-keys}"
RELEASE_KS="${RELEASE_KS:-$HOME/.android/debug.keystore}"
win() { if command -v cygpath >/dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
SDK="${ANDROID_HOME:-$(win "${LOCALAPPDATA:-$HOME}")/Android/Sdk}"

[ ! -e "$HERE/platform-history.bin" ] || { echo "כבר יש מפתח פלטפורמה בריפו. מפתח חדש היה מנתק טלפונים קיימים. עוצר"; exit 1; }
[ ! -e "$OUT/platform.keystore" ] || { echo "כבר יש מפתח ב-$OUT. לא דורסים מפתח"; exit 1; }
mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
case "$OUT/" in "$REPO"/*) echo "התיקייה בתוך הריפו, והריפו ציבורי. לבחור תיקייה אחרת"; exit 1 ;; esac
case "$OUT" in *OneDrive*|*Dropbox*|*"Google Drive"*) echo "התיקייה מסונכרנת לענן. לבחור תיקייה אחרת"; exit 1 ;; esac
KEYTOOL=$(command -v keytool || ls "/c/Program Files/Android/Android Studio/jbr/bin/keytool.exe" 2>/dev/null) || { echo "לא נמצא keytool"; exit 1; }
APKSIGNER="${APKSIGNER:-$(ls -d "$SDK"/build-tools/*/apksigner.bat "$SDK"/build-tools/*/apksigner 2>/dev/null | sort -V | tail -1)}"
[ -n "$APKSIGNER" ] || { echo "לא נמצא apksigner (Android SDK build-tools)"; exit 1; }
signer() { case "$APKSIGNER" in *.bat) cmd /c "$(cygpath -w "$APKSIGNER")" "$@" ;; *) "$APKSIGNER" "$@" ;; esac; }
[ -f "$RELEASE_KS" ] || { echo "לא נמצא מפתח השחרור של האפליקציות: $RELEASE_KS"; exit 1; }

release="$("$KEYTOOL" -exportcert -keystore "$(win "$RELEASE_KS")" -storepass android -alias androiddebugkey 2>/dev/null | sha256sum | awk '{print $1}')"
[ "$release" = "$(awk '{print $1}' "$REPO/aosp/rom-repack/release-cert.sha256")" ] || { echo "המפתח במחשב הזה הוא לא המפתח שחותם את האפליקציות. עוצר"; exit 1; }

# read -s: the password is not shown, not an argument and not in the shell history
read -rsp "סיסמה חדשה למפתח (לפחות 12 תווים, לא נראית בזמן ההקלדה): " P1; echo
read -rsp "שוב: " P2; echo
[ "$P1" = "$P2" ] && [ ${#P1} -ge 12 ] || { echo "הסיסמאות שונות, או קצרות מ-12 תווים"; exit 1; }
export FOS_PLATFORM_PASS="$P1"; unset P1 P2
trap 'unset FOS_PLATFORM_PASS' EXIT

"$KEYTOOL" -genkeypair -keystore "$(win "$OUT/platform.keystore")" -storetype PKCS12 -alias platform \
  -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=FutureOS Platform" -storepass:env FOS_PLATFORM_PASS
chmod 600 "$OUT/platform.keystore"
none="--set-installed-data false --set-shared-uid false --set-permission false --set-rollback false --set-auth false"
signer rotate --out "$(win "$HERE/platform-history.bin")" \
  --old-signer --ks "$(win "$OUT/platform.keystore")" --ks-key-alias platform --ks-pass env:FOS_PLATFORM_PASS $none \
  --new-signer --ks "$(win "$RELEASE_KS")" --ks-key-alias androiddebugkey --ks-pass pass:android
"$KEYTOOL" -exportcert -keystore "$(win "$OUT/platform.keystore")" -storepass:env FOS_PLATFORM_PASS -alias platform 2>/dev/null \
  | sha256sum | awk '{print $1}' > "$HERE/platform-cert.sha256"

cat <<END

המפתח נוצר: $OUT/platform.keystore
1. להעתיק אותו לשני דיסק-און-קי ששמורים בשני מקומות. בלי המפתח אי אפשר יותר להוציא מערכת לטלפונים שנמכרו.
2. לשמור את הסיסמה במנהל סיסמאות, לא יחד עם הקובץ.
3. לא לשלוח אותו לאף אחד, לא לצ'אט, לא לענן ולא לריפו.
4. לריפו נכנסים רק שני הקבצים הציבוריים: aosp/keys/platform-history.bin ו-aosp/keys/platform-cert.sha256
END
