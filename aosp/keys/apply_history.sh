#!/bin/bash
# CI (release-apks.yml): put the platform key's history into the signature of the apps that need the
# platform's permissions (cert=platform in aosp/tree/apps.tsv). Does nothing until the owner creates
# the key (new_platform_key.sh) and commits the two public files. The signer stays the release key.
#
#   apply_history.sh <App> <signed apk>       env: KS (default ~/.android/debug.keystore), KS_PASS_ARG
set -euo pipefail
APP="$1"; APK="$2"
HERE="$(cd "$(dirname "$0")" && pwd)"
HISTORY="${HISTORY:-$HERE/platform-history.bin}"
CERT="${CERT:-$HERE/platform-cert.sha256}"
RELEASE_CERT="${RELEASE_CERT:-$HERE/../rom-repack/release-cert.sha256}"
awk -F'\t' -v a="$APP" '!/^#/ && $1==a && $4=="platform"{found=1} END{exit !found}' "$HERE/../tree/apps.tsv" \
  || { echo "$APP: no platform permissions needed"; exit 0; }
[ -f "$HISTORY" ] || { echo "$APP: no platform key yet, release signature only (aosp/keys/README.md)"; exit 0; }
SIGNER="${APKSIGNER:-$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -1)}"

# v3 only: every app has minSdk 31, and v1/v2 would need the platform key itself in CI.
# apksigner 33+ keeps the old key for Android 12 unless it is told that the new one starts there.
extra=(); "$SIGNER" sign --help 2>&1 | grep -q rotation-min-sdk-version && extra=(--rotation-min-sdk-version 31)
"$SIGNER" sign --ks "${KS:-$HOME/.android/debug.keystore}" --ks-pass "${KS_PASS_ARG:-pass:android}" --lineage "$HISTORY" \
  --min-sdk-version 31 --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true "${extra[@]}" "$APK"
rm -f "$APK.idsig"

# Android 12 must see the release key as the signer, or phones refuse the update
printed="$("$SIGNER" verify --print-certs --min-sdk-version 31 --max-sdk-version 32 "$APK")"
got="$(printf '%s\n' "$printed" | grep 'certificate SHA-256 digest:' | grep -viE 'lineage|stamp' | awk '{print $NF}' | sort -u || true)"
[ "$got" = "$(awk '{print $1}' "$RELEASE_CERT")" ] || { echo "::error::$APP: signer for Android 12 is '$got', not the release key"; printf '%s\n' "$printed"; exit 1; }
"$SIGNER" lineage --in "$APK" --print-certs | grep -q "certificate SHA-256 digest: $(awk '{print $1}' "$CERT")" \
  || { echo "::error::$APP: the platform key is not in the signing history"; exit 1; }
echo "$APP: release signature with platform history"
