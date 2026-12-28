# Chat reliability and LiteRT-LM

## What to check

| Area | Implementation | Acceptance evidence |
| --- | --- | --- |
| Quick switching | `ComposerModelPicker.kt`, `CharacterInteractionViewModel.kt`, `SettingsRepository.kt` | Browse providers without changing the saved selection. Confirm an explicit pick saves the provider and model and preserves draft text. Check both the two-column popover and compact back navigation. |
| Composer | `ChatInput.kt`, `ModelDispatchBar.kt`, `ComposerModelPickerTest.kt` | Inspect the host PNGs under `composeApp/build/reports/composer/`. Check a long model name at 280, 360, 520 and 840 dp. A ready target hides the strip. Review SHA-256, Load model and Switch must open separate actions. Check [model verification](ModelUpdates.md) with a changed file. |
| Context gauge | `ContextGauge.kt`, `ContextGaugeTest.kt`, `ComposerModelPickerTest.kt` | Check the 248 and 280 dp toolbars with Thinking, gauge, Mic and Send visible. Compare empty, normal, warning, persistent and critical readings in the light and dark context PNGs. Click the gauge to inspect usage. Verify the reported occupancy takes precedence over prompt estimates. |
| Context | `LiteRtRuntime.kt`, `DesktopInferenceEngine.kt`, `ChatTurnMetrics.kt`, `ChatContextPanel.kt` | Compare the configured window and reply allowance with native occupancy and last prefill/decode counts. ≈ marks a text-length estimate. Missing cache data remains unknown. Multiple audio passes show a request count and the last request’s usage. |
| Thinking | `ThinkingControl.kt`, `ChatInput.kt`, `AssistantOverlay.kt`, `LocalModelProfileEditor.kt` | Set different choices for Fast and Quality, change chats, reopen the first chat and reset one model to its default. The processing label changes to Thinking only on a reasoning-channel event. Hidden text stays out of the transcript. |
| Routing and history | `CharacterInteractionViewModel.kt`, `ChatTranscript.kt`, `ChatThinking.kt`, `ChatRepository.kt` | Room 20 adds per-chat model choices and saves the actual model and loop stop flag on each reply. A divider compares adjacent known assistant models on the selected branch. Older rows have no attributed model. |
| Attachment reuse | `GenerationGuard.kt`, `CharacterInteractionViewModel.kt`, `LlmServiceImpl.kt` | Ask to transcribe again, verify the file and destination, then cancel. A stale approval must have no effect. Confirming must check the branch, file set, protection and destination before reuse. Ordinary follow-ups exclude historical audio. |
| Recovery | `GenerationGuard.kt`, `ChatTranscript.kt`, `VirtualChatView.kt` | An uninterrupted short pattern repeating across 192 alphanumeric characters triggers a stop outside fenced code. The partial reply remains visible and is excluded from later prompts. Retry, settings and model selection remain user actions. This conservative detector cannot identify every kind of incoherent output. |

## Reproduction

Run from `AndroidMaiden/` with JDK 21. The Android SDK and Xcode are required for the platform checks.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew --continue :shared:jvmTest :composeApp:jvmTest :composeApp:assembleRelease :composeApp:assembleDebug :composeApp:lintDebug :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
git diff --check
```

`ChatModelRenderingTest` writes compact and wide light and dark PNGs to `composeApp/build/reports/chat-model/`. Inspect wrapping, the model divider, language-independent counts and the icon-only control.

The installed-model tests exit early without a fixture path. Run them individually so each worker releases its native resources before the next test. Keep the media fixtures in `Private/samples/` on the same machine.

```sh
gallery="$HOME/Library/Application Support/com.google.AIEdgeGallery/Documents"
for model in "$gallery/Gemma_4_E4B_it/v2/gemma-4-E4B-it.litertlm" "$gallery/Gemma_4_12B_it/v1/gemma-4-12B-it.litertlm"
do
    export ANDROIDMAIDEN_TEST_MODEL="$model" MAIDEN_MEDIA_MODEL="$model"
    ./gradlew :shared:jvmTest --tests '*InstalledMediaTest' --rerun --info
    ./gradlew :shared:jvmTest --tests '*InstalledGemmaTest' --rerun --info
done
unset ANDROIDMAIDEN_TEST_MODEL MAIDEN_MEDIA_MODEL
```

The media test checks a known color and number, multi-image input, mixed input and audio-only generation. It verifies PCM overlap across the recording and synthesizes an answer from two windows. It does not measure full-track transcription accuracy.

## Runtime and device coverage

The shared Android and JVM adapter uses LiteRT-LM 0.19.1. The 0.21.0 JVM artifact tested here required Java 25. Native caches are namespaced by runtime version. The existing model files and profile store remain in place.

The JDK 21 run passed 171 shared and 193 Compose JVM tests. The migration suite exercised exported schemas 8 through 19, including a v19 assistant message. Both iOS compilation tasks, Android debug assembly and lint completed. Android lint reported zero errors, 867 warnings and two hints. Its embedded Kotlin reader also logged dependency metadata version 2.4 against reader version 2.2, which limits confidence in dependency analysis. All eight 360 and 760 pixel headless component renders were inspected in light and dark themes. The fixture includes an unavailable speculative decoding control to exercise its disabled state.

### macOS fixture results

| Installed model | First image token | First image total | Mixed input first token | Mixed input total |
| --- | ---: | ---: | ---: | ---: |
| Gemma 4 E4B v2 | 14.17 s | 16.60 s | 12.29 s | 13.08 s |
| Gemma 4 12B v1 | 37.44 s | 43.21 s | 45.17 s | 50.94 s |

Both models passed the image detail and follow-up assertions, accepted two images, mixed image/audio and audio alone, and combined two audio windows into one answer. Both runs decoded 366,943 ms into 20 windows with matching overlap. Timings are individual measurements with local cache and load conditions. They include any encoder initialization in that request.

The E4B v2 header contains separate audio and vision adapters. The 12B v1 header contains integrated encoders. Both contain a hardware audio encoder and a drafter, so checking for those two markers alone incorrectly rejects E4B.

The runtime exposes the last prefill, decode and context occupancy independently. For example, a reasoning-enabled E4B request reported 5 prefill tokens, 56 decode tokens and 35 tokens of retained context. Adding the first two would misstate occupancy. The UI prefers the native context counter.

| Model | GPU tokens/s | GPU with speculative decoding, tokens/s | CPU tokens/s | First prompt context |
| --- | ---: | ---: | ---: | ---: |
| E4B v2 | 35.14 | 39.72 | 10.76 | 17 / 4096 |
| 12B v1 | 13.39 | 20.85 | 8.17 | 20 / 4096 |

These are native decode rates from a single benchmark per configuration. Both models passed two-turn recall, cancellation, retry and an instruction check. With Medium selected, both reported reasoning activity and returned the expected arithmetic result. The test verifies an observed channel and visible result. It does not establish precise reasoning-token enforcement for every custom value.

Android runtime acceptance still requires an authorized device. Check a database upgrade, backend compatibility, cold and warm turns, native counters, cancellation and memory pressure on that device. iOS compilation checks shared code and the migration registration only.

## v0.3.4 release artifact

The signed non-debuggable Android build uses version code 10, package `com.example.androidmaiden`, minimum SDK 24 and target SDK 36. Its v2 and v3 signatures match the certificate used for the published v0.3.3 APK. The historical certificate is named Android Debug. Each of arm64-v8a and x86_64 contains four ELF libraries, including LiteRT-LM JNI. The package passed the checks below from `AndroidMaiden/` with Android build tools 36.0.0. The headless review also covered the model menu, Context sheet and 360 and 840 pixel toolbars.

```sh
apk=build/v034/AndroidMaiden-0.3.4.apk
apksigner verify --verbose --print-certs "$apk"
zipalign -c -P 16 4 "$apk"
aapt dump badging "$apk"
(cd build/v034 && shasum -a 256 -c AndroidMaiden-0.3.4.apk.sha256)
```
