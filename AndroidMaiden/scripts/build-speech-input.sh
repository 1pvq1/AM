#!/bin/bash
set -euo pipefail
source_dir="$(cd "$(dirname "$0")/../composeApp/src/jvmMain/native/speech-input" && pwd)"
destination="$1"
mkdir -p "$destination"
xcrun swiftc -O "$source_dir/main.swift" -o "$destination/maiden-speech-input" \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker "$source_dir/Info.plist"
