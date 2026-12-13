#!/usr/bin/env bash
# Publishes a new version of the Android app. The app finds it and offers the update.
#   ./release.sh 0.2.0 "Short text about what is new"
#
# The script does these steps:
#   1. It makes sure that the release key and google-services.json are there and that git is clean.
#   2. It increases versionCode by 1 and sets versionName in version.properties.
#   3. It runs the unit tests, builds the release APK and makes sure that the release key signed it.
#   4. It copies the APK and version.json to the Pi (data/app/ of the server).
#   5. It commits version.properties and pushes.
#
# The Pi target is in local.properties: schule.deploy=dima@192.168.178.84:schul-briefing/data/app
set -euo pipefail
cd "$(dirname "$0")"

name="${1:-}"
notes="${2:-}"
if [ -z "$name" ]; then
  echo "Usage: $0 <versionName> [notes]   for example: $0 0.2.0 \"Widget breit\"" >&2
  exit 1
fi

prop() { grep -E "^$1=" "$2" 2>/dev/null | head -n 1 | cut -d= -f2-; }

store="$(prop schule.store local.properties)"
deploy="$(prop schule.deploy local.properties)"
alias="$(prop schule.keyAlias local.properties)"
storepass="$(prop schule.storePassword local.properties)"
[ -n "$store" ] && [ -f "$store" ] || { echo "Release key not found (schule.store in local.properties)." >&2; exit 1; }
[ -f app/google-services.json ] || { echo "app/google-services.json is missing: push messages would not work." >&2; exit 1; }
[ -n "$deploy" ] || { echo "schule.deploy is missing in local.properties (user@host:folder)." >&2; exit 1; }
if [ -n "$(git status --porcelain)" ]; then
  echo "git is not clean. Commit or stash your changes first, so that the release agrees with a commit." >&2
  git status --short >&2
  exit 1
fi

if [ -z "${JAVA_HOME:-}" ]; then
  JAVA_HOME="$(ls -d "$HOME"/.local/jdk/jdk-21* 2>/dev/null | head -n 1)"
  export JAVA_HOME
fi

old_code="$(prop versionCode version.properties)"
code=$(( ${old_code:-1} + 1 ))
printf 'versionCode=%s\nversionName=%s\n' "$code" "$name" > version.properties
restore() { git checkout -- version.properties 2>/dev/null || true; }
trap restore ERR

echo "Running the unit tests ..."
./gradlew -q testDebugUnitTest
echo "Building version $name (versionCode $code) ..."
./gradlew -q assembleRelease
apk="app/build/outputs/apk/release/app-release.apk"
[ -f "$apk" ] || { echo "No APK at $apk" >&2; exit 1; }

# The APK must have the release key. With another key, Android refuses the update over the installed app.
apksigner="$(ls -d "$HOME"/Android/Sdk/build-tools/*/apksigner 2>/dev/null | sort -V | tail -n 1)"
want="$("$JAVA_HOME/bin/keytool" -list -v -keystore "$store" -alias "$alias" -storepass "$storepass" \
  | grep -i 'SHA256:' | head -n 1 | sed 's/.*SHA256: *//; s/://g' | tr 'A-F' 'a-f')"
have="$("$apksigner" verify --print-certs "$apk" | grep -i 'SHA-256 digest' | head -n 1 | sed 's/.*: *//')"
if [ -z "$want" ] || [ "$want" != "$have" ]; then
  echo "The APK does not have the release key (expected $want, got $have)." >&2
  exit 1
fi

size="$(stat -c %s "$apk")"
sha="$(sha256sum "$apk" | cut -d' ' -f1)"
tmp="$(mktemp -d)"
cp "$apk" "$tmp/schule-$code.apk"
python3 - "$tmp/version.json" "$code" "$name" "$notes" "$size" "$sha" <<'EOF'
import json, sys
path, code, name, notes, size, sha = sys.argv[1:]
with open(path, "w", encoding="utf-8") as f:
    json.dump({"versionCode": int(code), "versionName": name, "notes": notes, "size": int(size), "sha256": sha},
              f, ensure_ascii=False)
EOF

host="${deploy%%:*}"
dir="${deploy#*:}"
echo "Copying to $deploy ..."
ssh "$host" "mkdir -p '$dir'"
# First the APK, then version.json: the app never sees a version whose file is not complete
scp -q "$tmp/schule-$code.apk" "$host:$dir/schule-$code.apk.tmp"
scp -q "$tmp/version.json" "$host:$dir/version.json.tmp"
ssh "$host" "cd '$dir' && mv schule-$code.apk.tmp schule-$code.apk && mv version.json.tmp version.json \
  && ls -1t schule-*.apk | tail -n +4 | xargs -r rm --"
rm -rf "$tmp"
trap - ERR

git add version.properties
git commit -q -m "Release Android app $name"
git push -q
echo "Done: version $name is online. Download page: /app"
