#!/bin/bash
# FutureOS - GSI kit WITHOUT WSL (Git Bash only). See README.md, "GSI without WSL".
#
# Same idea as GSI mode in update_rom.sh (a test-keys Android 12 GSI as the AOSP base, FutureOS
# system apps re-signed with the AOSP test platform key), but nothing is written into the image:
#   - the GSI is flashed to system_a as it is (fastboot takes raw or sparse images),
#   - the FutureOS apps are installed after first boot with adb. A /data app signed with the
#     platform key gets every signature permission (STATUS_BAR_SERVICE, INTERNAL_SYSTEM_WINDOW...)
#     exactly like a priv-app does; only "privileged"-only permissions need /system/priv-app.
# So no debugfs, no ext4 requirement, no WSL.
#
# Read-only on the phone: the test-key check loop-mounts the GSI read-only on the phone (root)
# because Windows cannot read ext4, and the current defaults are recorded. Nothing is flashed here.
#
#   GSI=/c/futureos-rom/gsi/system-squeak-arm64-ab-vanilla.img.xz bash aosp/rom-repack/gsi_kit.sh
# env: ROM (default /c/futureos-rom, or /d/futureos-rom if that exists), KEYS, SKIP_KEYCHECK=1
set -euo pipefail
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && pwd)"
REPO="$(cd "$HERE/../.." && pwd)"
if [ -z "${ROM:-}" ]; then [ -d /d/futureos-rom ] && ROM=/d/futureos-rom || ROM=/c/futureos-rom; fi
: "${GSI:?set GSI=<path to the GSI .img or .img.xz>}"
KEYS="${KEYS:-$ROM/keys/aosp-testkey}"
KIT="$ROM/FutureOS-gsi-kit"
ADB="${ADB:-/c/Users/yairz/AppData/Local/Android/Sdk/platform-tools/adb.exe}"
BT=$(ls -d /c/Users/yairz/AppData/Local/Android/Sdk/build-tools/*/ | sort -V | tail -1)
APKSIGNER="$(cygpath -w "$BT/apksigner.bat")"
apksigner() { cmd /c "$APKSIGNER" "$@"; }   # /c, not //c: MSYS_NO_PATHCONV passes it verbatim
[ -f "$KEYS/platform.pk8" ] && [ -f "$KEYS/platform.x509.pem" ] || { echo "missing AOSP test key in $KEYS"; exit 1; }
[ -d "$ROM/backup/apps" ] || { echo "no phone backup in $ROM/backup (run 01_dump.sh first)"; exit 1; }
mkdir -p "$KIT/images" "$KIT/apps"

echo "== GSI image"
IMG="$KIT/images/system_a.img"
id="$(basename "$GSI") $(stat -c '%s %Y' "$GSI")"
if [ "$(cat "$KIT/images/BASE.txt" 2>/dev/null)" != "$id" ]; then
  rm -f "$IMG"
  # Git for Windows ships a native (mingw) xz: with MSYS_NO_PATHCONV it needs a Windows path
  case "$GSI" in *.xz) xz -dc "$(cygpath -m "$GSI")" > "$IMG" ;; *) cp "$GSI" "$IMG" ;; esac
  [ -s "$IMG" ] || { echo "unpack failed (disk full?)"; exit 1; }
  (cd "$KIT/images" && sha256sum system_a.img > SHA256SUMS)
  echo "$id" > "$KIT/images/BASE.txt"
fi
magic=$(od -An -tx4 -N4 "$IMG" | tr -d ' ')
echo "   $(stat -c %s "$IMG") bytes, $( [ "$magic" = ed26ff3a ] && echo sparse || echo raw )"

echo "== is the GSI signed with the AOSP test platform key? (read-only loop mount on the phone)"
want=$(openssl x509 -in "$(cygpath -m "$KEYS/platform.x509.pem")" -outform DER | sha256sum | awk '{print $1}')
if [ "${SKIP_KEYCHECK:-0}" != 1 ]; then
  [ "$magic" != ed26ff3a ] || { echo "sparse image: cannot loop-mount it; check by hand or SKIP_KEYCHECK=1"; exit 1; }
  T=/data/local/tmp/fosgsi
  "$ADB" shell "su -c 'rm -rf $T; mkdir -p $T/m; chmod 777 $T'" </dev/null
  "$ADB" push "$(cygpath -w "$IMG")" "$T/system.img" >/dev/null </dev/null
  "$ADB" shell "su -c 'mount -t ext4 -o loop,ro $T/system.img $T/m || mount -t erofs -o loop,ro $T/system.img $T/m;
    f=\$(ls $T/m/system/framework/framework-res.apk $T/m/framework/framework-res.apk 2>/dev/null | head -1);
    cp \$f $T/fres.apk; chmod 644 $T/fres.apk;
    grep -hE \"^ro.(system.)?build.(version.release|tags|type|fingerprint)=\" $T/m/system/build.prop $T/m/build.prop 2>/dev/null;
    umount $T/m'" </dev/null | tr -d '\r' | sed 's/^/   /'
  "$ADB" pull "$T/fres.apk" "$(cygpath -w "$KIT/fres.apk")" >/dev/null </dev/null
  "$ADB" shell "su -c 'rm -rf $T'" </dev/null
  got=$(apksigner verify --print-certs "$(cygpath -w "$KIT/fres.apk")" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1 | tr -d '\r')
  rm -f "$KIT/fres.apk"
  echo "   framework-res $got"
  echo "   test key      $want"
  [ "$got" = "$want" ] || { echo "GSI is NOT signed with the AOSP test platform key. Use a test-keys GSI."; exit 1; }
  echo "   OK: platform signing will give FutureOS the system signature permissions"
fi

echo "== FutureOS apps (from the phone backup), platform ones re-signed with the test key"
platform=" $(awk -F'\t' '!/^#/ && $4=="platform"{print $3}' "$REPO/aosp/tree/apps.tsv" | tr -d '\r' | tr '\n' ' ') "
rm -rf "$KIT/apps"; mkdir -p "$KIT/apps"
for d in "$ROM/backup/apps"/*/; do
  pkg=$(basename "$d")
  [ "$pkg" = com.android.sistemui ] && continue   # the old FutureUI copy (apps.tsv), not installed
  mkdir -p "$KIT/apps/$pkg"; cp "$d"*.apk "$KIT/apps/$pkg/"
  if [[ "$platform" == *" $pkg "* ]]; then
    for a in "$KIT/apps/$pkg"/*.apk; do
      apksigner sign --key "$(cygpath -w "$KEYS/platform.pk8")" --cert "$(cygpath -w "$KEYS/platform.x509.pem")" "$(cygpath -w "$a")" >/dev/null
      rm -f "$a.idsig"
    done
    echo "   platform $pkg"
  else echo "   app      $pkg"; fi
done
(cd "$KIT/apps" && ls -d */ | tr -d / > ORDER.txt)

echo "== current defaults on the phone (replayed by install_apps.bat after the wipe)"
# roles are not recorded: the stock holders (another launcher, Google Dialer) do not exist on the GSI.
# install_apps.ps1 sets the FutureOS ones, the same as config_defaultDialer/Sms in aosp/tree.
"$ADB" shell 'echo "a11y=$(settings get secure enabled_accessibility_services)"; echo "ime=$(settings get secure default_input_method)"' \
  </dev/null | tr -d '\r' > "$KIT/defaults.txt"
sed 's/^/   /' "$KIT/defaults.txt"

cp "$HERE"/kit-gsi/*.bat "$HERE"/kit-gsi/*.ps1 "$KIT/"
for f in "$KIT"/*.bat "$KIT"/*.ps1; do sed -i 's/\r$//; s/$/\r/' "$f"; done   # cmd goto/labels break on LF-only files
# restore_stock.bat flashes straight from ..\backup\images (no 3GB copy); it must be complete
for p in system_a product_a vendor_a; do grep -q " $p.img\$" "$ROM/backup/images/SHA256SUMS" 2>/dev/null \
  || { echo "backup/images/$p.img missing from SHA256SUMS - no way back, refusing"; exit 1; }; done
{ echo "FutureOS GSI kit $(date '+%Y-%m-%d %H:%M')"; echo "base: $id"; echo "repo: $(git -C "$(cygpath -m "$REPO")" rev-parse --short HEAD)"; } > "$KIT/VERSION.txt"
echo "== kit ready: $(cygpath -w "$KIT")   (nothing was flashed)"
