#!/bin/bash
set -euo pipefail

if [[ $# -ne 2 || ! -f "${1:-}" ]]; then
    printf 'Usage: %s <synthetic recording.m4a> <output directory>\n' "$0" >&2
    exit 2
fi

fixture_dir="$(cd "$(dirname "$0")" && pwd)"
app="$2/VoiceFixture.app"
mkdir -p "$app"
sdk="$(xcrun --sdk iphonesimulator --show-sdk-path)"
xcrun --sdk iphonesimulator swiftc -parse-as-library -sdk "$sdk" \
    -target "$(uname -m)-apple-ios17.0-simulator" -module-name VoiceFixture \
    "$fixture_dir/Host.swift" -o "$app/VoiceFixture"
cp "$fixture_dir/Info.plist" "$app/Info.plist"
cp "$1" "$app/合成语音备忘录.m4a"
codesign --force --sign - "$app"
printf '%s\n' "$app"
