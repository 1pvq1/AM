# Music Announcer

Open **Skills → Extended functions → Music Announcer**. The Skills tree offers the same destination. Playback is available in both developer and standard modes. File protection blocks the picker and clears any active session.

## Choose music

Select **Add folder** to remember a folder and browse its tracks, including subfolders. Scanning leaves the play queue alone. **Choose files** still sends a selection directly to the queue.

* Open a folder by its name or use the search icon beside **Tracks** to browse all saved folders. Search by name, format or folder. Results refresh after a short typing pause. Bulk actions become available when the results match the current query. The sort menu groups the results by name, folder, date, format or size and reverses the order. Drag the floating index to jump between groups.
* Tap a track name to play it now. Use the plus icon to add a track or **Add all** to enqueue the displayed results in order. The first addition to an empty queue starts playback. Further additions preserve the current track and position and skip duplicates.
* **Add to queue** is the default. To start over, choose **Replace queue** in the source list or in the track browser’s menu. Empty and cancelled selections preserve playback.
* Refresh after adding or moving files. If access expires, use the folder icon to reconnect. The minus button forgets a folder without deleting its contents. An unavailable duration displays as a dash.

## Manage the queue

The position button opens **Play queue** and the folder icon opens **Library**. Both open in the same panel. The default **Overlay drawer** floats above the full player. Drag the leading grip to snap between a quick list, a standard browser and the expanded toolbar. Tap the dimmed player to close. On small screens, use Search to reveal the compact toolbar.

Choose **Settings → Developer → Music Announcer → Player panel → Resizable split** to put the panel beside the player on wide windows. Hover over the divider and drag it, or focus it and use the horizontal arrow keys. The app remembers the drawer width and the split proportion separately. Windows below 840 dp use the overlay so the player stays usable.

The view button in Play queue or a browsed folder offers four layouts.

| View | Behavior |
| --- | --- |
| List | Shows individual tracks. In Play queue the numbers follow playback order. |
| Grouped | Groups tracks by the selected sort field. Changing the sort only changes the presentation. |
| Grid | Shows a card for each album cover. Select a card to expand it in Tree. |
| Tree | Expands each cover into its albums or folders and their tracks. Library offers Add all. Play queue offers Play all, which brings the group together at its first position and retains the other tracks. |

The first album view reads local tags. You can cancel or retry. Tracks with matching artwork share a root. Missing artwork falls back to album or folder grouping and a record placeholder.

* Tap a queue entry to play it. Use the target button to return to the highlighted track. Filtering the library leaves this order alone.
* The row menu moves an entry up or down or removes it. Removing the playing track selects its successor, or the previous track at the end. A paused session stays paused. Clearing the queue requires confirmation and stops playback. Saved folders remain available.
* Bulk playback skips tracks that fail to open when more tracks remain. Select an unavailable entry to retry it, remove it, or play another track.

## Leaving the player

Switching screens in AndroidMaiden keeps the music, queue and progress. Reopening Music Announcer restores the last selected option and version. Quitting ends playback. The next start restores preferences and folder registrations without starting audio.

Open **Settings → Developer → Music Announcer** to choose a panel layout and configure two independent switches.

| Setting | Default | Effect |
| --- | --- | --- |
| Background playback | Off | Switching apps or locking the device pauses music. Turn this on to keep listening in the background on macOS and Android. |
| Mini player | Off | Show in-app controls for the active audio. Hiding them leaves Music Announcer playing. The native controls work with the mini player hidden. |

Opening a Files preview prepares the selected audio. Pressing Play there pauses Music Announcer and preserves its place. Starting music again stops the preview. Turning on file protection stops Music Announcer and removes its system media information.

## Playback and presentation

* [MusicViewModel](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicViewModel.kt) owns one app-wide queue, current track, selection status, metadata, level history and playback job. The full player, debugging bar and system adapters share its read-only state and transport methods. [MusicLibrary](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicLibrary.kt) keeps folder scans separate from playback.
* [MusicPlayer](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicPlayer.kt) runs one track per instance. By default, completion advances to the next entry and stops at the end. Repeat can loop the queue or the current track. Cancellation releases the player. A stalled load times out after 30 seconds.
* The [tuner](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicLayout.kt) groups four versions into three options. Select a tag directly. The arrows tune within the selected option and are disabled for single-version options. The queue, play state, position, repeat mode, and player volume stay with the session. Volume controls leave the operating system’s volume unchanged.

| Option | Version | Controls and presentation |
| --- | --- | --- |
| 1 · Original | [v1 Preview](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/features/fileSys/preview/AudioPreview.kt) | Shares the Material card and timeline with Files. The extension supplies previous, play or pause, and next. Files retains its ten-second jumps. |
| 1 · Original | [v2 Cover](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicCover.kt) | Pairs credits and lyrics with a portrait jacket. The seek bar shows recent audio peaks. Compact windows stack the jacket and text. |
| 2 · Classic | [v1](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/ClassicPlayer.kt) | Material 3 artwork, album tag, elapsed and total time, shuffle, transport and repeat. The footer opens the queue and controls volume and mute. |
| 3 · Vinyl | [v1](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/VinylPlayer.kt) | The [turntable](../../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/Turntable.kt) follows playback. Its 33⅓ and 45 RPM switch changes the visual rotation while the recording keeps its pitch and speed. The vertical fader adjusts player volume. Cue seeks to the beginning. Lifting the stylus pauses and rewinds. |

Artwork, credits and lyrics use local tags. Matching LRC timestamps pair original and translated lines. Vinyl centers the current line and lets the listener seek by tapping a timed cue. For plain lyrics, **Estimated timing** moves the visual highlight in proportion to elapsed time. For partly timed lyrics, scrolling follows the known cues and advances through the intervening lines. Estimates cannot identify vocal starts, drive seeking or be exported as LRC. For precise timing, import a matching LRC in **Lyrics library**. Manual scrolling pauses following until you choose the follow control or tap a timed line. The player never fetches missing content.

## Chat audio and lyrics

Use the recording card in chat to play, pause or seek. Open the player from the card to keep listening at the same position. When attaching a recording, choose **Transcribe · Automatic**, **Lyrics** or **Speech** in the preview and review the instruction before sending.

Use **Lyrics library** to read the complete track, import synchronized LRC or choose a saved edition. The player remembers that choice for the same track identity. Desktop also checks a matching filename with the .lrc extension. An independently imported copy can have a different identity.

### Follow the words during playback

In the lyrics reader and the cover and vinyl views, the accent color advances across the active line. Pause holds the highlight and seeking moves it with the playhead. Reduced motion keeps the whole active line highlighted.

Enhanced LRC files can supply word or phrase starts, for example `[00:01.00]<00:01.00>One <00:02.50>two`. The player follows these markers and retains them on export. With ordinary line cues, including local vocal matches, it estimates word starts within each displayed line. Estimated word times stay out of saved files.

### Sync existing lyrics to vocals

1. Select an on-device model that supports segmented audio and play a song with untimed lyrics.
2. Open **Lyrics library → Sync to vocals**. Audio stays on this device. The job can continue while the dialog is closed. Reopen it to see progress or cancel.
3. On success, the app selects a new edition for that track and saves a private LRC file. Use **Export LRC** to choose a separate location. On macOS choose a new filename. The original song, other lyric editions and existing files are preserved.
4. Check the matched line count. Only matched lines receive timestamps in the LRC. The player keeps all the original text, with estimated scrolling between cues. The model can miss or mistime vocals, especially over loud accompaniment. If nothing matches, try another audio model or import a timed LRC.

To return to the original, select **Track lyrics** or the previous edition. To retry with different timing, select the untimed source again.

### Transcription and translation

Open **Assistant** on the player to choose a recording or transcribe it with a compatible local audio model. Choose **Save and load** on the result. To translate, select the source lyrics, review the target language and send the text to the configured model. Saving a translation keeps the original and its timestamps. Ordinary transcript export requires complete line timing. The local alignment workflow can also export the matched subset of an existing song.

See [verification and platform limits](../../qa/CompanionLyrics.md).

## Platform support

| Target | Selection and playback |
| --- | --- |
| Android | The document picker supplies audio URIs and read access to selected directory trees. [MusicPlaybackService](../../../AndroidMaiden/composeApp/src/androidMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MusicPlaybackService.kt) connects the session to Media3. Music and Files share the existing audio focus and headphone disconnect rules. |
| iOS | The document picker copies single files and grants access to selected directories using bookmarks. AVAudioPlayer supplies transport and metering. Native media controls are deferred. |
| Desktop | FFprobe reads metadata and FFmpeg streams stereo PCM to Java Sound. Install both executables under `/opt/homebrew/bin`, `/usr/local/bin`, or `/usr/bin`, or set `MAIDEN_FFMPEG` to the absolute path of ffmpeg alongside ffprobe. On macOS, [MacNowPlaying](../../../AndroidMaiden/composeApp/src/jvmMain/kotlin/com/example/androidmaiden/presentation/ui/screens/music/MacNowPlaying.kt) uses the packaged [MediaPlayer bridge](../../../AndroidMaiden/composeApp/src/jvmMain/native/NowPlaying.m). |

On macOS and Android, the app supplies title, artist, available artwork, elapsed time and duration. It handles play, pause, previous, next and seek commands. The system decides which actions appear. Shuffle and repeat remain in the full player.

## Local verification

Use the installed macOS launcher in `~/Applications` for interactive checks. For development, run `./gradlew :composeApp:run` from `AndroidMaiden/` with JDK 21. Check that playback remains available when Developer mode is off. Pick a folder and confirm the queue stays empty until you add music. Add two tracks, seek, pause, and switch through all four versions. The position and queue should stay the same. Select a different entry and confirm playback starts. Turn on file protection to check that metadata disappears and playback stops.

```sh
./gradlew :composeApp:jvmTest --tests '*music.*'
./gradlew :shared:jvmTest :composeApp:jvmTest :composeApp:assembleDebug :composeApp:lintDebug :composeApp:compileKotlinIosArm64 --continue
```

The second command requires the Android SDK and an iOS-capable macOS host. The [JVM tests](../../../AndroidMaiden/composeApp/src/jvmTest/kotlin/com/example/androidmaiden/presentation/ui/screens/music/) write inspection PNGs under `composeApp/build/reports/music/`. Set `MAIDEN_MUSIC_SMOKE=1` for the Java Sound check with generated silence and the macOS bridge test. Set `MAIDEN_MUSIC_SAMPLE` to a local audio file with an embedded title and cover for additional renders. Those images include the supplied metadata and artwork. Keep them local. Set `MAIDEN_LYRIC_PROFILE="$HOME/.androidmaiden"` on macOS to test muted playback using a copy of the saved folder list and a local song with at least twelve lyric lines. Use `--rerun-tasks` if changing the optional inputs on an up-to-date build.
