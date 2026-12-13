#!/usr/bin/env bash
# מריץ את gradlew עם הפרמטרים שקיבל. Maven Central וה-Plugin Portal עונים 429 כשהרבה jobs
# מורידים יחד, ואז Gradle גם זוכר jar כ"חסר". רק כשל הורדה כזה מקבל עוד שני ניסיונות,
# אחרי הפסקה שגדלה, והאחרון עם --refresh-dependencies. שגיאת קומפילציה נכשלת מיד.
set -uo pipefail
init="$(cd "$(dirname "$0")" && pwd)/central-mirror.init.gradle"
log="${RUNNER_TEMP:-/tmp}/gradle-retry.$$.log"
pattern='Could not (find|download|GET|get resource|resolve) .*(\.jar|\.pom|\.module|plugin)|status code 429|Plugin \[id: .*\] was not found|Could not resolve all (artifacts|files|dependencies)'
extra=()
for wait in 0 60 150; do
  if [ "$wait" -gt 0 ]; then
    echo "::warning::dependency download failed, waiting ${wait}s and trying again ${extra[*]:-}"
    sleep "$wait"
  fi
  if ./gradlew --init-script "$init" "$@" "${extra[@]}" 2>&1 | tee "$log"; then exit 0; fi
  if ! grep -Eq "$pattern" "$log"; then exit 1; fi
  [ "$wait" -eq 60 ] && extra=(--refresh-dependencies)
done
exit 1
