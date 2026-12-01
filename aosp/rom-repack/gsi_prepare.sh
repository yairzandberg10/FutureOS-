#!/bin/bash
# FutureOS - GSI mode helper for update_rom.sh (Git Bash). Sourced, not run directly.
# Puts a ready-made Android 12 GSI (TrebleDroid / LineageOS 19.1, arm64 A/B) in place of the
# stock system_a as the base image, and re-signs the FutureOS system apps with the AOSP
# *test* platform key that GSIs are built with. That gives FutureSystemUI the signature
# permissions (STATUS_BAR_SERVICE, INTERNAL_SYSTEM_WINDOW...) that the Duoqin key blocks.
# No Android build, nothing touches the phone.
#
# Inputs (env):
#   GSI            path to the GSI system image (.img, .img.xz; sparse or raw)
#   GSI_SYSTEMUI   aosp (default): GSI SystemUI stays the SystemUI - first boot, baseline test
#                  future: + FutureOSSystemOverlay, FutureSystemUI becomes the SystemUI
#   KEYS           dir with platform.pk8 + platform.x509.pem (AOSP test key)
#                  default $ROM/keys/aosp-testkey; FETCH_TESTKEY=1 downloads them from AOSP
#   OVERLAY_APK    unsigned FutureOSSystemOverlay.apk (CI artifact "gsi-overlay"), for future
# Needs from update_rom.sh: ROM STAGE WSLW HERE REPO

GSI_SYSTEMUI="${GSI_SYSTEMUI:-aosp}"
KEYS="${KEYS:-$ROM/keys/aosp-testkey}"
BT=$(ls -d "$LOCALAPPDATA"/Android/Sdk/build-tools/*/ 2>/dev/null | sort -V | tail -1)
[ -n "$BT" ] || BT=$(ls -d /c/Users/yairz/AppData/Local/Android/Sdk/build-tools/*/ | sort -V | tail -1)
APKSIGNER="$BT/apksigner.bat"

gsi_base_image() {   # GSI -> $WSLW/system_a.orig.img + SHA256SUMS (raw ext4, in WSL)
  [ -f "$GSI" ] || { echo "GSI not found: $GSI"; exit 1; }
  local id; id="gsi $(basename "$GSI") $(stat -c '%s %Y' "$GSI")"
  if [ "$(cat "$WSLW/BASE.txt" 2>/dev/null)" = "$id" ]; then echo "   base image cached: $id"; return; fi
  echo "   unpacking $(basename "$GSI") in WSL"
  cp "$GSI" "$WSLW/gsi.in"
  wsl -d Ubuntu -u root -- bash -c '
    set -e; cd /root/fos-work
    command -v simg2img >/dev/null || apt-get install -y android-sdk-libsparse-utils >/dev/null
    if xz -t gsi.in 2>/dev/null; then xz -dc gsi.in > gsi.raw; rm gsi.in; else mv gsi.in gsi.raw; fi
    if file gsi.raw | grep -qi "sparse"; then simg2img gsi.raw system_a.orig.img; rm gsi.raw; else mv gsi.raw system_a.orig.img; fi
    dumpe2fs -h system_a.orig.img >/dev/null 2>&1 || { echo "GSI is not ext4 (erofs GSIs are not supported by debugfs)"; exit 1; }
    sha256sum system_a.orig.img | sed "s/system_a.orig.img/system_a.img/" > SHA256SUMS'
  echo "$id" > "$WSLW/BASE.txt"
}

gsi_check_testkey() {   # the GSI must be signed with the same platform key we sign with
  if [ ! -f "$KEYS/platform.x509.pem" ] && [ "${FETCH_TESTKEY:-0}" = 1 ]; then
    mkdir -p "$KEYS"
    local u=https://android.googlesource.com/platform/build/+/refs/heads/android12L-release/target/product/security
    curl -fsSL "$u/platform.pk8?format=TEXT" | base64 -d > "$KEYS/platform.pk8"
    curl -fsSL "$u/platform.x509.pem?format=TEXT" | base64 -d > "$KEYS/platform.x509.pem"
  fi
  [ -f "$KEYS/platform.pk8" ] && [ -f "$KEYS/platform.x509.pem" ] || {
    echo "missing AOSP test key in $KEYS (run with FETCH_TESTKEY=1)"; exit 1; }
  wsl -d Ubuntu -u root -- bash -c 'debugfs -R "dump /system/framework/framework-res.apk /root/fos-work/fres.apk" /root/fos-work/system_a.orig.img' >/dev/null 2>&1
  local want got
  want=$(openssl x509 -in "$KEYS/platform.x509.pem" -outform DER | sha256sum | awk '{print $1}')
  got=$(cmd /c "$(cygpath -w "$APKSIGNER")" verify --print-certs "$(cygpath -w "$WSLW/fres.apk")" 2>/dev/null \
        | sed -n 's/.*certificate SHA-256 digest: //p' | head -1 | tr -d '\r')
  echo "   framework-res cert $got"
  [ "$got" = "$want" ] || { echo "GSI is NOT signed with the AOSP test platform key - platform signing would not work. Use a test-keys GSI."; exit 1; }
  echo "   GSI uses the AOSP test platform key: OK"
}

gsi_sign() {   # $1 = apk (in place)
  local w; w=$(cygpath -w "$1")
  cmd /c "$(cygpath -w "$APKSIGNER")" sign --key "$(cygpath -w "$KEYS/platform.pk8")" \
      --cert "$(cygpath -w "$KEYS/platform.x509.pem")" "$w" >/dev/null || { echo "sign failed: $1"; exit 1; }
}

gsi_prepare() {
  echo "== GSI base ($GSI_SYSTEMUI SystemUI)"
  gsi_base_image
  gsi_check_testkey
  echo "== platform-sign the system apps (aosp/tree/apps.tsv cert=platform)"
  local pkg
  for pkg in $(awk -F'\t' '!/^#/ && $4=="platform"{print $3}' "$REPO/aosp/tree/apps.tsv" | tr -d '\r'); do
    if [ -f "$STAGE/apps/$pkg/base.apk" ]; then
      for a in "$STAGE/apps/$pkg"/*.apk; do gsi_sign "$a"; done; echo "   signed $pkg"
    else echo "   (no APK for $pkg)"; fi
  done
  rm -rf "$STAGE/overlay"
  if [ "$GSI_SYSTEMUI" = future ]; then
    [ -f "${OVERLAY_APK:-}" ] || { echo "GSI_SYSTEMUI=future needs OVERLAY_APK (CI artifact gsi-overlay)"; exit 1; }
    mkdir -p "$STAGE/overlay"; cp "$OVERLAY_APK" "$STAGE/overlay/FutureOSSystemOverlay.apk"
    gsi_sign "$STAGE/overlay/FutureOSSystemOverlay.apk"; echo "   + FutureOSSystemOverlay (FutureSystemUI is the SystemUI)"
  fi
}
