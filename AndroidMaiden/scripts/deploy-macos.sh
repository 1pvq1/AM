#!/bin/bash
set -euo pipefail

# Resolve paths independently of the directory used to invoke the script.
project_dir=$(cd "$(dirname "$0")/.." && pwd -P)
app_dir="$project_dir/composeApp/build/compose/binaries/main/app"
bundle="$app_dir/AndroidMaiden.app"
contents="$bundle/Contents"
launcher="$HOME/Applications/AndroidMaiden.app"

# Stop before touching an unrelated installation or publishing a broken build.
fail() {
    printf '%s\n' "$1" >&2
    exit 1
}

# Accept the canonical link or a legacy deployment from this checkout only.
check_launcher() {
    if [[ -L "$launcher" ]]; then
        local target parent
        target=$(readlink "$launcher")
        [[ "$target" == "$bundle" ]] && return 0
        parent=${target%/AndroidMaiden.app}
        [[ "$target" == "$parent/AndroidMaiden.app" &&
           ${parent%/*} == "$project_dir/.artifacts/macos-arm64" &&
           ${parent##*/} == build-?* ]] || fail "Unmanaged launcher link: $launcher"
    elif [[ -e "$launcher" ]]; then
        fail "Launcher is occupied: $launcher"
    fi
}

# Keep Gradle's incremental checks and build only the main app image.
build_app() {
    local candidate
    if [[ -z ${JAVA_HOME:-} ]] && ! JAVA_HOME=$(/usr/libexec/java_home -v 21 2>/dev/null); then
        for candidate in "$HOME"/.gradle/jdks/*/jbr*/Contents/Home "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
            if [[ -x "$candidate/bin/jpackage" ]]; then
                JAVA_HOME="$candidate"
                break
            fi
        done
    fi
    export JAVA_HOME
    cd "$project_dir"
    ./gradlew :composeApp:createDistributable
}

# Verify the exact main bundle in place. A prerelease still uses its isolated profile.
validate_app() {
    local release identifier helper key module
    [[ -d "$bundle" && ! -L "$bundle" && -x "$contents/MacOS/AndroidMaiden" ]] ||
        fail "Missing application executable in $bundle. Run deploy-macos.sh without --link-only."
    release=$(plutil -extract AndroidMaidenRelease raw "$contents/Info.plist")
    [[ "$release" =~ ^[0-9]+[.][0-9]+[.][0-9]+(-[a-zA-Z0-9.]+)?$ ]] || fail "Invalid release: $release"
    identifier=com.example.androidmaiden
    if [[ "$release" == *-* ]]; then
        identifier+=.preview
        grep -Fq -- '-Dandroidmaiden.preview=true' "$contents/app/AndroidMaiden.cfg" ||
            fail "Missing preview profile flag."
    fi
    [[ $(plutil -extract CFBundleIdentifier raw "$contents/Info.plist") == "$identifier" ]] ||
        fail "Unexpected app identifier for $release."
    for helper in usb-transfer/bin/maiden-mtp speech-input/maiden-speech-input; do
        [[ -x "$contents/app/resources/$helper" ]] || fail "Missing executable: $helper"
        codesign --verify "$contents/app/resources/$helper"
    done
    for key in NSMicrophoneUsageDescription NSSpeechRecognitionUsageDescription; do
        plutil -extract "$key" raw "$contents/Info.plist" >/dev/null
    done
    for module in java.net.http java.sql jdk.crypto.ec; do
        grep -Fwq "$module" "$contents/runtime/Contents/Home/release" || fail "Missing runtime module: $module"
    done
}

[[ $# == 0 || ( $# == 1 && ${1:-} == --link-only ) ]] || fail "Usage: $0 [--link-only]"
[[ $(uname -s) == Darwin && $(uname -m) == arm64 ]] || fail "This deployment script requires Apple Silicon macOS."
check_launcher
if [[ $# == 0 ]]; then
    build_app
fi
validate_app
check_launcher
if [[ -L "$launcher" && $(readlink "$launcher") == "$bundle" ]]; then
    printf 'Already linked: %s -> %s\n' "$launcher" "$bundle"
    exit 0
fi

# Publish just the link with an atomic rename on the same filesystem.
mkdir -p "$HOME/Applications"
link_dir=$(mktemp -d "$HOME/Applications/.androidmaiden-link.XXXXXX")
trap 'rm -f "$link_dir/launcher"; rmdir "$link_dir"' EXIT
ln -s "$bundle" "$link_dir/launcher"
check_launcher
mv -fh "$link_dir/launcher" "$launcher"
printf 'Deployed %s -> %s\n' "$launcher" "$bundle"
