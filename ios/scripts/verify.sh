#!/bin/zsh
set -euo pipefail
task_root="$(cd "$(dirname "$0")/../.." && pwd)"
task_cache="$HOME/Library/Caches/codex-zzd-ios"
cd "$task_root"
swift test --package-path ios --scratch-path "$task_cache/SwiftPM"
swift run --package-path ios --scratch-path "$task_cache/SwiftPM" ContractProbe
xcodebuild -project ios/ZizaiDui.xcodeproj -scheme ZizaiDui -configuration Debug \
  -destination 'generic/platform=iOS Simulator' \
  -derivedDataPath "$task_cache/DerivedData" CODE_SIGNING_ALLOWED=NO build
