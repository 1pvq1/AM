#!/bin/bash
set -euo pipefail

project_dir=$(cd "$(dirname "$0")/.." && pwd -P)
source_dir="$project_dir/composeApp/src/jvmMain/native/glb-viewer"
destination=${1:?Pass the Compose resource staging directory}
mkdir -p "$destination"
stage=$(mktemp -d "$destination/.glb-viewer.XXXXXX")
trap 'rm -rf "$stage"' EXIT
bundle="$stage/AndroidMaiden 3D Viewer.app"
mkdir -p "$bundle/Contents/MacOS" "$bundle/Contents/Resources"
cp -R "$source_dir/web" "$bundle/Contents/Resources/web"
cp "$source_dir/Info.plist" "$bundle/Contents/Info.plist"
xcrun swiftc -target arm64-apple-macosx13.0 -O -framework AppKit -framework WebKit \
    "$source_dir/ModelLibrary.swift" "$source_dir/main.swift" -o "$bundle/Contents/MacOS/Maiden3DViewer"
codesign --force --sign - "$bundle"
mkdir -p "$destination/glb-viewer"
final_bundle="$destination/glb-viewer/AndroidMaiden 3D Viewer.app"
rm -rf "$final_bundle"
mv "$bundle" "$final_bundle"
