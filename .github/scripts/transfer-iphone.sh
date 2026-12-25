#!/usr/bin/env bash
# The iPhone app on a simulator, sending to the new phone's own protocol code on this machine.
#   transfer-iphone.sh <out dir>
set -euo pipefail
OUT="$(mkdir -p "$1" && cd "$1" && pwd)"; ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
CODE=ABCDEFGHJKLMNPQR; ARRIVED="$OUT/arrived"
cd "$ROOT/apps/Transfer/ios"
UDID=$(xcrun simctl list devices available -j | python3 -c "
import json,sys
d=json.load(sys.stdin)['devices']
a=[(x['name'],x['udid']) for r in sorted(d) if 'iOS' in r for x in d[r] if x['name'].startswith('iPhone')]
print(([u for n,u in a if n in('iPhone 16','iPhone 17')] or [u for n,u in a])[-1])")
xcrun simctl boot "$UDID" || true
xcrun simctl bootstatus "$UDID" -b
DD="$RUNNER_TEMP/dd"
set +e
xcodebuild -project FutureTransfer.xcodeproj -scheme FutureTransfer -destination "id=$UDID" -derivedDataPath "$DD" build-for-testing CODE_SIGNING_ALLOWED=YES CODE_SIGN_IDENTITY=- > "$OUT/build.log" 2>&1
R=$?
set -e
if [ $R -ne 0 ]; then grep -E "error:|warning: unre" "$OUT/build.log" | sort -u | head -60; tail -5 "$OUT/build.log"; exit 1; fi
xcrun simctl install "$UDID" "$DD/Build/Products/Debug-iphonesimulator/FutureTransfer.app"
for s in contacts calendar photos; do xcrun simctl privacy "$UDID" grant $s com.future.transfer; done
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3

(cd "$ROOT/apps/Transfer/android" && ./gradlew :protocol:devReceiver --args="47800 $CODE $ARRIVED" --console=plain > "$OUT/receiver.log" 2>&1) &
for i in $(seq 180); do grep -q "waiting on" "$OUT/receiver.log" 2>/dev/null && break; sleep 2; done
grep "waiting on" "$OUT/receiver.log"
set +e
TEST_RUNNER_TRANSFER_CODE=$CODE xcodebuild -project FutureTransfer.xcodeproj -scheme FutureTransfer -destination "id=$UDID" -derivedDataPath "$DD" -resultBundlePath "$OUT/tests.xcresult" test-without-building > "$OUT/test.log" 2>&1
R=$?
xcrun xcresulttool export attachments --path "$OUT/tests.xcresult" --output-path "$OUT/raw"
python3 - "$OUT" <<'P'
import json,sys,shutil,os
o=sys.argv[1]
for t in json.load(open(f"{o}/raw/manifest.json")):
    for a in t["attachments"]:
        n=a.get("suggestedHumanReadableName","")
        if n.startswith("iphone-") or a.get("isAssociatedWithFailure"): shutil.copy(f"{o}/raw/{a['exportedFileName']}", f"{o}/{n.split('_')[0]}{os.path.splitext(n)[1]}")
P
rm -rf "$OUT/raw" "$OUT/tests.xcresult"
grep -E "error:|Test Case.*(passed|failed)|\*\* TEST" "$OUT/test.log" | head -40
[ $R -eq 0 ] || exit 1
wait
cat "$ARRIVED/summary.json"
python3 - "$ARRIVED" <<'P'
import json,sys,os
d=sys.argv[1]; p=json.load(open(d+"/summary.json"))["parts"]
assert p["contacts"]["added"]>=5, p
assert p["photos"]["added"]>=5 and p["photos"].get("failed",0)==0, p
assert p["settings"]["added"]==1, p
c=json.load(open(d+"/contacts.json"))
assert any(x["name"] and x["phones"] for x in c)
print("ALL OK", len(c), "contacts,", sum(len(f) for _,_,f in os.walk(d+"/photos")), "photos")
P
