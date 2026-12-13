# Voice input verification

The composer supports on-device dictation on Android 12 or later when an on-device recognizer is installed, on iOS with a supported speech locale, and on macOS through the packaged speech helper. Starting dictation stops reply speech and waits for it to release audio. **Use text** inserts the result at the composer selection. **Keyboard** also finishes dictation and focuses the editor. **Discard** drops the current transcript. When dictation is interrupted, the last recognized text is saved to the originating draft.

## Local audio files

Use JDK 21 and FFmpeg. On macOS, build the speech helper to include an on-device transcription attempt in the report. File analysis also works on Windows and Linux with `MAIDEN_FFMPEG` set to the local executable.

```sh
cd AndroidMaiden
./gradlew :composeApp:prepareSpeechInput
./gradlew :shared:jvmTest --tests '*AudioFileHarnessTest' \
  "-PvoiceFile=../Private/samples/10 Listening to the Angels.mp3" \
  -PvoiceLocale=en-US \
  -PvoiceHelper=composeApp/build/usbTransfer/resources/macos-arm64/speech-input/maiden-speech-input
```

Use `macos-x64` for an Intel Mac. Omit `voiceLocale` to use the system locale. The report runner only uses existing speech authorization and can return `PERMISSION` or `UNAVAILABLE`. Open the packaged macOS app from Finder to test native permissions through the composer. The audio and report stay on the local machine.

Read the JSON in `shared/build/reports/voice`. The report records transcript updates with processing timestamps, locale and confidence when available, and statistics for the entire decoded audio plus one-second windows. Quiet frames use a normalized RMS threshold of 0.005. Full-scale samples are counted after mono conversion and resampling. The spectrum measures the full audio mix. Use separate labeled stems if you need to compare instrumental and vocal activity. The locale hint controls recognition language. System speech reports translation as unavailable.

To compare an audio-capable Gemma 4 E4B model already present on disk, pass `-PvoiceModel` instead of `-PvoiceHelper`. LiteRT-LM reads the model in place and keeps its native cache under the report directory.

```sh
./gradlew :shared:jvmTest --tests '*AudioFileHarnessTest' \
  "-PvoiceFile=../Private/samples/10 Listening to the Angels.mp3" \
  "-PvoiceModel=$HOME/Library/Application Support/com.google.AIEdgeGallery/Documents/Gemma_4_E4B_it/v2/gemma-4-E4B-it.litertlm" \
  -PvoiceLocale=en-US -PvoiceTranslationLocale=zh-CN
```

Gemma processes 20-second windows and records the audio offsets, elapsed inference time, and final model output for each window. Use `-PvoiceStartSeconds=40 -PvoiceMaxSeconds=20` for a bounded test. The model can mishear or generate lyrics during sections with accompaniment. Use reference text and marked audio intervals to judge accuracy.

| Fixture | What to compare |
| --- | --- |
| Short spoken dictation | Partial text converges to the spoken phrase, and final text goes into the selected draft without sending. |
| Fast, accented, and foreign-language speech | Compare each final with a reference transcript. Run with the source locale and with the system locale. |
| Speech with instrumental backing | Compare isolated speech and a matched mix to measure recognition degradation. |
| Singing with accompaniment | Mark lyric phrases, melisma, sustained notes, and nonlexical vocals such as “la” and “ah”. Inspect text and band activity at the marked times. |
| Silence and full-scale PCM | Confirm near-zero silence and spectral decay after a note. Verify the full-scale sample count and that the visualizer stays within bounds. |

## Live mic checks

1. In Regular and Virtual chat, start dictation while **Read aloud** is playing. Confirm it stops before speech input begins.
2. Speak, switch between Bars and Wave, then finish with **Use text**. Check the cursor, surrounding draft text, and persistence after reopening the chat.
3. Try **Discard**, then dictate again and switch chats. Confirm only the interrupted partial is saved in the originating chat.
4. Check reduced motion, microphone denial, and a device without an on-device speech model. Check icon-only mode and desktop icon-and-label mode.

Headless JVM captures are written to `composeApp/build/reports/voice`.
