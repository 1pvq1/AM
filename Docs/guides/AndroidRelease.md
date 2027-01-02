# Publishing an AndroidMaiden release

Run these commands from `AndroidMaiden/`. Use Python 3.9+, Bash, Git, JDK 21, Android SDK platform 36 and build tools 36.0.0. Publishing requires an authenticated GitHub CLI with write access to 1pvq1/AM. A Mac with Xcode also compiles both iOS targets. The scripts never install the app.

## Configure the toolchain

Set `JAVA_HOME` to a JDK 21 home. If Android Studio bundles another major version, check Gradle’s downloaded JDKs with `find ~/.gradle/jdks -path '*/bin/java'`. Remove the trailing `/bin/java` from the selected path. For example, on macOS with a registered JDK 21 use

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/build-tools/36.0.0:$PATH"
java -version
```

## Check or change the version

```sh
python3 -B scripts/release_version.py
python3 -B scripts/release_version.py --set 0.3.6 12
python3 -B scripts/test_release.py
scripts/release-build.sh
```

The second command is an example for the next release. Increase both numbers. The version helper checks the current fields before editing Android, desktop, iOS, About and the README link. The macOS package uses a positive major version. Review the diff and create `../Docs/changeLogs/0.3.6.md` using [the previous notes](../changeLogs/0.3.5.md) as a template. Keep the heading in the form `# v0.3.6 — Short title`. Tag names omit the v.

The build script runs both JVM suites, Android release and debug assembly, debug lint and both iOS compilations on Darwin. Inspect the test reports under each module’s `build/reports/`. Commit the reviewed app, tests, migrations and documentation on main. The scripts leave Git staging, commits and tagging to the developer.

## Prepare and inspect

Use the existing signing key outside the checkout. The historical certificate is named Android Debug even on the non-debuggable release APK. A new debug key generated on another machine cannot update existing installations.

```sh
export AM_KEYSTORE="/secure/path/to/the/original.keystore"
export AM_KEY_ALIAS="androiddebugkey"
python3 -B scripts/release.py prepare
python3 -B scripts/release.py verify
```

By default apksigner prompts for credentials. For unattended signing, supply `AM_STORE_PASS` and optionally `AM_KEY_PASS` from a secret store. Keep credentials out of Git and shell history. Unset passwords after signing.

Preparation requires a clean tree, repeats the build checks, signs only the release APK, checks package identity, build number, signing fingerprint, v2/v3 signatures, ZIP alignment, native ELF architectures and LiteRT-LM JNI. It records the source commit and SHA-256 in `build/releases/<version>/`. If that directory exists, inspect it and move it aside before rebuilding. A failed signing attempt leaves earlier releases untouched. For a changed ABI or certificate policy review the constants in `scripts/release.py`. Never bypass a signing mismatch to complete an update.

## Publish

Review the notes, the APK and the target remote first. The following example pushes main and the annotated tag together. Only the last command publishes GitHub assets.

```sh
git remote -v
git tag -a 0.3.6 -m "AndroidMaiden v0.3.6"
git push --atomic origin HEAD:main refs/tags/0.3.6
python3 -B scripts/release.py publish
```

Publication requires the prepared commit to match HEAD and the remote tag. It creates a draft, uploads only the APK and checksum, compares GitHub’s digests with the local files, publishes and verifies Latest. If interrupted, inspect `gh release view 0.3.6 --json isDraft,assets,url` before retrying. For a partial draft upload only missing files using `gh release upload` without replacement. Compare both digests before publishing the draft. Preserve published tags and assets. Ship a new patch for corrections.
