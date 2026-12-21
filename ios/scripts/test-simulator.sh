#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")/.."
for tool in xcodegen xcodebuild xcrun; do
    command -v "$tool" >/dev/null || { echo "„$tool“ fehlt. Bitte Xcode 26 und XcodeGen installieren." >&2; exit 1; }
done

version=$(xcodebuild -version)
[[ "$version" == "Xcode 26."* ]] || { echo "Bitte Xcode 26 auswählen. Aktiv ist $version" >&2; exit 1; }

# Prefer the running simulator, then an available iPhone.
device=${1:-}
if [[ -z "$device" ]]; then
    device=$(xcrun simctl list devices available | awk '
        /^-- / { compatible = ($2 == "iOS" && $3+0 >= 17 && $3+0 < 27); next }
        compatible && /iPhone|iPad/ {
            if (!match($0, /\([[:xdigit:]-]+\)/)) next
            id = substr($0, RSTART + 1, RLENGTH - 2)
            if (length(id) != 36) next
            if (first == "") first = id
            if (phone == "" && /iPhone/) phone = id
            if (booted == "" && /Booted/) booted = id
        }
        END { print (booted != "" ? booted : (phone != "" ? phone : first)) }
    ')
fi
[[ -n "$device" ]] || { echo "Bitte in Xcode einen iOS-Simulator ab iOS 17 installieren." >&2; exit 1; }

mkdir -p build
if [[ ! -d Schule.xcodeproj ]]; then xcodegen generate; fi
echo "Simulator $device"
xcodebuild -project Schule.xcodeproj -scheme Schule -configuration Debug \
    -destination "platform=iOS Simulator,id=$device" \
    -derivedDataPath build/simulator test 2>&1 | tee build/simulator.log
