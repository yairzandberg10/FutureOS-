#!/usr/bin/env bash
# Option 2 of aosp/keys/README.md, on an AOSP emulator image. The image is signed with the public AOSP
# platform key, which plays the FutureOS platform key here; a throwaway key plays the release key.
# Shows: with the platform key in the signing history the apps get the platform's permissions, the release
# key is still the signer, and the platform key itself gets no rights over the apps.
#   platform-history-test.sh <dir with Settings, FutureUI, Clock -release.apk>
set -uo pipefail
APKS="$1"; W=$(mktemp -d); BT=$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1); export APKSIGNER="$BT/apksigner"
failed=0
ok() { if [ "$2" = 0 ]; then echo "OK   $1"; else echo "::error::$1"; failed=1; fi; }
granted() { adb shell dumpsys package "$1" | tr -d '\r' | grep -q "$2: granted=true"; }
not() { ! "$@"; }

U=https://android.googlesource.com/platform/build/+/refs/heads/android12L-release/target/product/security
for f in platform.pk8 platform.x509.pem; do curl -fsSL "$U/$f?format=TEXT" | base64 -d > "$W/$f" || exit 1; done
P=$(openssl x509 -in "$W/platform.x509.pem" -outform DER | sha256sum | cut -d' ' -f1)
adb pull /system/framework/framework-res.apk "$W/fres.apk" >/dev/null
"$APKSIGNER" verify --print-certs --min-sdk-version 31 "$W/fres.apk" 2>/dev/null | grep -q "$P"; ok "the image is signed with the AOSP platform key" $?

keytool -genkeypair -keystore "$W/r.jks" -storetype PKCS12 -storepass android -alias k -dname CN=release -keyalg RSA -keysize 2048 -validity 999 2>/dev/null
keytool -exportcert -keystore "$W/r.jks" -storepass android -alias k 2>/dev/null | sha256sum | cut -d' ' -f1 > "$W/release.sha256"
echo "$P" > "$W/platform.sha256"
none="--set-installed-data false --set-shared-uid false --set-permission false --set-rollback false --set-auth false"
"$APKSIGNER" rotate --out "$W/history.bin" --old-signer --key "$W/platform.pk8" --cert "$W/platform.x509.pem" $none \
  --new-signer --ks "$W/r.jks" --ks-pass pass:android || exit 1
plain() { cp "$APKS/$1-release.apk" "$W/$1-plain.apk"; "$APKSIGNER" sign --ks "$W/r.jks" --ks-pass pass:android "$W/$1-plain.apk"; }
for a in Settings FutureUI Clock; do plain $a; done
for a in Settings FutureUI; do
  cp "$W/$a-plain.apk" "$W/$a.apk"
  HISTORY="$W/history.bin" CERT="$W/platform.sha256" RELEASE_CERT="$W/release.sha256" KS="$W/r.jks" \
    bash aosp/keys/apply_history.sh "$a" "$W/$a.apk" || exit 1
done

"$APKSIGNER" verify --print-certs --min-sdk-version 31 --max-sdk-version 32 "$W/Settings.apk"
S=com.future.settings; F=com.future.futureui
adb install -r -g "$W/Settings-plain.apk"; ok "release signature only: installs" $?
not granted $S android.permission.INSTALL_PACKAGES; ok "release signature only: no platform permissions" $?
adb install -r -g "$W/Settings.apk"; ok "update from the release signature to the one with history" $?
adb install -r -g "$W/FutureUI.apk"; ok "FutureUI with history installs" $?
for p in INSTALL_PACKAGES FORCE_STOP_PACKAGES DEVICE_POWER MANAGE_APP_OPS_MODES REBOOT; do granted $S android.permission.$p; ok "Settings has $p" $?; done
granted $F android.permission.INJECT_EVENTS; ok "FutureUI has INJECT_EVENTS" $?
adb install -r -g "$W/Clock-plain.apk" >/dev/null; granted com.future.clock $F.permission.SYSTEM_SETTINGS; ok "an app with the plain release signature still reaches FutureUI" $?

echo "-- what the platform key alone can do to the apps"
cp "$W/Clock-plain.apk" "$W/Clock-bad.apk"; "$APKSIGNER" sign --key "$W/platform.pk8" --cert "$W/platform.x509.pem" "$W/Clock-bad.apk"
not adb install -r -g "$W/Clock-bad.apk"; ok "it cannot replace an app" $?
cp "$W/Settings-plain.apk" "$W/Settings-bad.apk"; "$APKSIGNER" sign --key "$W/platform.pk8" --cert "$W/platform.x509.pem" "$W/Settings-bad.apk"
not adb install -r -g "$W/Settings-bad.apk"; ok "not even one that has it in its history" $?
adb uninstall com.future.clock >/dev/null; adb install -g "$W/Clock-bad.apk" >/dev/null
not granted com.future.clock $F.permission.SYSTEM_SETTINGS; ok "an app signed with it does not reach FutureUI" $?

adb install -r -g "$W/Settings-plain.apk"; ok "back to the release signature only" $?
granted $S android.permission.INSTALL_PACKAGES && echo "note: permissions stayed" || echo "note: an update without the history loses the platform permissions, so CI has to add it to every release"
rm -rf "$W"; exit $failed
