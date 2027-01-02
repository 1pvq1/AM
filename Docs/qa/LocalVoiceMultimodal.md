# Local Intelligence & Voice and Multimodal Composer

Apple Silicon macOS · JDK 21

## Version and deployment

| Build | Android | iOS marketing and build | macOS package | Room |
| --- | --- | --- | --- | --- |
| Local Intelligence & Voice candidate | 0.2.0 (3) | 0.2.0 (3) | 1.2.0 | 12 |
| Multimodal Composer preview | 0.3.0-alpha05 (5) | 0.3.0 (5) | 1.3.0 | 14 |
| Multimodal Composer | 0.3.0 (6) | 0.3.0 (6) | 1.3.0 | 18 |
| Android GPU loading patch | 0.3.1 (7) | 0.3.1 (7) | 1.3.1 | 18 |
| Visible chat folders | 0.3.2 (8) | 0.3.2 (8) | 1.3.2 | 18 |
| Android upgrade recovery | 0.3.3 (9) | 0.3.3 (9) | 1.3.3 | 19 |
| Chat and local model controls | 0.3.4 (10) | 0.3.4 (10) | 1.3.4 | 20 |
| Local model discovery | 0.3.5 (11) | 0.3.5 (11) | 1.3.5 | 20 |

The GitHub release distributes the Android APK. The earlier desktop builds were staged separately. The macOS package uses a positive major version for jpackage. About shows the product version. The preview also embeds it as `AndroidMaidenRelease`.

Quit previous builds and back up the destination profile before upgrading. Room upgrades are one way. From `AndroidMaiden/`, run `./scripts/deploy-macos.sh`. The script checks the launcher, helper signatures and permissions, privacy strings and runtime modules. Verify that `readlink ~/Applications/AndroidMaiden.app` resolves to this checkout’s `composeApp/build/compose/binaries/main/app/AndroidMaiden.app`. Repeat with `./scripts/deploy-macos.sh --link-only` and check that the link stays unchanged and no staged bundle or preview launcher appears. Prereleases use `~/.androidmaiden-preview` and releases use `~/.androidmaiden`. Both can read Gallery models in place.

## v0.2.0 feature matrix

| Feature | Implementation | Verification |
| --- | --- | --- |
| Local inference | Apple Silicon LiteRT-LM, Gallery discovery, backend selection and streaming | Installed Gemma 4 E4B v2 ran a two-turn memory check, cancel and retry, GPU, speculative and CPU benchmarks, and shutdown. The packaged app returned a local reply. |
| Read aloud | System speech on macOS and iOS, system and installed Android engines, sentence highlighting | macOS packaged controls exercised through play, pause, resume and microphone handoff. Device audio remains open. |
| Dictation | On-device system engine or Off, recognition locale, permission and retry handling | Listening, cancel and a silent-input failure exercised on macOS. Fake engines cover interruption, partial text retention and rapid restart. Spoken microphone accuracy and denied-to-granted recovery remain open. |
| Visualizer | Bars, ribbon, hidden and reduced motion. FFT from macOS PCM, smoothed level fallback | JVM rendering and PCM tests. Review live microphone levels on physical hardware. |
| Chat persistence | Room draft text, selection, attachments, versions and interrupted attempts | JVM migration, failed Send, reopen, version and late callback checks. |
| Other desktop systems | Speech input and output report unavailable when no adapter exists | Windows and Linux runtime checks remain open. |

## v0.3.3 Android upgrade recovery

Use the signed release APK to update the original package in place. Verify the signing certificate before installing. If it differs, stop and keep the installation intact. Data from earlier unsuffixed developer builds stays with the original package. The new developer build installs independently as `com.example.androidmaiden.debug`. Settings → About uses Android build metadata.

The v19 schema adds four nullable file suggestion fields and a file size index. The migration is registered on Android, desktop and iOS. `FileWorkspaceMigrationTest` exercises exported schemas 8–19, including existing chats and v18 file selections.

Two isolated Android 14 ARM64 emulators ran in English with user 0. One ran the public v0.3.2 APK on a fresh v18 database. The other used a reconstructed unsuffixed debug build with v19, then the public v0.3.2 APK. Opening Settings reproduced the fatal Room 19 to 18 error. Both received the signed v0.3.3 release in place. Skills, Settings and About opened. Drafts survived restart and the existing test folder remained visible. The separate debug install showed Debug in About and had its own empty history. No physical installation was changed.

Run from `AndroidMaiden/` with JDK 21. Replace SERIAL with the verified emulator serial. Check version, signature and package before each installation.

```sh
./gradlew --offline --continue :shared:jvmTest :composeApp:jvmTest :composeApp:assembleDebug :composeApp:lintDebug :composeApp:assembleRelease :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
apksigner verify --verbose --print-certs build/v033/AndroidMaiden-0.3.3.apk
zipalign -c -P 16 4 build/v033/AndroidMaiden-0.3.3.apk
aapt dump badging build/v033/AndroidMaiden-0.3.3.apk
adb -s SERIAL install -r build/v033/AndroidMaiden-0.3.3.apk
adb -s SERIAL shell am start -W -n com.example.androidmaiden/.MainActivity
adb -s SERIAL exec-out uiautomator dump /dev/tty
adb -s SERIAL logcat -b crash -d
```

## v0.3.1 Android GPU loading patch

- `AndroidManifest.xml` requests both optional libraries in the [LiteRT-LM Android guide](https://ai.google.dev/edge/litert-lm/android). Check the signed APK with `aapt dump xmltree AndroidMaiden-0.3.1.apk AndroidManifest.xml` for `libOpenCL.so` and `libvndksupport.so`, both with `required=false`.
- `LiteRtHeader.kt` reads bounded metadata. `DesktopInferenceEngine.kt` is shared by Android and desktop. It checks explicit CPU selection before chat dispatch, preserves GPU startup failures and avoids CPU retries when the GPU Artisan decoder is the only text decoder. Standard bundles keep CPU fallback.
- `GpuBundleTest.kt` covers GPU failure and retry, incompatible CPU selection, dual-decoder fallback and truncated metadata. For the optional published-header check, set `MAIDEN_GEMMA_HEADERS` to a directory with the first 65,536 bytes of each standard and GPU bundle, replacing `.litertlm` with `.head`. The tested [E2B revision](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/c6a1202a829ddd234650c1adaebfa7215c935c8b) and [E4B revision](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/tree/b36a48015f01c40eb6f973fc4dd3b7e67d1f734e) have separate GPU-only and standard decoders.
- Device verification remains open. Upgrade in place, confirm that downloads and chats survive, load the existing E2B GPU file, retry “hi” and check a second turn. Also check CPU recovery using [the standard build](ModelLibrary.md#android-gemma-loading). Desktop inference cannot verify Android drivers.

### Patch verification

The JDK 21 Gradle command below passed with both local model variables and `MAIDEN_GEMMA_HEADERS` set. All 146 shared and 115 Compose tests passed. The installed standard E4B ran on macOS. The E2B GPU check used the published header and a simulated engine failure. Inspected the GPU download card and compact RTL PNGs. Lint reported 15 shared and 735 app warnings, two hints and zero errors.

From the APK directory with Android build tools 36.0.0 on PATH, the following checks passed. The Android Debug signing certificate matches v0.3.0. Both 64-bit ABIs include LiteRT-LM JNI.

```sh
apk=AndroidMaiden-0.3.1.apk
apksigner verify --verbose --print-certs "$apk"
zipalign -c -P 16 4 "$apk"
aapt dump badging "$apk"
aapt dump xmltree "$apk" AndroidManifest.xml
shasum -a 256 -c "$apk.sha256"
```

## v0.3.0 Android release

The release APK targets Android 7.0 and newer (API 24+) on arm64-v8a and x86_64. The bundled LiteRT-LM runtime lacks 32-bit libraries. The APK contains no model weights. Choose a compatible model in Advanced LLM Settings. Model support depends on the file, available memory and runtime backend. Existing installations require a matching certificate. Keep data in place if an update is rejected.

Android decodes local recordings with MediaExtractor and MediaCodec. Format availability depends on the device. JVM checks cover downmixing, resampling, irregular buffers and overlap. The native codec, microphone, model initialization and update installation still need device checks. The migration suite opens exported databases from v8 through v17 at v18. Machine-specific results below describe the earlier desktop builds.

### Release acceptance evidence

| Area | Source and evidence |
| --- | --- |
| Version | `composeApp/build.gradle.kts`, `AboutSettings.kt` and `iosApp/Configuration/Config.xcconfig` agree on 0.3.0 and build 6 where applicable. |
| Android audio | `AndroidPcmDecoder.kt` and `MobileAttachmentProcessor.kt` connect the native decoder. `PcmWindowsTest.kt` checks the shared `PcmDownmix.kt` and `PcmWindows.kt` processing. `CharacterInteractionViewModel.kt` checks long audio with a real window before committing. |
| Persistence | `AppDatabase.kt` and schemas 15–18 persist file and model changes. `FileWorkspaceMigrationTest.kt` covers upgrades from 8–17. |
| Host tests | 141 shared and 115 Compose JVM tests passed. The installed E4B checks covered history, cancellation, retry, image detail, mixed media, 20 overlapping windows and a two-window combined answer. The macOS tests used the local Gallery model and FFmpeg. |
| UI | Headless captures in `composeApp/build/reports` covered compact and wide chat, segment feedback, model recovery and RTL layout. These host renders use desktop resources. Android translation layout and device audio remain unverified. |
| Android resources | `values-ar`, `values-fr`, `values-ru` and `values-zh` fill missing translations. Android lint reported zero errors, 735 app warnings, 15 shared warnings and two hints. |
| Artifact | Android build tools 36.0.0 verified APK v2/v3 signatures, ZIP alignment, manifest, ELF architectures and matching native libraries. The non-debuggable APK retains the Android Debug certificate of the GitHub 0.1.1 APK for updates. No app data or model weights are bundled. |

Reproduce the release checks with the model path defined below, from `AndroidMaiden/` under JDK 21.

```sh
export MAIDEN_MEDIA_MODEL="$model" ANDROIDMAIDEN_TEST_MODEL="$model"
./gradlew --offline --continue :shared:jvmTest :composeApp:jvmTest :shared:lintDebug :composeApp:assembleDebug :composeApp:lintDebug :composeApp:assembleRelease :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
```

## Composer behavior

- Use **Attach files**, drop files over the desktop composer or paste a file list. Android and iOS use document pickers. Eight files per draft. The application validates each file separately and copies it into managed storage. Unreferenced copies are collected at startup. Failed preparation can be retried. An interrupted copy that never committed must be selected again.
- PNG, JPEG and WebP accept up to 20 MiB each. Desktop decoding checks dimensions up to 16,384 per side and 40 megapixels, then prepares a PNG within 1,536 pixels per side. Desktop media requires FFmpeg and ffprobe. Mobile image preparation uses native APIs.
- MP3, M4A, FLAC and WAV accept up to 100 MiB each. Desktop and Android audio become 16 kHz mono. Select **Transcribe**, **Translate** or **Ask about audio**, edit the instruction if desired and press **Send**. Gemma processes long requests in 20-second windows with one second of overlap. Analysis questions receive a combined answer. Transcripts and translations are saved as assistant replies. **View segments** opens timestamped output. Follow-ups use saved replies and **Regenerate** explicitly reprocesses the file. If the provider cannot handle the attachment, choose another model or explicitly send only typed text and keep all files in the draft. System microphone dictation remains separate. Raw recording is currently macOS only.
- UTF-8 text, Markdown, CSV, JSON, logs and supported source extensions accept up to 2 MiB each. Select a passage or page in the preview to replace the attachment with an excerpt. The local engine uses a conservative byte budget for text files. Exact prompt counts depend on provider support.
- Gemma 4 E4B with detected encoders supports two images in the active context and one recording per turn. Changing models preserves the draft. A new context excludes earlier media. An LM Studio model advertising vision can receive one image and text. Unknown media types are disabled. The provider receives files and relevant history when the user submits a request. No files are sent to a remote transcription service.
- PDF, office documents, archives and video are outside this release.

## Reproduce the checks

Run from `AndroidMaiden/` with the SDKs installed. The two installed-model tests require explicit environment variables. Default JVM runs skip their expensive work.

```sh
./gradlew :shared:jvmTest :composeApp:jvmTest :composeApp:assembleDebug \
  :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64 \
  :composeApp:createDistributable

model="$HOME/Library/Application Support/com.google.AIEdgeGallery/Documents/Gemma_4_E4B_it/v2/gemma-4-E4B-it.litertlm"
ANDROIDMAIDEN_TEST_MODEL="$model" ./gradlew :shared:jvmTest --tests '*InstalledGemmaTest' --rerun
MAIDEN_MEDIA_MODEL="$model" ./gradlew :shared:jvmTest --tests '*InstalledMediaTest' --rerun
```

Use the [voice test guide](VoiceInput_QA.md) for the independent full-file report and translation checks. Keep fixtures, generated transcripts and native caches local.

## Verification checklist

- [x] Build Android debug and compile both iOS Kotlin frameworks for device and simulator architectures. These are build-only checks.
- [x] Open exported Room schemas 8 through 13 with v14, including a legacy image draft. Reopen ordered sets and check edits, regeneration and deletion.
- [x] Check corrupt, oversized, duplicate and missing files, mixed desktop file lists and ordinary text paste in JVM tests.
- [x] Inspect compact light and desktop dark captures for empty, drag-over, importing, ready, missing, unsupported and recording states under `composeApp/build/reports/composer`. Voice panels are under `build/reports/voice` in the same module.
- [x] Exercise local image intake, a follow-up, MP3 cancellation and full transcription in the packaged macOS app with an isolated test profile.
- [ ] Complete a spoken microphone round trip and raw recording with explicit mic access, then test permission denial, recovery and backgrounding. During the recording check the helper remained in Preparing and the operation was canceled.
- [ ] Check Finder drag and paste, keyboard and screen-reader navigation, mixed imports during model changes, forced interruption and restoration, and a configured LM Studio server.
- [ ] Compare distinct images, OCR and translated text with labeled references. Check live recording, accompaniment, sustained vocals and overlap reconciliation with timed references.
- [ ] On authorized Android and iOS devices, exercise picker access, backgrounding, unavailable speech locales, audio focus, TTS pause and resume, and permission changes. No mobile runtime tests were run.
- [ ] Before release, profile frame pacing, long-history allocations, native accelerator memory and thermal behavior on target hardware.

## Alpha 5 audio checks

The verification runs passed 111 shared and 92 Compose JVM tests on JDK 21. Android debug assembly, both Kotlin iOS targets and desktop packaging succeeded. The installed-model test combined observations from the first two overlapping audio windows into one answer. A short audio-only request reached Gemma, which declined to identify the song. Use an explicit question when the task matters. Follow-up requests omitting historical audio were checked using a fake provider. Translation quality and mobile runtime behavior remain unverified.

The packaged macOS QA copy used an isolated profile and the installed Gallery Gemma model. The picker showed the 6:07 recording with Send enabled. Transcribe populated an instruction. Send displayed the cold loading status. Stop after two completed segments created an interrupted reply. Regenerate created a separate reply under the same prompt. Manual scrolling held 00:00 across window changes. Follow current resumed at the active segment. Switching to Virtual preserved progress. The second reply persisted all 20 windows through 366,942 ms and 2,116 characters. The inspector reopened in Regular chat after quitting and relaunching. These observations verify the interaction flow. They do not establish transcription accuracy.

Check the light and dark renders at 360 and 720 logical pixels under `composeApp/build/reports/audio`. The state tests cover queued cancellation, text-only recovery, native audio-only submission, follow-up serialization, overlap handling, progress events, interrupted segment storage and version isolation.

## Alpha 4 baseline on this Mac

The final combined verification run reported 104 shared and 86 Compose JVM tests without failures. The media test was enabled. The text-only model smoke test was also run separately for v0.2.0. Local results vary with cache state and concurrent builds.

| Gemma request | First output | Total | Sampled JVM peak RSS |
| --- | ---: | ---: | ---: |
| First image, new engine | 5.39 s | 8.60 s | 868 MiB |
| Follow-up using the saved image | 1.97 s | 2.57 s | 578 MiB |
| Two copies of the image | 3.31 s | 6.19 s | 508 MiB |
| Image and 20 s audio | 5.99 s | 7.22 s | 1,005 MiB |
| Audio with the mixed engine retained | 2.55 s | 4.10 s | 718 MiB |

The test sampled process RSS once per second. It can miss short peaks and excludes separately accounted accelerator allocations. First output starts at the engine request after media preparation. Disk and GPU caches were present. The 3,840 × 2,160 fixture took 384 ms to prepare at 1,536 × 864. The reference checks matched the red stripe and the digits 704. The model identified the duplicate images as identical. Mixed input and audio-only checks establish that a response streamed. Their descriptive accuracy has not been scored.

The 366.942 s MP3 produced 20 windows. Every adjacent pair matched byte for byte over its one-second overlap. The independent FFT report counted 422 quiet frames among 11,467 and no full-scale samples after conversion. In the packaged app, cancellation retained the MP3. A full run produced a 2,735-character editable draft with its cursor at the end and no automatic send. This measures delivery and recovery. A reference transcript is still needed to score recognition.

The headless 360 × 240 JVM check rendered 80 frames per mode, discarding 20 warmups. For bars and ribbon respectively the p95 render times were 0.467 ms and 0.163 ms with waveform updates alone, and 1.246 ms and 0.654 ms with simulated composer text changes. These are offscreen render times. End-to-end input latency and display frame pacing still need an interactive trace.
