#!/bin/bash
# FutureOS - assemble the device and vendor trees for a LineageOS 19.1 checkout.
#
#   bash aosp/tree/assemble.sh <lineage_root> --apks DIR --perms FILE
#       Copies device/qin/f22pro, device/futureos/qin and vendor/futureos into <lineage_root>,
#       with the app APKs and the generated privapp allowlist. Run on the build machine only.
#   bash aosp/tree/assemble.sh --check
#       Assembles into a temp dir without APKs and validates it (CI runs this). No Android build.
#
# Sources (one place each, no file may come from two of them):
#   aosp/platform-core/overlay/device/qin/f22pro     -> device/qin/f22pro
#   aosp/security-privacy/overlay/device/futureos/qin -> device/futureos/qin
#   aosp/ui-a11y-l10n/overlay/vendor/futureos        -> vendor/futureos
#   aosp/updates-dev-docs/overlay/vendor/futureos     -> vendor/futureos
#   aosp/tree/device, aosp/tree/vendor                -> glue: BoardConfig, device.mk, product, apps
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
AOSP="$(cd "$HERE/.." && pwd)"
REPO="$(cd "$AOSP/.." && pwd)"
PY=$(command -v python3 || command -v python)

CHECK=0
if [ "${1:-}" = "--check" ]; then
  CHECK=1; OUT=$(mktemp -d); trap 'rm -rf "$OUT"' EXIT; shift
else
  [ $# -ge 1 ] || { sed -n 2,12p "$0"; exit 2; }
  OUT="$1"; shift
  [ -d "$OUT/build/make" ] || { echo "not a LineageOS checkout: $OUT"; exit 2; }
fi

declare -A ORIGIN
copy_tree() {   # copy_tree <src dir> <dest rel>
  local src="$1" dest="$2" f rel
  while IFS= read -r -d '' f; do
    rel="$dest/${f#"$src"/}"
    case "$rel" in */README.md|*/STATUS.md) continue;; esac
    if [ -n "${ORIGIN[$rel]:-}" ]; then
      echo "ERROR: $rel comes from both ${ORIGIN[$rel]} and $src"; exit 1
    fi
    ORIGIN[$rel]="$src"
    mkdir -p "$OUT/$(dirname "$rel")"; cp "$f" "$OUT/$rel"
  done < <(find "$src" -type f -print0)
}

if [ $CHECK = 0 ]; then
  rm -rf "$OUT/device/qin/f22pro" "$OUT/device/futureos/qin" "$OUT/vendor/futureos"
fi
copy_tree "$AOSP/platform-core/overlay/device/qin/f22pro" device/qin/f22pro
copy_tree "$AOSP/security-privacy/overlay/device/futureos/qin" device/futureos/qin
copy_tree "$AOSP/ui-a11y-l10n/overlay/vendor/futureos" vendor/futureos
copy_tree "$AOSP/updates-dev-docs/overlay/vendor/futureos" vendor/futureos
copy_tree "$HERE/device/qin/f22pro" device/qin/f22pro
copy_tree "$HERE/vendor/futureos" vendor/futureos

"$PY" "$HERE/tree.py" gen "$OUT" "$@"

if [ $CHECK = 1 ]; then
  "$PY" "$HERE/tree.py" check "$OUT" "$REPO"
else
  [ -f "$OUT/vendor/futureos/permissions/privapp-permissions-futureos.xml" ] || {
    echo "ERROR: no privapp allowlist. Pass --apks DIR --perms FILE (pm list permissions -f)"; exit 1; }
  "$PY" "$HERE/tree.py" check "$OUT" "$REPO"
  echo "assembled into $OUT. Next: source build/envsetup.sh && lunch lineage_f22pro-userdebug && m"
fi
