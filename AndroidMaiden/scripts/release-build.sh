#!/usr/bin/env bash
# Build and test the release without signing, committing or publishing it.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 -B scripts/release_version.py
java_command="${JAVA_HOME:+$JAVA_HOME/bin/}java"
if ! "$java_command" -version 2>&1 | grep -E 'version "21[."]'; then
    echo "Set JAVA_HOME to JDK 21." >&2
    exit 1
fi
tasks=(:shared:jvmTest :composeApp:jvmTest :composeApp:assembleRelease :composeApp:assembleDebug :composeApp:lintDebug)
if [[ "$(uname -s)" == Darwin ]]; then
    tasks+=(:composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64)
else
    echo 'iOS compilation skipped on this host.' >&2
fi
./gradlew --continue "${tasks[@]}"
