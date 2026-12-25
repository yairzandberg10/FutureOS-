#!/bin/bash
# FutureOS - rebuild the flashable system_a with the NEWEST release of every app (Git Bash on this PC).
# Run after ANY app update:   bash aosp/rom-repack/update_rom.sh
#
# Source of each app: the newest signed release on GitHub, checked (fetch_apps.py). Never the phone
# backup or a local build: those are old, and what is in the image must be what the phones update from.
# A missing, unsigned or mismatched app stops the build and the kit stays as it was.
# Then: gen_privapp.py -> 02_build_system.sh -> 03_verify.sh (WSL) -> kit images\ + SHA256SUMS + VERSION.txt.
# Never touches the phone. The permission list still comes from the backup (01_dump.sh APPS_ONLY=1 refreshes it).
set -euo pipefail
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
ROM=/d/futureos-rom
KIT="$ROM/FutureOS-flash"
STAGE="$ROM/stage"
# GSI mode (aosp/rom-repack/README.md, "GSI"): GSI=<path to a test-keys Android 12 GSI> uses it
# as the base instead of the stock system_a, and writes a separate kit (FutureOS-gsi-flash).
if [ -n "${GSI:-}" ]; then
  KIT="$ROM/FutureOS-gsi-flash"
  source "$(cd "$(dirname "$0")" && pwd)/gsi_prepare.sh"
fi
WSLW=//wsl.localhost/Ubuntu/root/fos-work
[ -s "$ROM/backup/permissions.txt" ] || { echo "אין $ROM/backup/permissions.txt. להריץ קודם APPS_ONLY=1 bash $HERE/01_dump.sh"; exit 1; }

echo "== newest release of every app, checked"
rm -rf "$STAGE"; mkdir -p "$STAGE"
python "$(cygpath -m "$HERE/fetch_apps.py")" "$(cygpath -m "$STAGE/apps")" --cache "$(cygpath -m "$ROM/apk-cache")"
awk -F'\t' '{printf "%s\t%s\t%s\n", $2, $3, $4}' "$STAGE/apps/apps.tsv" > "$STAGE/sources.tsv"
rm -f "$STAGE/apps/apps.tsv" "$STAGE/apps/SHA256SUMS"   # only app folders go into the image

wsl -d Ubuntu -u root -- bash -c "rm -rf /root/fos-work/apps /root/fos-work/sysfiles /root/fos-work/out && mkdir -p /root/fos-work && chmod 777 /root/fos-work"
[ -n "${GSI:-}" ] && gsi_prepare   # base image; with GSI_SYSTEMUI=future also the overlay

echo "== privapp allowlist + touch exclusion"
python "$(cygpath -w "$HERE/gen_privapp.py")" "$(cygpath -w "$STAGE/apps")" "$(cygpath -w "$ROM/backup/permissions.txt")" "$(cygpath -w "$STAGE/sysfiles")" >/dev/null
[ -d "$STAGE/overlay" ] && cp -r "$STAGE/overlay" "$STAGE/sysfiles/overlay"

echo "== copy into WSL"
cp -r "$STAGE/apps" "$STAGE/sysfiles" "$WSLW/"
for s in 02_build_system.sh 03_verify.sh mount_ro.sh; do cp "$HERE/$s" "$WSLW/$s"; done
if [ -z "${GSI:-}" ] && [ "$(cat "$WSLW/BASE.txt" 2>/dev/null)" != stock ]; then   # a GSI run left its base here
  cp "$ROM/backup/images/system_a.img" "$WSLW/system_a.orig.img"
  cp "$ROM/backup/images/SHA256SUMS" "$WSLW/SHA256SUMS"
  echo stock > "$WSLW/BASE.txt"
fi
mkdir -p "$KIT/images"

echo "== build + verify (WSL)"
wsl -d Ubuntu -u root -- bash -c "cd /root/fos-work && sed -i 's/\r$//' *.sh && bash 02_build_system.sh >/dev/null && bash 03_verify.sh | tee out/verify.log | tail -4"
grep -q "ALL CHECKS PASSED" "$WSLW/out/verify.log" || { echo "VERIFY FAILED - kit not changed"; exit 1; }

echo "== publish to kit"
prev=$(sed -n 's/^version: //p' "$KIT/VERSION.txt" 2>/dev/null || echo 2)
ver=$((prev + 1))
cp "$WSLW/out/images/system_a.img" "$KIT/images/system_a.img.new"
exp=$(awk '{print $1}' "$WSLW/out/images/SHA256SUMS")
got=$(sha256sum "$KIT/images/system_a.img.new" | awk '{print $1}')
[ "$exp" = "$got" ] || { rm -f "$KIT/images/system_a.img.new"; echo "copy hash mismatch - kit not changed"; exit 1; }
mv -f "$KIT/images/system_a.img.new" "$KIT/images/system_a.img"
echo "$exp  system_a.img" > "$KIT/images/SHA256SUMS"
cp "$WSLW/out/build.log" "$WSLW/out/verify.log" "$KIT/"
rm -rf "$KIT/sysfiles"; cp -r "$STAGE/sysfiles" "$KIT/sysfiles"
mkdir -p "$KIT/scripts"; cp "$HERE"/*.sh "$HERE"/*.py "$KIT/scripts/"
{ echo "version: $ver"; echo "built: $(date '+%Y-%m-%d %H:%M')"; echo "sha256: $exp"; echo "apps (package, version, sha256):"
  sed 's/^/  /' "$STAGE/sources.tsv"; } > "$KIT/VERSION.txt"
wsl -d Ubuntu -u root -- bash -c "rm -f /root/fos-work/out/images/system_a.img"   # C: is nearly full
echo "== done: FutureOS v$ver -> $KIT\\images\\system_a.img"
