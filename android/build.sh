#!/usr/bin/env bash
# Builds the APK and installs it on the phone that is connected with USB (adb).
#   ./build.sh            debug build + install (talks to http://localhost:8000, use "adb reverse tcp:8000 tcp:8000")
#   ./build.sh release    release build + install (talks to https://schule.gayjetlag.de)
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ]; then
  JAVA_HOME="$(ls -d "$HOME"/.local/jdk/jdk-21* 2>/dev/null | head -n 1)"
  export JAVA_HOME
fi
type="${1:-debug}"
case "$type" in
  debug|release) ;;
  *) echo "Usage: $0 [debug|release]" >&2; exit 1 ;;
esac
./gradlew "assemble${type^}"
apk="$(ls app/build/outputs/apk/"$type"/*.apk | head -n 1)"
echo "APK: $apk"
if command -v adb >/dev/null && [ "$(adb get-state 2>/dev/null)" = "device" ]; then
  adb install -r "$apk"
else
  echo "No phone connected (adb). Install the APK by hand."
fi
