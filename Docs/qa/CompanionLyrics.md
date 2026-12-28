# Chat recordings, lyrics and contextual assistance

## Acceptance map

| Check | Implementation | Evidence |
| --- | --- | --- |
| Reopen a sent recording without a model or a new send | `AttachmentStore.playback`, `ChatRecording.kt`, `CharacterInteractionViewModel.recording` | Chat resolves the original prompt within the current session. The managed file must still exist and match its recorded size. The card, full player and mini player use one `MusicViewModel`. |
| Keep speech readable and songs structured | `AudioTurnProcessor.kt`, `LyricTranscript.kt`, `AttachmentTray.kt` | `LyricTranscriptTest` exercises automatic detection, manual overrides, absolute timestamps and uncertain timing. Transcribe uses automatic detection. Lyrics and Speech explicitly choose a format before Send. |
| Preserve the order of repeated lines and translations | `MusicLyrics.kt`, `LyricReader.kt`, both Markdown parsers | `MusicLyricsTest` checks repeated phrases, seeking, edition priority and bilingual LRC round trips. `MusicRenderingTest` covers both Markdown settings, night and day themes, an active cue and inline transport. |
| Save and select versions for one track | `CompanionFiles.kt`, `LyricLibraryButton.kt`, platform LRC exporters | `CompanionFilesTest` reopens the private store and checks separation and interrupted requests. Manual selection takes precedence. Automatic mode prefers synchronized track lyrics, then synchronized library editions. Desktop checks a matching .lrc alongside the track. Import is explicit on mobile. |
| Limit assistant context while keeping visible history | `AssistantOverlay.kt`, `AssistantViewModel.kt`, `FileAnalysisPage.kt` | The first Send after reopening, navigating, changing the selection or changing provider offers the latest unarchived thread for that page or a new chat. Continue uses up to six completed pairs on the selected branch after its latest context boundary. New Chat starts with empty history. Quoting explicitly includes up to 4,000 characters of a prior reply. No file contents are attached merely by opening a page. |
| Keep translation bound to the original track | `AssistantViewModel.kt`, `MusicRenderingTest.sentRecordingAndContextPanelStayInteractive` | Translation uses numbered text in batches of twelve. A count or sequence mismatch fails the turn. Each result retains the source track key and original lyrics. Save and load is explicit. |

## Matching an existing lyric sheet

`LocalLyricSync` pins an on-device request to the selected model, keeps progress outside the dialog, and binds writes to the source track. `LyricAligner` reuses `AudioTurnProcessor` and `LyricTranscript`, then aligns the recognized phrases in order. It uses normalized text only for matching. The saved text comes from the supplied lyric sheet. Transcript window markers, missing lines and display estimates never become LRC cues.

- `LyricAlignmentTest` covers repeats, multilingual matching, silence, sustained energy changes, interruption and missing completion. `MusicLyricsTest` checks partial bilingual export. `CompanionFilesTest` checks the private LRC, edition persistence and stale-write rejection.
- `MusicRenderingTest.localSyncShowsProgressRetryAndPartialCoverage` renders four states at narrow width. `partialSearchInputWhilePlayingKeepsOnlyTheLatestResult` sends individual key events while the simulated transport is playing and checks the bulk action.
- To exercise the real model, supply `MAIDEN_ALIGN_TRACK` as the path of a local song with embedded plain lyrics alongside `MAIDEN_LYRIC_MODEL` in the optional test below. Install FFprobe on PATH. The test records counts without logging the words or modifying the source. Results vary by track, model, and inference settings. Counts measure coverage and cannot establish timing accuracy.

## Project conversations

The floating assistant is hidden on Chat. Elsewhere, **More options** expands the one-line composer. **Open Chat** goes to the latest unarchived conversation for that page, or the ordinary Chat screen if there is no match. The shortcut becomes available again after generation stops or finishes.

- `AssistantProject.kt` assigns page identities separately from folders. All pages share the built-in Default folder. Each page keeps its own continuation prompt. Existing built-in folders merge into Default in one transaction, including archived chats. A manual move keeps the original page identity.
- `ChatDao.startProjectTurn` saves the question and opens a reply in one transaction. `ChatHistory.kt` shows Default alongside user folders. Default cannot be renamed or removed.
- `ChatRepository.prepareProjectHistory` links older assistant entries by screen and visit. Older entries have no original timestamp, so import uses the import time and preserves relative ordering. Unknown screen labels stay in the original journal.
- `MusicRenderingTest.sentRecordingAndContextPanelStayInteractive` checks saved turns, continuation, a fresh thread, archive filtering, deletion and repeat import. `HistoryFoldersTest` renders compact and wide layouts. Check the actual navigation shortcut and confirmation dialog interactively on each target.

## Reproduce on macOS

Run with JDK 21 from `AndroidMaiden/`. The native playback checks use silence and the selected sample stays on the machine.

```sh
export MAIDEN_MUSIC_SMOKE=1
export MAIDEN_MUSIC_SAMPLE="$PWD/../Private/samples/10 Listening to the Angels.mp3"
./gradlew --offline --continue :shared:jvmTest :composeApp:jvmTest :composeApp:assembleDebug :composeApp:lintDebug :composeApp:compileKotlinIosArm64 :composeApp:compileKotlinIosSimulatorArm64
MAIDEN_LYRIC_MODEL="$HOME/Library/Application Support/com.google.AIEdgeGallery/Documents/Gemma_4_E4B_it/v2/gemma-4-E4B-it.litertlm" ./gradlew --offline :shared:jvmTest --tests '*InstalledLyricsTest'
```

Review `composeApp/build/reports/music/` and the JUnit reports under each module's `build/test-results/jvmTest/`. The optional real-model test checks window count, completion and song formatting. It does not grade word recognition or vocal onset accuracy.

## Remaining manual checks

- Play a sent track, seek, open Music and return to chat. Check the position and verify that switching to dictation pauses music.
- In a long track, scroll the reader manually, resume following and seek backward past the first cue. Compare active lines with known synchronized lyrics. On plain lyrics, check that **Estimated timing** follows the playback fraction through a pause and a seek, and that export stays disabled. Transcription accepts proposed timestamps only near an observed energy rise. Percussion can create false matches. Group timestamps and untimed lines disable LRC export.
- Switch tracks while translating, save the finished version and reopen the original. Test canceled picks, missing media, denied file access and export to a new filename.
- In Files, select a scanned folder, inspect or remove its label, then ask for suggestions. Check context boundaries across screens and explicit quoting after restart.
- Check mobile audio focus, document pickers and export on authorized devices. Local transcription requires a provider and decoder that support segmented audio. Existing lyrics can be translated using text alone.

## Host observations

The JDK 21 macOS test processed all 20 windows from the supplied MP3 using the installed Gemma 4 E4B model. Song detection selected the lyrics block. Only three line markers survived the acoustic checks in that run, and the result included window-level groups. These are candidate starts. Their accuracy against a reference vocal track has not been measured. The optional WebGPU sampler library was unavailable and LiteRT selected its built-in sampler.

The desktop transport smoke test uses a silent WAV. The optional `MAIDEN_LYRIC_PROFILE` check reads a copy of the saved music folder preferences, scans those folders, selects a local song with lyrics and checks progression, pause and rewind with player gain set to zero. `MusicRenderingTest.lyricReaderFollowsPlaybackAndReturnsToTopBeforeTheFirstCue` checks the visible rows by tapping after a forward and backward seek. The macOS media bridge test exercised transport events. The headless recording card test clicked Pause, switched tracks during a simulated translation and verified the saved source key. The generated screenshots use fixture text and include both Markdown settings. These checks do not verify mobile playback, mobile permissions or the accuracy of a production translation.
