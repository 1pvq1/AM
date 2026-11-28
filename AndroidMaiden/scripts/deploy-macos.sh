#!/bin/bash
set -euo pipefail

# Resolve paths independently of the directory used to invoke the script.
project_dir=$(cd "$(dirname "$0")/.." && pwd -P)
artifact_dir="$project_dir/.artifacts/macos-arm64"
launcher="$HOME/Applications/AndroidMaiden.app"

# Only replace a link to a bundle staged by this workspace.
check_launcher() {
    if [[ -L "$launcher" ]]; then
        local target parent
        target=$(readlink "$launcher")
        parent=${target%/AndroidMaiden.app}
        if [[ "$target" != "$parent/AndroidMaiden.app" || ${parent%/*} != "$artifact_dir" || ${parent##*/} != build-?* ]]; then
            printf 'Launcher points outside this workspace: %s\n' "$launcher" >&2
            exit 1
        fi
    elif [[ -e "$launcher" ]]; then
        printf 'Launcher is occupied: %s\n' "$launcher" >&2
        exit 1
    fi
}

if [[ $(uname -s) != Darwin || $(uname -m) != arm64 ]]; then
    printf 'This deployment script requires Apple Silicon macOS.\n' >&2
    exit 1
fi

# Use the same local JDK for Gradle and jpackage when one is already configured.
if [[ -z ${JAVA_HOME:-} ]] && ! JAVA_HOME=$(/usr/libexec/java_home -v 21 2>/dev/null); then
    for candidate in "$HOME"/.gradle/jdks/*/jbr*/Contents/Home "/Applications/Android Studio.app/Contents/jbr/Contents/Home"; do
        if [[ -x "$candidate/bin/jpackage" ]]; then
            JAVA_HOME="$candidate"
            break
        fi
    done
fi
export JAVA_HOME

check_launcher
cd "$project_dir"
./gradlew :composeApp:createDistributable
bundle="$project_dir/composeApp/build/compose/binaries/main/app/AndroidMaiden.app"
test -x "$bundle/Contents/MacOS/AndroidMaiden"
usb_helper=Contents/app/resources/usb-transfer/bin/maiden-mtp
test -x "$bundle/$usb_helper"
codesign --verify "$bundle/$usb_helper"

mkdir -p "$artifact_dir" "$(dirname "$launcher")"
stage=$(mktemp -d "$artifact_dir/build-$(date +%Y%m%d-%H%M%S).XXXXXX")
ditto "$bundle" "$stage/AndroidMaiden.app"
test -x "$stage/AndroidMaiden.app/Contents/MacOS/AndroidMaiden"
test -x "$stage/AndroidMaiden.app/$usb_helper"

# Publish the completed bundle with an atomic rename beside the launcher.
link_dir=$(mktemp -d "$(dirname "$launcher")/.androidmaiden-link.XXXXXX")
trap 'rm -f "$link_dir/launcher"; rmdir "$link_dir"' EXIT
ln -s "$stage/AndroidMaiden.app" "$link_dir/launcher"
check_launcher
mv -fh "$link_dir/launcher" "$launcher"
printf 'Deployed %s -> %s\n' "$launcher" "$stage/AndroidMaiden.app"
