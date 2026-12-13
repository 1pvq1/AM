# Local Intelligence & Voice and Multimodal Composer

December 13, 2026 · Apple Silicon macOS · JDK 21

## Version and deployment

| Build | Android | iOS marketing and build | macOS package | Room |
| --- | --- | --- | --- | --- |
| Local Intelligence & Voice candidate | 0.2.0 (3) | 0.2.0 (3) | 1.2.0 | 12 |
| Multimodal Composer preview | 0.3.0-alpha04 (4) | 0.3.0 (4) | 1.3.0 | 13 |

The preview is the current source tree. The earlier candidate was staged separately. The macOS package uses a positive major version for jpackage. About shows the product version. The preview also embeds it as `AndroidMaidenRelease`.

From `AndroidMaiden/`, run `./scripts/deploy-macos.sh`. The script checks the launcher, helper signatures and permissions, privacy strings and runtime modules. It stages a versioned bundle and updates a symlink only after validation. Prereleases use **AndroidMaiden Preview.app** and `~/.androidmaiden-preview`. **AndroidMaiden.app** retains `~/.androidmaiden`. Both can read Gallery models in place. Keep the profiles separate. Room upgrades are one way.

## v0.2.0 feature matrix

| Feature | Implementation | Verification |
| --- | --- | --- |
| Local inference | Apple Silicon LiteRT-LM, Gallery discovery, backend selection and streaming | Installed Gemma 4 E4B v2 ran a two-turn memory check, cancel and retry, GPU, speculative and CPU benchmarks, and shutdown. The packaged app returned a local reply. |
| Read aloud | System speech on macOS and iOS, system and installed Android engines, sentence highlighting | macOS packaged controls exercised through play, pause, resume and microphone handoff. Device audio remains open. |
| Dictation | On-device system engine or Off, recognition locale, permission and retry handling | Listening, cancel and a silent-input failure exercised on macOS. Fake engines cover interruption, partial text retention and rapid restart. Spoken microphone accuracy and denied-to-granted recovery remain open. |
| Visualizer | Bars, ribbon, hidden and reduced motion. FFT from macOS PCM, smoothed level fallback | JVM rendering and PCM tests. Review live microphone levels on physical hardware. |
| Chat persistence | Room draft text, selection, attachments, versions and interrupted attempts | JVM migration, failed Send, reopen, version and late callback checks. |
| Other desktop systems | Speech input and output report unavailable when no adapter exists | Windows and Linux runtime checks remain open. |

## v0.3.0 preview

- Use **Attach files**, drop files over the desktop composer or paste a file list. Android and iOS use document pickers. Eight files per draft. The application validates each file separately and copies it into managed storage. Unreferenced copies are collected at startup. Failed preparation can be retried. An interrupted copy that never committed must be selected again.
- PNG, JPEG and WebP accept up to 20 MiB each. Desktop decoding checks dimensions up to 16,384 per side and 40 megapixels, then prepares a PNG within 1,536 pixels per side. Desktop media requires FFmpeg and ffprobe. Mobile image preparation uses native APIs.
- MP3, M4A, FLAC and WAV accept up to 100 MiB each. Desktop audio becomes 16 kHz mono. **Ask about audio** prepares a question for explicit Send with up to 20 seconds of audio. Longer recordings support **Transcribe** or **Translate** into an editable, timestamped draft. These actions run locally in overlapping windows. Cancel keeps the attachment. System microphone dictation remains separate. Raw recording is currently macOS only.
- UTF-8 text, Markdown, CSV, JSON, logs and supported source extensions accept up to 2 MiB each. Select a passage or page in the preview to replace the attachment with an excerpt. The local engine uses a conservative byte budget for text files. Exact prompt counts depend on provider support.
- Gemma 4 E4B with detected encoders supports two images and one short audio input across the active context. Changing models preserves the draft. A new context excludes earlier media. An LM Studio model advertising vision can receive one image and text. Unknown media types are disabled. The provider receives files and relevant history when the user submits a request. No files are sent to a remote transcription service.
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
- [x] Open exported Room schemas 8 through 12 with v13, including a legacy image draft. Reopen ordered sets and check edits, regeneration and deletion.
- [x] Check corrupt, oversized, duplicate and missing files, mixed desktop file lists and ordinary text paste in JVM tests.
- [x] Inspect compact light and desktop dark captures for empty, drag-over, importing, ready, missing, unsupported and recording states under `composeApp/build/reports/composer`. Voice panels are under `build/reports/voice` in the same module.
- [x] Exercise local image intake, a follow-up, MP3 cancellation and full transcription in the packaged macOS app with an isolated test profile.
- [ ] Complete a spoken microphone round trip and raw recording with explicit mic access, then test permission denial, recovery and backgrounding. During the recording check the helper remained in Preparing and the operation was canceled.
- [ ] Check Finder drag and paste, keyboard and screen-reader navigation, mixed imports during model changes, forced interruption and restoration, and a configured LM Studio server.
- [ ] Compare distinct images, OCR and translated text with labeled references. Check live recording, accompaniment, sustained vocals and overlap reconciliation with timed references.
- [ ] On authorized Android and iOS devices, exercise picker access, backgrounding, unavailable speech locales, audio focus, TTS pause and resume, and permission changes. No mobile runtime tests were run.
- [ ] Before release, profile frame pacing, long-history allocations, native accelerator memory and thermal behavior on target hardware.

## Observations on this Mac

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
