#!/usr/bin/env bash
# Two emulators and the chat between them.  two-phones.sh <touch-touch|phone-touch|phone-quiet> <apks dir> <out dir>
# "touch" = Android 14 with Google Play services, "phone" = Android 12 without them, 640x960, like the Future Phone.
set -euo pipefail
PAIR="$1"; APKS="$2"; OUT="$3"
[ "$PAIR" != phone-quiet ] || { PAIR=phone-touch; export QUIET_MINUTES=20; }
SDK="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"; HERE="$(cd "$(dirname "$0")" && pwd)"
export PATH="$SDK/platform-tools:$PATH"
SM="$SDK/cmdline-tools/latest/bin/sdkmanager"; AM="$SDK/cmdline-tools/latest/bin/avdmanager"
TOUCH="system-images;android-34;google_apis;x86_64"; PHONE="system-images;android-31;default;x86_64"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$OUT" "$ANDROID_AVD_HOME"

need=("emulator" "platform-tools" "$TOUCH"); [ "$PAIR" = phone-touch ] && need+=("$PHONE")
(yes 2>/dev/null || true) | "$SM" --install "${need[@]}" >/dev/null || true
"$SM" --list_installed 2>/dev/null | grep -E "system-images|emulator"

start() { # name image port device extra...
  local name="$1" image="$2" port="$3" device="$4"; shift 4
  echo no | "$AM" create avd --force -n "$name" -k "$image" -d "$device" >/dev/null
  nohup "$SDK/emulator/emulator" -avd "$name" -port "$port" -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -no-snapshot \
    -memory 3072 -cores 2 -camera-back none -camera-front none "$@" > "$OUT/emulator-$port.log" 2>&1 &
}
if [ "$PAIR" = phone-touch ]; then start one "$PHONE" 5554 pixel_2 -skin 640x960; else start one "$TOUCH" 5554 pixel_6; fi
start two "$TOUCH" 5556 pixel_6
sleep 15; [ "$(pgrep -fc "emulator.*-avd")" -ge 2 ] || { tail -20 "$OUT"/emulator-*.log; exit 1; }
for port in 5554 5556; do
  timeout 300 adb -s emulator-$port wait-for-device
  for _ in $(seq 150); do [ "$(adb -s emulator-$port shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
done
sleep 45  # the first minutes after a first start are busy ones
python3 -u -I "$HERE/${PAIR//-/_}.py" "$APKS" "$OUT"
