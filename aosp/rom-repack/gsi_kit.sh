#!/bin/bash
# FutureOS - GSI kit WITHOUT WSL (Git Bash only). See README.md, "GSI without WSL".
#
# A test kit, not a product: the GSI is signed with the PUBLIC AOSP test keys (README.md, "keys").
#   - the GSI is flashed to system_a as it is (fastboot takes raw or sparse images),
#   - the newest release of every FutureOS app is downloaded and checked now (fetch_apps.py), and
#     installed after first boot with adb. The apps keep the release signature: with any other
#     signature the phone would refuse every later update, and the apps would refuse each other.
# So no debugfs, no ext4 requirement, no WSL, no keys, and the phone does not have to be connected.
# Nothing is flashed here.
#
#   GSI=/c/futureos-rom/gsi/system-squeak-arm64-ab-vanilla.img.xz bash aosp/rom-repack/gsi_kit.sh
# env: ROM (default /c/futureos-rom, or /d/futureos-rom if that exists), GSI_SHA256 (optional: stop on another file)
set -euo pipefail
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
if [ -z "${ROM:-}" ]; then [ -d /d/futureos-rom ] && ROM=/d/futureos-rom || ROM=/c/futureos-rom; fi
: "${GSI:?set GSI=<path to the GSI .img or .img.xz>}"
KIT="$ROM/FutureOS-gsi-kit"
win() { if command -v cygpath >/dev/null; then cygpath -m "$1"; else echo "$1"; fi; }   # C:/... for native programs
PY=$(command -v python || command -v python3) || { echo "חסר Python"; exit 1; }
[ -f "$GSI" ] || { echo "לא נמצא קובץ GSI: $GSI"; exit 1; }
# restore_stock.bat flashes straight from ..\backup\images (no 3GB copy); it must be complete
for p in system_a product_a vendor_a; do
  grep -q " $p.img\$" "$ROM/backup/images/SHA256SUMS" 2>/dev/null && [ -s "$ROM/backup/images/$p.img" ] \
    || { echo "אין גיבוי שלם של המערכת המקורית ($ROM/backup/images/$p.img), ולכן אין דרך חזרה. עוצר"; exit 1; }
done
mkdir -p "$KIT/images"
rm -f "$KIT/VERSION.txt"   # until everything below passed this is not a kit; flash_gsi.bat checks for it

echo "== FutureOS apps: the newest releases, checked"
"$PY" "$(win "$HERE/fetch_apps.py")" "$(win "$KIT/apps")" --cache "$(win "$ROM/apk-cache")"

echo "== GSI image"
IMG="$KIT/images/system_a.img"
if [ -n "${GSI_SHA256:-}" ] && [ "$(sha256sum "$GSI" | awk '{print $1}')" != "$GSI_SHA256" ]; then
  echo "קובץ ה-GSI לא תואם ל-GSI_SHA256"; exit 1
fi
id="$(basename "$GSI") $(stat -c '%s %Y' "$GSI")"
if [ "$(cat "$KIT/images/BASE.txt" 2>/dev/null)" != "$id" ]; then
  rm -f "$IMG" "$KIT/images/BASE.txt"
  # Git for Windows ships a native (mingw) xz: with MSYS_NO_PATHCONV it needs a Windows path
  case "$GSI" in *.xz) xz -dc "$(win "$GSI")" > "$IMG" ;; *) cp "$GSI" "$IMG" ;; esac \
    || { rm -f "$IMG"; echo "פתיחת ה-GSI נכשלה (אין מקום בכונן, או שהקובץ פגום)"; exit 1; }
  [ -s "$IMG" ] || { echo "ה-GSI ריק"; exit 1; }
  (cd "$KIT/images" && sha256sum system_a.img > SHA256SUMS)
  echo "$id" > "$KIT/images/BASE.txt"
fi
magic=$(od -An -tx4 -N4 "$IMG" | tr -d ' ')
echo "   $(stat -c %s "$IMG") bytes, $( [ "$magic" = ed26ff3a ] && echo sparse || echo raw )"

rm -f "$KIT/defaults.txt"   # older kits replayed the phone's settings, which pointed at other apps
cp "$HERE"/kit-gsi/*.bat "$HERE"/kit-gsi/*.ps1 "$KIT/"
for f in "$KIT"/*.bat "$KIT"/*.ps1; do sed -i 's/\r$//; s/$/\r/' "$f"; done   # cmd goto/labels break on LF-only files
{ echo "FutureOS GSI kit $(date '+%Y-%m-%d %H:%M')  TEST ONLY, NOT FOR SALE (public AOSP platform key)"
  echo "base: $id"; echo "base sha256: $(awk '{print $1}' "$KIT/images/SHA256SUMS")"
  echo "repo: $(git -C "$(win "$REPO")" rev-parse --short HEAD)"
  echo "apps:"; awk -F'\t' '{printf "  %-16s %s\n", $1, $3}' "$KIT/apps/apps.tsv"; } > "$KIT/VERSION.txt"
echo "== הערכה מוכנה: $(win "$KIT")   (שום דבר לא נצרב)"
