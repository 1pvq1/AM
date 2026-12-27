This is a Kotlin Multiplatform project targeting Android, iOS, Web, Desktop (JVM), Server.

[Developer documentation](../Docs/README.md) · [Character artwork guide](../Docs/features/character/CharacterArtwork.md)

* [/composeApp](./composeApp/src) is for code that will be shared across your Compose Multiplatform applications.
  It contains several subfolders:
  - [commonMain](./composeApp/src/commonMain/kotlin) is for code that’s common for all targets.
  - Other folders are for Kotlin code that will be compiled for only the platform indicated in the folder name.
    For example, if you want to use Apple’s CoreCrypto for the iOS part of your Kotlin app,
    the [iosMain](./composeApp/src/iosMain/kotlin) folder would be the right place for such calls.
    Similarly, if you want to edit the Desktop (JVM) specific part, the [jvmMain](./composeApp/src/jvmMain/kotlin)
    folder is the appropriate location.

* [/iosApp](./iosApp/iosApp) contains iOS applications. Even if you’re sharing your UI with Compose Multiplatform,
  you need this entry point for your iOS app. This is also where you should add SwiftUI code for your project.

* [/server](./server/src/main/kotlin) is for the Ktor server application.

* [/shared](./shared/src) is for the code that will be shared between all targets in the project.
  The most important subfolder is [commonMain](./shared/src/commonMain/kotlin). If preferred, you
  can add code to the platform-specific folders here too.

### Build and Run Android Application

To build and run the development version of the Android app, use the run configuration from the run widget
in your IDE’s toolbar or build it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :composeApp:assembleDebug
  ```
- on Windows
  ```shell
  .\gradlew.bat :composeApp:assembleDebug
  ```

### Build and Run Desktop (JVM) Application

To build and run the development version of the desktop app, use the run configuration from the run widget
in your IDE’s toolbar or run it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :composeApp:run
  ```
- on Windows
  ```shell
  .\gradlew.bat :composeApp:run
  ```

### Build and Run Server

To build and run the development version of the server, use the run configuration from the run widget
in your IDE’s toolbar or run it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :server:run
  ```
- on Windows
  ```shell
  .\gradlew.bat :server:run
  ```

### Build and Run Web Application

To build and run the development version of the web app, use the run configuration from the run widget
in your IDE’s toolbar or run it directly from the terminal:
- on macOS/Linux
  ```shell
  ./gradlew :composeApp:wasmJsBrowserDevelopmentRun
  ```
- on Windows
  ```shell
  .\gradlew.bat :composeApp:wasmJsBrowserDevelopmentRun
  ```

### Build and Run iOS Application

To build and run the development version of the iOS app, use the run configuration from the run widget
in your IDE’s toolbar or open the [/iosApp](./iosApp) directory in Xcode and run it from there.

---

Learn more about [Kotlin Multiplatform](https://www.jetbrains.com/help/kotlin-multiplatform-dev/get-started.html),
[Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform/#compose-multiplatform),
[Kotlin/Wasm](https://kotl.in/wasm/)…

We would appreciate your feedback on Compose/Web and Kotlin/Wasm in the public Slack channel [#compose-web](https://slack-chats.kotlinlang.org/c/compose-web).
If you face any issues, please report them on [YouTrack](https://youtrack.jetbrains.com/newIssue?project=CMP).
### Desktop on-device inference

On Apple Silicon macOS, run `./scripts/deploy-macos.sh` from this directory with an arm64 JDK 21.
Quit the app before rebuilding. The script runs only `:composeApp:createDistributable`, verifies
the main bundle in place and links `~/Applications/AndroidMaiden.app` directly to
`composeApp/build/compose/binaries/main/app/AndroidMaiden.app`. Repeat deployments leave a
correct link untouched. Use `./scripts/deploy-macos.sh --link-only` to check and link an
existing build without Gradle. This option does not check source freshness.

There is one launcher for the latest build. Releases use `~/.androidmaiden` and prereleases
use `~/.androidmaiden-preview`. Both can discover the same Gallery model. Back up the
destination profile before upgrading because Room upgrades are one way.
A clean or interrupted build can leave the launcher unavailable until the next successful
deployment. The script creates no rollback copies and leaves old snapshots in
`.artifacts/macos-arm64` untouched.

Media preparation requires local FFmpeg and ffprobe in a Homebrew or system bin directory.
Alternatively set `MAIDEN_FFMPEG` to the absolute executable path with ffprobe alongside.
See the [release checklist and model tests](../Docs/qa/LocalVoiceMultimodal.md).

Open **Advanced LLM Settings** to discover Gallery models or import a `.litertlm` file. Choose
**On-device** in Character Chat to use the active model. Backend controls, speculative decoding for
Gemma 4 E4B v2, and the benchmark are in Advanced LLM Settings. Model files stay in their original
locations. Use **Save profile** after changing the engine, sampling, instruction, or advisory app
memory settings. The shared prompt library also offers composer presets that you can insert and edit
before sending. Open **Hardware Monitor** from the LiteRT-LM panel for live system and app readings
and model activity summaries. The app icon can be changed in **Settings → Appearance**.

AndroidMaiden writes its runtime cache to `~/Library/Caches/com.example.androidmaiden/litert-lm`.

To include the real model in the JVM smoke test, set `ANDROIDMAIDEN_TEST_MODEL` to its absolute path
and run `./gradlew :shared:jvmTest --tests "*InstalledGemmaTest" --rerun`.

### USB File Transfer on macOS

Open **Skills → USB File Transfer**, connect an Android phone with a data cable, unlock it, and select **File transfer** in Android's USB notification. Choose the phone or storage when more than one is available. Select files or folders in either pane and use **Copy to Android** or **Copy to Mac**. Switch each pane between List and Grid independently. Drag an item or a selection onto the opposite pane or directly onto a folder to copy it.

For **ADB**, enable **USB debugging** in Android Developer options, connect with a data cable, and approve the debugging prompt on the phone. Select **ADB** in the transfer screen and refresh. The app can use an installed Android SDK or Homebrew ADB. Use **Locate ADB** to choose a different Platform-Tools executable.

The Apple Silicon build uses Xcode command-line tools, Homebrew `libusb` and `pkgconf`, and the pinned libmtp 1.1.23 source archive. Run `./scripts/deploy-macos.sh` to build and update the app symlink. The packaged app loads the helper and libraries from inside its bundle.
