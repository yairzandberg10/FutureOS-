#!/usr/bin/env bash
# Starts the second emulator (the old phone, Android 14) beside the one the workflow already runs (the new phone).
set -euo pipefail
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"
IMAGE="system-images;android-34;default;x86_64"
SM="$SDK/cmdline-tools/latest/bin/sdkmanager"; AM="$SDK/cmdline-tools/latest/bin/avdmanager"
(yes 2>/dev/null || true) | "$SM" --install "$IMAGE" >/dev/null || "$SM" --list_installed | grep -q "android-34;default"
echo no | "$AM" create avd --force -n old-phone -k "$IMAGE" -d pixel_2
nohup "$SDK/emulator/emulator" -avd old-phone -port 5570 -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot -memory 2560 -camera-back none >/tmp/old-phone.log 2>&1 &
adb -s emulator-5570 wait-for-device
for i in $(seq 120); do [ "$(adb -s emulator-5570 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
python3 -u "$(dirname "$0")/transfer_e2e.py" emulator-5570 emulator-5554 "$@"
