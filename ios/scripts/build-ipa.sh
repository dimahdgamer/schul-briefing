#!/bin/bash
set -euo pipefail
set -E

fail() {
    printf 'Fehler beim IPA-Bau – %s\n' "$*" >&2
    exit 1
}

step="Projektordner öffnen"
trap 'fail "$step (Zeile $LINENO)"' ERR
cd "$(dirname "$0")/.."

for tool in xcodegen xcodebuild codesign ditto zip unzip plutil; do
    command -v "$tool" >/dev/null || fail "„$tool“ fehlt. Bitte Xcode 26 und XcodeGen installieren."
done
plist_buddy=/usr/libexec/PlistBuddy
[[ -x "$plist_buddy" ]] || fail "PlistBuddy fehlt. Bitte auf dem Mac ausführen."

step="Xcode-Version prüfen"
version=$(xcodebuild -version)
[[ "$version" == "Xcode 26."* ]] || fail "Bitte Xcode 26 auswählen. Aktiv ist $version"

step="Projekt mit XcodeGen erzeugen"
xcodegen generate

step="Release für iOS bauen"
xcodebuild -project Schule.xcodeproj -scheme Schule -configuration Release -sdk iphoneos \
    -destination 'generic/platform=iOS' -derivedDataPath build/dd CODE_SIGNING_ALLOWED=NO build

# Stage a copy so re-signing never changes Xcode's incremental build products.
step="App und Widget vorbereiten"
product=build/dd/Build/Products/Release-iphoneos/Schule.app
[[ -d "$product" ]] || fail "Das Build-Produkt $product fehlt."
stage=$(mktemp -d "$PWD/build/ipa.XXXXXXXX")
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/Payload"
app="$stage/Payload/Schule.app"
widget="$app/PlugIns/SchuleWidgets.appex"
ditto "$product" "$app"
[[ -d "$widget" ]] || fail "Die eingebettete Erweiterung SchuleWidgets.appex fehlt."

# Read the resolved prefix once, from the actual Release product.
app_id=$("$plist_buddy" -c 'Print :CFBundleIdentifier' "$app/Info.plist")
widget_id=$("$plist_buddy" -c 'Print :CFBundleIdentifier' "$widget/Info.plist")
[[ "$app_id" =~ ^[A-Za-z0-9-]+(\.[A-Za-z0-9-]+)+$ ]] || fail "Ungültige Bundle-ID „$app_id“."
[[ "$widget_id" == "$app_id.widgets" ]] || fail "Die Widget-ID „$widget_id“ passt nicht zu „$app_id“."

sign_bundle() {
    local target="$1"
    local bundle="$2"
    local entitlements="$stage/$target.entitlements"
    local signed="$stage/$target.signed.plist"
    local group
    sed 's|\$(BUNDLE_PREFIX)|'"$app_id"'|g' "Config/$target.entitlements" > "$entitlements"
    if grep -Fq '$' "$entitlements"; then
        fail "Die Entitlements für $target enthalten noch Variablen."
    fi
    plutil -lint "$entitlements"
    codesign -f -s - --entitlements "$entitlements" "$bundle"
    codesign --verify --strict "$bundle"
    codesign -d --xml --entitlements - "$bundle" > "$signed"
    group=$("$plist_buddy" -c 'Print :com.apple.security.application-groups:0' "$signed") \
        || fail "In der Signatur von $target fehlt die App Group."
    [[ "$group" == "group.$app_id" ]] || fail "Falsche App Group „$group“ für $target."
    printf '%s – App Group %s geprüft.\n' "$target" "$group"
}

step="Widget signieren und App Group prüfen"
sign_bundle SchuleWidgets "$widget"
step="App signieren und App Group prüfen"
sign_bundle Schule "$app"

step="IPA packen und prüfen"
(cd "$stage" && zip -qry Schule.ipa Payload)
unzip -tq "$stage/Schule.ipa"
mv -f "$stage/Schule.ipa" build/Schule.ipa
printf 'Fertig – %s/build/Schule.ipa\n' "$PWD"
