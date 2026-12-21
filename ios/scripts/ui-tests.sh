#!/bin/bash
# Start the demo server, then run the UI tests on a simulator.
# The argument is "iphone" or "ipad". Without an argument, the script uses both.
# The screenshots are in build/screenshots.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/screenshots
root=$PWD

python3 -m venv build/venv
build/venv/bin/pip install -q --prefer-binary -r ../backend/requirements.txt
rm -rf build/demo
(cd ../backend && DEMO_MODE=1 APP_PASSWORD=test DATA_DIR="$root/build/demo" \
    exec "$root/build/venv/bin/python" -m uvicorn app.main:app --port 8765) > build/server.log 2>&1 &
server=$!
trap 'kill $server 2>/dev/null || true' EXIT
for _ in $(seq 60); do curl -fs http://localhost:8765/api/me >/dev/null 2>&1 && break; sleep 1; done

api() { curl -fsS -b build/cookies -c build/cookies -H 'Content-Type: application/json' "$@"; echo; }
api -d '{"password":"test"}' http://localhost:8765/api/login
api -d '{"subject":"Russisch","weekdays":[0,1,2,3,4],"start":"15:00","end":"17:15","place":"Andere Schule"}' \
    http://localhost:8765/api/own/courses

[[ -d Schule.xcodeproj ]] || xcodegen generate
pick() {
    xcrun simctl list devices available | awk -v name="$1" '
        /^-- / { ok = ($2 == "iOS" && $3+0 >= 26 && $3+0 < 27); next }
        ok && index($0, name) && match($0, /\([[:xdigit:]-]+\)/) { print substr($0, RSTART + 1, 36); exit }'
}
phone=$(pick "iPhone 17 Pro ("); [[ -n "$phone" ]] || phone=$(pick iPhone)
pad=$(pick "iPad Air 11"); [[ -n "$pad" ]] || pad=$(pick iPad)
echo "iPhone $phone, iPad $pad"
case "${1:-both}" in
    iphone) devices=$phone ;;
    ipad) devices=$pad ;;
    *) devices="$phone $pad" ;;
esac
[[ -n "${devices// /}" ]] || { echo "error: no iOS 26 simulator found"; exit 1; }

run_tests() {
    TEST_RUNNER_SHOTS="$root/build/screenshots" xcodebuild -project Schule.xcodeproj -scheme SchuleUI \
        -configuration Debug -destination "platform=iOS Simulator,id=$1" \
        -derivedDataPath build/ui -parallel-testing-enabled NO test > build/ui-run.log 2>&1
    local code=$?
    cat build/ui-run.log >> build/ui.log
    grep -E 'error:|Test Case|encountered an error|\*\* ' build/ui-run.log
    return $code
}

result=0
for device in $devices; do
    xcrun simctl boot "$device" 2>/dev/null || true
    xcrun simctl bootstatus "$device" -b >/dev/null
    xcrun simctl ui "$device" appearance "${APPEARANCE:-dark}"
    if ! run_tests "$device"; then
        # A slow simulator sometimes does not start the test runner. Then try one more time.
        if grep -q 'failed to initialize for UI testing' build/ui-run.log; then
            run_tests "$device" || result=1
        else
            result=1
        fi
    fi
    xcrun simctl shutdown "$device" || true
done
exit $result
