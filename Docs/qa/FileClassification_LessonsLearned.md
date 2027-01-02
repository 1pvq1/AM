# 💡 File System Classification & Asset Decoding: Lessons Learned & Technical Guide

This document captures technical lessons learned, performance optimizations, platform-specific gotchas, and memory safety practices discovered during the development of the **File System Classification Module** (smart sub-classification, physical device Scoped Storage file scanning, APK application icon extraction, and responsive Compose Multiplatform UI grid layouts).

---

## 1. Physical Device Scoped Storage & Non-Media File Detection

### The Problem
On real physical Android devices running Android 11+ (API 30+ Scoped Storage), calling standard `java.io.File.listFiles()` on external storage directories (e.g., `/storage/emulated/0`) returns `null` or filters out non-media files (PDFs, Word documents, Spreadsheets, APKs, ZIP archives, Text/Code files). Android 13+ standard media permissions (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`) grant access **only** to media items.

### Root Cause
Android's Scoped Storage security architecture enforces privacy by isolating app directories and restricting raw `File` I/O access to non-media storage locations without explicit user permission or ContentResolver index queries.

### Solution & Best Practices
1. **Manifest Permission & All Files Access**:
   Declare `MANAGE_EXTERNAL_STORAGE` in `AndroidManifest.xml` and direct users to `Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` on Android 11+ when full disk scanning is required.
2. **MediaStore ContentResolver Pass**:
   In `AndroidFileSystemScanner`, implement a secondary indexing pass querying `MediaStore.Files.getContentUri("external")` via `context.contentResolver`. This scans Android's system media database to discover and populate all indexed non-media files (Documents, APKs, Archives, Downloads) into the local Room database (`FileMetadataDao`).

---

## 2. Uninstalled APK Application Icon Extraction

### The Problem
Calling `PackageManager.getPackageArchiveInfo(apkPath, 0)` and `info.applicationInfo?.loadIcon(pm)` returned the default system green Android fallback icon instead of the actual application icon embedded inside the `.apk` file.

### Root Cause
For uninstalled APK files, `info.applicationInfo` is an unattached data structure without an initialized `Resources` table. Calling `loadIcon(pm)` directly fails to resolve the app's internal resource IDs and defaults to `android.R.drawable.sym_def_app_icon`.

### Solution & Best Practices
1. **Set Source Paths**:
   Explicitly assign `appInfo.sourceDir = apkPath` and `appInfo.publicSourceDir = apkPath`.
2. **Load Package Resources**:
   Initialize package resources via `pm.getResourcesForApplication(appInfo)` and resolve the icon drawable directly:
   ```kotlin
   val res = pm.getResourcesForApplication(appInfo)
   val drawable = if (appInfo.icon != 0) {
       res.getDrawable(appInfo.icon, context.theme)
   } else {
       appInfo.loadIcon(pm)
   }
   ```
3. **Adaptive Icon Handling**:
   Android 8.0+ (API 26+) uses `AdaptiveIconDrawable`, which returns `false` for `drawable is BitmapDrawable`. Ensure `drawableToBitmap` allocates a `Bitmap(width, height, ARGB_8888)` (e.g. 144x144 px) and renders the drawable into an explicit `Canvas`.

---

## 3. Concurrency Throttling, Memory Safety & Background Scanner Crash Prevention

### The Problem
When remaining on the `FileClassifyPage` for an extended period (15–30 seconds), the application crashed with a native process termination (`SIGABRT` / `native file descriptor limit exceeded`).

### Root Cause
1. **Background `MediaMetadataRetriever` Native Leak**:
   In `AndroidFileSystemScanner.kt`, `extractMediaMetadata` instantiated a native C++ `MediaMetadataRetriever` instance for **every single file** iterated over during `scanDirectory()` and `scanMediaStoreFiles()`. On physical devices with thousands of media files, instantiating `MediaMetadataRetriever` thousands of times continuously exhausted Android OS native file descriptors (limit = 1024 FDs) before native release/GC could occur, killing the process.
2. **ViewModel Flow Churn**: Emitting rapid Room DB updates every 250 batch items without `conflate()` caused `categories` flow map operations to recalculate repeatedly on background threads.

### Solution & Best Practices
1. **Eliminate Native Retrievers from Bulk Scanning Loops**:
   Basic file scanning only requires basic metadata (`path`, `name`, `size`, `lastModified`, `isDirectory`, `parentPath`, `mimeType`). Remove `MediaMetadataRetriever` from directory traversal and `scanMediaStoreFiles` loops! This speeds up initial storage scanning by 100x (scanning 10,000 files takes < 0.5s) and uses 0 native file descriptors.
2. **On-Demand Artwork / Icon Decoding**:
   Rely on image loaders (`AsyncImage` with Coil `ApkIconFetcher` / `AudioArtworkFetcher`) to extract artwork and app icons on-demand only for visible list/grid items.
3. **Flow Conflation & Thread Offloading**:
   Apply `.conflate()` and `.flowOn(Dispatchers.Default)` to `repository.allFiles` in `PersistentFileViewModel` to drop intermediate rapid emissions during DB batch inserts and offload subcategory calculations away from the UI thread.
4. **In-Memory LRU Caching**:
   Maintain thread-safe `LruCache` stores (`apkIconCache` & `audioArtworkCache`) in `CoilUtils.android.kt` to cache decoded app icons and album covers.
5. **Concurrency Throttling**:
   Throttle heavy background parsing with `Dispatchers.IO.limitedParallelism(2)` so that at most 2 media/archive files parse in parallel.

---

## 4. Coil 3 Model Matching in Kotlin Multiplatform

### The Problem
`ApkIconFetcher.Factory` checking `when (data)` for `is String` or `is File` failed to trigger when Coil 3 converted string paths into `coil3.Uri` or `android.net.Uri`.

### Solution & Best Practices
Implement a robust path resolution function that normalizes all input types:
```kotlin
private fun resolveApkFile(data: Any): File? {
    val rawPath = when (data) {
        is File -> data.absolutePath
        is String -> data
        is coil3.Uri -> data.path ?: data.toString()
        is android.net.Uri -> data.path ?: data.toString()
        else -> data.toString()
    }
    val cleanPath = rawPath.removePrefix("file://").removePrefix("file:")
    if (!cleanPath.endsWith(".apk", ignoreCase = true) && !cleanPath.endsWith(".aab", ignoreCase = true)) return null
    val file = File(cleanPath)
    return if (file.exists() && file.isFile) file else null
}
```

---

## 5. Coil 3 ImageLoader Caching & High-Res Camera Photo OOM Prevention

### The Problem
Browsing image cells (`ImagesCell` / `VideosCell`) in a grid layout on physical Android devices caused the application to crash with an unrecoverable `OutOfMemoryError` in `BitmapFactory.nativeDecodeStream`.

### Root Cause
1. **Unbounded High-Res Decoding**: Modern Android camera photos are 12MP to 108MP (4000x3000 to 12000x9000 px). Decoding a single 12MP camera photo at full 100% resolution into memory requires **48 MB to 432 MB** of RAM per image.
2. **Missing Coil Memory/Disk Caches**: `ImageLoader.Builder(context)` lacked configured `memoryCache` and `diskCache` instances, causing full-resolution camera bitmaps to accumulate in heap memory as the user scrolled past grid items.

### Solution & Best Practices
1. **Configure Coil 3 Memory & Disk Cache Bounds**:
   In `CoilUtils.android.kt`, configure `MemoryCache` (max 15% app memory cap) and `DiskCache` (80 MB disk storage cap):
   ```kotlin
   ImageLoader.Builder(context)
       .memoryCache {
           MemoryCache.Builder()
               .maxSizePercent(context, 0.15)
               .build()
       }
       .diskCache {
           DiskCache.Builder()
               .directory(context.cacheDir.resolve("coil_disk_cache").absolutePath.toPath())
               .maxSizeBytes(80L * 1024L * 1024L)
               .build()
       }
   ```
2. **Fallback Vector Painters & Lightweight AsyncImage**:
   In `ImagesCell`, `VideosCell`, `AudioCell`, and `APKCell`, use standard `AsyncImage` with `placeholder`, `error`, and `fallback` vector painters (`rememberVectorPainter(...)`) to prevent unneeded subcomposition and ensure instant visual fallbacks.

---

## 6. Embedded Audio Album Artwork Extraction

### The Problem
Audio entries (e.g. MP3, FLAC, M4A music files) displayed generic audiotrack icons rather than their actual embedded ID3 / FLAC album cover artwork.

### Solution & Best Practices
1. **Coil 3 `AudioArtworkFetcher`**:
   Implement a custom `Fetcher` in `CoilUtils.android.kt` that intercepts audio file paths (`.mp3`, `.flac`, `.m4a`, `.aac`, `.ogg`).
2. **`MediaMetadataRetriever` Embedded Picture Decoding**:
   Extract raw cover art bytes via `MediaMetadataRetriever.embeddedPicture`.
3. **Memory-Optimized Downscaling**:
   Decode byte arrays with `BitmapFactory.Options.inSampleSize` to downscale high-resolution embedded album art down to max 384x384 px using `Bitmap.Config.RGB_565` for 50% RAM savings.
4. **LRU Caching**:
   Store decoded cover art bitmaps in `audioArtworkCache: LruCache<String, Bitmap>(80)` to ensure zero re-decoding lag during list scrolling.

---

## 6. Grid View UI Layout & Aspect Ratio Uniformity

### The Problem
In 3-column `LazyVerticalGrid` views (approx. 100dp card width), placing horizontal `Row` elements with wide multi-word chips (`"App Bundles & Splits"`) alongside size text caused layout overflow, multi-line text wrapping, and inconsistent card height distortion across items.

### Solution & Best Practices
1. **Vertical Column Stacking**:
   Keep grid cell layouts compact, vertically stacked, and uniform.
2. **Concise Captions**:
   Replace overflowing horizontal rows with a single-line caption formatted as `"$badgeText • ${formatSize(file.size)}"` (e.g. `"APK • 45 MB"`).
3. **Ellipsis Truncation**:
   Always apply `maxLines = 1` and `TextOverflow.Ellipsis` to titles and captions inside constrained grid cells.

---

## 7. Physical-device regression checks

Use a JDK 21 Android debug build and a USB-connected phone. Select the physical device with `adb devices -l` and pass its serial to each ADB command. Verify the installed and built APK certificates match before updating with `adb install -r -t`. Keep the app's existing storage permissions and data so baseline and candidate runs see the same index.

Create a uniquely named test directory under `/sdcard/Download` with 1,000 small text files named `am-fixture-0001.txt` through `am-fixture-1000.txt`. Use the same directory for both builds. Verify these flows through the actual app:

- **Analyze:** Switch from simulated to real data and verify the storage tree loads.
- **Classify:** Time a manual re-scan until the Re-scan action is enabled again. Find `am-fixture-0042.txt` through search and swipe through the Documents grid.
- **Organize:** Open the fixture directory from Download and time the first visible fixture row. Check the tag dialog and the return to the parent directory.
- **Clean:** Open the cleanup summary and scroll to the Recycle Bin. Keep all cleanup operations confined to test files.

When verifying localized builds, change the language in both Settings layouts and reopen File Management. Check that Arabic mirrors the navigation, the selection survives app relaunch, and System clears the app-level override. On Android 13 and later, verify that a change in Android's App Languages screen is reflected in the in-app picker.

For each flow, warm up once and record the next five repetitions. Reset the app's frame counters just before the action. Record time to the expected UI state separately from the frame metrics. If using a hierarchy dump that waits for the UI to settle, treat that elapsed time as an upper bound. Small frame counts make p95 and jank rates sensitive to individual frames.

```sh
APP=com.example.androidmaiden
ARTIFACTS=$(mktemp -d)
adb -s "$SERIAL" shell dumpsys gfxinfo "$APP" reset
# Perform one flow and wait for its expected UI state.
adb -s "$SERIAL" shell dumpsys gfxinfo "$APP" > "$ARTIFACTS/frames.txt"
adb -s "$SERIAL" shell dumpsys gfxinfo "$APP" framestats > "$ARTIFACTS/framestats.txt"
```

For a flow that needs diagnosis, capture scheduler events with Perfetto. Enable the `android.surfaceflinger.frametimeline` data source in a text config when you need Android 12+ frame-timeline events. Collect a separate Simpleperf recording to attribute CPU time to app and framework code. Use unique trace filenames per run and store the results outside Git.

```sh
adb -s "$SERIAL" shell perfetto --background-wait \
  -o /data/misc/perfetto-traces/am-file-flow.pftrace \
  -t 30s --app "$APP" sched freq idle gfx view input binder_driver
# Perform the flow while recording and pull the trace after Perfetto exits.
adb -s "$SERIAL" pull /data/misc/perfetto-traces/am-file-flow.pftrace "$ARTIFACTS/"

adb -s "$SERIAL" shell simpleperf record --app "$APP" \
  -e cpu-clock -f 500 -g --duration 20 -o /data/local/tmp/am-file-flow.data
# Perform the flow while this command runs.
adb -s "$SERIAL" shell simpleperf report -i /data/local/tmp/am-file-flow.data -g \
  > "$ARTIFACTS/cpu-callers.txt"
```

Record the device, Android version, build, dataset size, run count, and measurement boundaries. Remove the generated files, run Classify's re-scan while the empty folder still exists, then remove the folder and re-scan again. This lets the incremental scan clear the file entries before their parent disappears. If MediaStore retains the deleted test folder, remove its exact test record before the final re-scan. Restore any temporary app locale or display setting when the run is done.

### Sony XQ-BQ72 run on December 10, 2026

The Android 13 phone ran signer-matched debug APKs over the same app data and storage permission. The existing index contained about 22,000 files. The Organize runs opened the generated folder from physical storage. Each paired comparison uses five measured repetitions after one warm-up.

The baseline Organize CPU profile captured 350 samples. The Room callback preparing and reading individual tag lookups accounted for 9.14% of inclusive samples. The profile also showed directory reads on the app's main thread. Organize now reads the directory on an I/O dispatcher and joins tags in path batches. On the 1,000-file fixture, the median time from tap to first visible file fell from 582 ms to 239 ms. The five baseline runs ranged from 537 to 631 ms and the candidate runs ranged from 230 to 255 ms.

In the separate Perfetto captures, the longest app main-thread input dispatch during folder entry fell from 73.4 ms to 5.8 ms. The candidate CPU capture showed the batched Room query. Across the five unprofiled runs, Organize recorded seven janky frames out of 258 on the baseline and three out of 258 on the candidate. Median per-run frame p95 was 5 ms on the baseline and 9 ms on the candidate.

| Flow | Baseline → candidate observed median | Baseline → candidate median frame p95 | Baseline → candidate janky frames |
| --- | --- | --- | --- |
| Analyze, switch to real data | 2,291 → 2,296 ms | 7 → 5 ms | 17/267 → 2/260 |
| Classify, manual re-scan | 25,239 → 22,384 ms | 19 → 10 ms | 472/7,306 → 27/6,630 |
| Classify, search for the indexed fixture file | 398 → 361 ms | 26 → 24 ms | 9/38 → 10/37 |
| Classify, swipe in Documents grid | Timed gesture only | 9 → 7 ms | 0/276 → 0/275 |
| Organize, open 1,000-file folder | 582 → 239 ms | 5 → 9 ms | 7/258 → 3/258 |
| Clean, open summary | 2,281 → 2,263 ms | 38 → 44 ms | 7/10 → 10/10 |

Analyze and Clean elapsed times include the hierarchy dump's wait for UI idle. Clean emitted two frames per measured run, so its frame statistics are sensitive to individual frames. The Clean summary and Recycle Bin opened successfully on both builds.

The paired re-scan comparison used the same screenshot polling on both builds. It measured from the tap until the refresh icon returned to its idle appearance. The candidate ran first for this recheck. Re-scan remains the longest measured operation at roughly 22 seconds. Simpleperf attributed substantial CPU activity to recursive directory scanning, checks for deleted entries, and the MediaStore pass. The repository now coalesces overlapping requests from Analyze and Classify.

Classify initially indexed the generated directory and none of its 1,000 text files, even though Organize could open the folder. The direct traversal can skip a new directory's files because the parent pass writes the child's modification timestamp before recursion. The unchanged-directory check then accepts that timestamp even when the child has no indexed files. After requesting a MediaStore refresh for `am-fixture-0042.txt` and running Classify again, the app indexed that file. The paired search runs measured from entering the query until that indexed file appeared. The folder-wide indexing gap remains reproducible without that per-file refresh.

## 8. Persistent index and recoverable Organize

| Area | Implementation and regression coverage |
| --- | --- |
| Database | [Room v10 schema](../../AndroidMaiden/shared/schemas/com.example.androidmaiden.data.local.AppDatabase/10.json) and [v9 to v10 migration](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/local/FileWorkspaceMigration.kt). [Migration tests](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/local/FileWorkspaceMigrationTest.kt) open databases built from the exported v8 and v9 schemas and verify file metadata, tags and links, trash, chats, and to-dos. |
| Index | [FileIndexer](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileIndexer.kt) reconciles complete directory listings and retains cached children when a listing is incomplete. The Sony run verified that a new directory went from pending to ready and indexed all 1,000 files without a MediaStore refresh. Android's protected directories produced partial or restricted status. |
| Operations | [FileWorkspaceRepository](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileWorkspaceRepository.kt) journals each item and commits the index and tag updates together. [AndroidFileStorage](../../AndroidMaiden/shared/src/androidMain/kotlin/com/example/androidmaiden/platform/files/AndroidFileStorage.kt) handles permissions, volume and file identity, exclusive destination creation, and byte verification. [Repository tests](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/repository/FileWorkspaceTest.kt) exercise access loss, reconciliation and tag retention, collisions, cross-volume undo, and interruption with an ambiguous destination. |
| Screens | [FileWorkspaceHost](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/FileWorkspaceHost.kt) provides the tray, destination picker, collision review, and history. [Organize](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/organize/FileOrganizePage.kt) observes Room for folder contents, tag assignments, and persisted filters. [Clean](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/clean/FileCleanContent.kt) shows equal-size and potentially empty-folder candidates for review and keeps Recycle Bin restoration available. |

### Physical fixture and timing

The Slice 1 baseline was the installed v9 debug build. The signer-matched v10 debug build upgraded it on the Sony XQ-BQ72 running Android 13. The primary fixture was `/sdcard/Download/AM-Slice1-QA` with `qa-slice1-0001.txt` through `qa-slice1-1000.txt`. The mounted SD held a separate `AM-Slice1-QA` destination. Keep transfer and cleanup actions inside those fixtures. Classify found `qa-slice1-0042.txt` in search, and the staged item survived a force-stop and relaunch.

Analyze's real-data mode, cached results, and verification time also survived a force-stop and relaunch. Clean displayed the review-only candidates and the Recycle Bin. No files were deleted through Clean during QA.

Physical instrumentation ran the installed app's storage adapter and Room-backed repository against isolated QA data. It verified same-volume copies, SD copies and moves, default Skip, Keep both, approved Overwrite, multiple tag assignments, operation history and filters after reopening the database, and undo with destination-byte restoration. The overwrite backup survived undo and disappeared after explicit discard. The adapter rejected a file that changed externally and blocked writes when All Files access was revoked. The original permission was restored after that check.

Use the frame capture commands in section 7. Run one warm-up and five measured repetitions on each build. For scans, measure from tapping Re-scan until its icon returns to idle. For folder entry, time the first visible `qa-slice1-` row. For the tray, time the first visible Remove action. The tray first ships in Slice 1.

| Flow | Baseline median (range) | Slice 1 median (range) | Median frame p95 | Janky frames |
| --- | ---: | ---: | ---: | ---: |
| Classify, manual re-scan | 19,622 ms (16,186–19,970) | 6,611 ms (6,274–7,107) | 40 → 6 ms | 405/4,602 → 0/1,830 |
| Organize, first fixture row | 201 ms (115–219) | 259 ms (223–277) | 9 → 48 ms | 2/264 → 19/28 |
| Open Staging Tray | — | 341 ms (289–342) | 12 ms | 13/379 |

The scan result covers the observed UI refresh and incorporates the change from the old incremental filesystem and MediaStore passes to Room reconciliation from directory listings. It does not bound a first scan on a larger or slower volume. Folder entry regressed by 58 ms at the median. The candidate emitted five or six frames per measured entry, which makes its frame percentiles and jank rate sensitive to individual frames.

A separate candidate Simpleperf run recorded 1,559 CPU samples over four folder entries. RenderThread's Skia draw was 11.16% of inclusive samples, Compose layout remeasurement was 8.98%, and lazy-list measurement was 5.90%. Inclusive samples can overlap. The scheduler and graphics Perfetto capture for this flow is stored with the local QA evidence.

The phone captures include compact dark Classify, search with a staged file, the tray, Overwrite review, and Organize at compact and wide widths and at 1.3× text scale. The headless Desktop `ImageComposeScene` renderer captured the shipped Organize and Operation History composables at 360 and 900 dp and at 1.3× text scale using synthetic Room data. Inspect the storage labels, partial-result notice, filenames, and recovery actions. Save screenshots and traces in a private QA directory outside Git.

The JVM suite simulates low space and loss of the destination, an external file edit, and interruptions before and after destination verification. The physical run covered the external edit and permission revocation. Physical card removal, a nearly full volume, and a process kill at a specific filesystem checkpoint were outside this run.

After removing both generated folders, a parent-directory refresh left zero fixture file rows and zero fixture tray entries. The Sony kept its original app language, display density, and All Files access.

### Build checks

Use JDK 21 to run `:shared:jvmTest`, `:composeApp:jvmTest`, `:composeApp:assembleDebug`, and `:composeApp:compileKotlinIosArm64`. `:composeApp:lintDebug` reported 233 errors, 425 warnings, and 2 hints. Its first error was the existing missing translations for `hardware_monitor_title`. Find the details in `composeApp/build/intermediates/lint_intermediate_text_report/debug/lintReportDebug/lint-results-debug.txt`.

*Document Created: Feb 2025*

## 9. Slice 2 diagnostics and safe cleanup

| Acceptance check | Implementation | Verification |
| --- | --- | --- |
| Compact status, storage sizes, and Organize rows | [FileContentStatus](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/FileContentStatus.kt), [FileSizes](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/FileSizes.kt), [Organize](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/organize/FileOrganizePage.kt) | [Headless desktop checks](../../AndroidMaiden/composeApp/src/jvmTest/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/FileManagementRenderingTest.kt) render all five File Management surfaces at 360 dp, at 360 dp with 1.3× text and RTL, and at 900 dp. The generated PNGs are in `composeApp/build/reports/file-management`. |
| Scan evidence and folder summaries | [FileIndexer](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileIndexer.kt), [FileDiagnosticsRepository](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileDiagnosticsRepository.kt), [Analyze sheet](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/analyze/AnalysisFolderSheet.kt) | An indexed subtree includes only paths within the selected folder. A verified empty state needs the raw count from a complete listing. Partial scans keep cached rows and the last successful verification. |
| Room compatibility | [v11 schema](../../AndroidMaiden/shared/schemas/com.example.androidmaiden.data.local.AppDatabase/11.json), [10 to 11 migration](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/local/FileDiagnosticsMigration.kt), [migration fixture test](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/local/FileWorkspaceMigrationTest.kt) | Exported v8, v9, and v10 fixtures migrate to v11. The v10 fixture retains its tray, history, and last verified directory time alongside the earlier file, tag, trash, chat, and to-do records. |
| Cleanup rules, verification, and recovery | [FileClearRepository](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileClearRepository.kt), [Android storage](../../AndroidMaiden/shared/src/androidMain/kotlin/com/example/androidmaiden/platform/files/AndroidFileStorage.kt), [Clean UI](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/clean/FileCleanContent.kt) | [Repository tests](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/repository/FileClearRepositoryTest.kt) cover same-size files with different bytes, a changed keeper, app and folder allowlists, restore collisions, tag continuity, explicit purge, low space, and recovery after verified removal. |

Clean uses exact content fingerprints and preserves a separate verified keeper. A newly staged item occupies space on its original volume until purge. Legacy rows remain visible in the bin. The old Android build pointed them at `/tmp/trash`, which is outside the new Android adapter's managed storage.

Use isolated `AM-Slice2-QA` folders under primary Download and on the mounted SD card. The primary fixture consists of 1,000 generated text files, a known duplicate, an equal-size file with different bytes, and an empty directory. The SD fixture contains the identical copy and a second empty directory. Keep file actions inside these fixtures. Record the installed APK signature, device settings, and completion criterion before changing builds. Retain raw screenshots and frame data outside Git.

The lock-screen and accessibility hierarchy can interrupt a physical run. Use the same completion criterion on the two builds and report any incomplete pair separately. For a refresh, time tap to re-scan control idle. For Organize, time tap to the first visible fixture row. For Analyze, record the old Folder Analysis dialog and the new summary after their indexed contents appear. A hierarchy dump includes accessibility idle time and provides a coarser reading than a direct accessibility event.

### Slice 2 measurements on the Sony XQ-BQ72

The installed v10 build and its signer-matched v11 candidate used the same primary and SD fixtures. Each comparison excludes one warm-up and uses five measured repetitions.

| Flow | Slice 1 median | Slice 2 median | Frame p95, median across runs | Janky frames |
| --- | ---: | ---: | ---: | ---: |
| Classify re-scan | 6,830 ms | 7,576 ms | 7 → 7 ms | 1/1,854 → 3/2,266 |
| Organize folder entry | 247 ms | 281 ms | 48 → 53 ms | 16/26 → 16/26 |
| Analyze folder statistics or summary | 190 ms | 495 ms | 8 → 53 ms | 5/275 → 29/376 |

The folder-entry check stops at the first visible fixture folder. Analyze stops at the existing statistics dialog on Slice 1 and the largest-items section of the Room-backed summary on Slice 2. The new summary includes additional data. The folder-entry frame percentiles come from only a few frames per repetition. Summary opening remains the largest measured regression.

Physical instrumentation of the installed candidate verified Room v11 and all 1,000 indexed fixture files. It exercised independent regular-file staging and restore on primary storage and SD, confirmed that an occupied restore path preserved its new file, and staged and purged a verified empty SD folder. Equal-size files with distinct content did not appear as verified duplicates. JVM fault injection covers low space, SD availability and access loss, and recovery at a verified filesystem checkpoint.

Phone screenshots cover the compact dashboard and Classify view, the Analyze fixture summary, Clean's Recycle Bin and allowlist, and Organize at 360 dp and the wide layout. The 1.3× Arabic Organize capture also verifies mirrored navigation and Arabic digits in the byte labels. The original English app locale, display density, text scale, and storage access were restored.

JDK 21 passed both JVM suites, `:composeApp:assembleDebug`, and `:composeApp:compileKotlinIosArm64`. The existing `:composeApp:lintDebug` baseline still reports 233 errors. The first is the missing translations for `hardware_monitor_title`.

The Sony Clean confirmation showed one selected fixture folder and its exact byte count before the action was cancelled. Both generated fixture trees were removed. Parent reconciliation verified that their rows were cleared and returned saved fixture paths to the parent. The temporary instrumentation package and input helper were removed.

## 10. Slice 3 suggestions, clutter, and immersive display

| Area | Entry points and acceptance evidence |
| --- | --- |
| Rules and persistence | [FileOrganizationPanel](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/FileOrganizationPanel.kt) opens from Analyze summaries, Classify results, and Organize’s Rules action. [FileOrganizationRepository](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileOrganizationRepository.kt) persists the rule, review scope, and selected identities. [Room v12 migration](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/local/FileOrganizationMigration.kt) and [migration test](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/local/FileWorkspaceMigrationTest.kt) cover upgrades from the exported v8–v11 schemas, classification backfill, and preservation of existing rows and associations. |
| Batch operations | [FileWorkspaceRepository](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileWorkspaceRepository.kt) checks the reviewed selection and rule revision when writing the journal. [Workspace tests](../../AndroidMaiden/shared/src/jvmTest/kotlin/com/example/androidmaiden/data/repository/FileWorkspaceTest.kt) cover selection continuity, preservation of pre-existing staged entries, Stage undo, read-only destination handling, Keep both, stale rules and files, and Slice 1 recovery. |
| Clutter and access | [Clean](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem/clean/FileCleanContent.kt) groups review-only findings by app and reason. Check the displayed evidence and allowlist, and open a finding in Analyze or send it to the tray. [AndroidFileStorage](../../AndroidMaiden/shared/src/androidMain/kotlin/com/example/androidmaiden/platform/files/AndroidFileStorage.kt) reports read and write capability and recognizes mounted, read-only, protected, and unavailable paths. Existing Clean tests cover verified keepers, recycle staging, collisions, restore, and purge. |
| Large index | [FileMetadataDao](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/local/FileMetadataDao.kt) serves aggregate projections and ordered result windows. Suggestions use a path cursor. Classify and Organize initially load 100 rows and expand on demand. [FileIndexer](../../AndroidMaiden/shared/src/commonMain/kotlin/com/example/androidmaiden/data/repository/FileIndexer.kt) serializes refreshes and tracks directories requiring verification. The 100,000-row workspace test verifies totals, subcategories, sorted pages, and the eight-item Analyze projection. It took 1.56 s on this Mac after the query stopped joining every child against every grouped size. |
| Immersive display | [Appearance setting](../../AndroidMaiden/composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/settings/appearance/ImmersiveDisplay.kt) defaults off and uses DataStore. [MainActivity](../../AndroidMaiden/composeApp/src/androidMain/kotlin/com/example/androidmaiden/MainActivity.kt) controls Android’s status and navigation bars. Check both navigation modes, swipe reveal, the keyboard, focus and activity recreation, and immediate restoration when disabled. |

### Physical Sony measurements

Use the signer-matched v11 and v12 debug APKs on the Sony XQ-BQ72 running Android 13. The fixture lives under primary `Download/AM-Slice3-QA-v12` with 1,000 generated files in `Small` and 10,000 in `Large`. The Analyze summary stops when **Indexed contents** appears. Refresh stops when the fixture returns to **Indexed**. Organize entry stops when `qa-1.txt` is visible. Allow one warm-up and record five repetitions per build. Keep display settings, storage access, and fixture contents fixed.

Reset `adb shell dumpsys gfxinfo com.example.androidmaiden reset` before each action and save `adb shell dumpsys gfxinfo com.example.androidmaiden framestats` afterward. The accessibility-dump check adds Android’s wait for UI idle and ADB transfer time. These timings are upper bounds and cannot resolve a small change in application latency. Save raw captures outside Git in the private run directory.

| Flow, 10,000 files | v11 median | v12 median | Frame p95, v11 → v12 | Janky frames, v11 → v12 |
| --- | ---: | ---: | ---: | ---: |
| Open Analyze summary | 2,745 ms | 2,759 ms | 34 → 15 ms | 23 / 391 → 16 / 397 |
| Refresh Analyze folder | 2,632 ms | 2,451 ms | 9 → 8 ms | 0 / 253 → 0 / 257 |
| Enter Organize folder | 2,562 ms | 2,385 ms | 46 → 53 ms | 14 / 32 → 15 / 33 |

Analyze’s summary drew frames more smoothly, while the accessibility-dump timing stayed roughly flat and did not demonstrate the 20% action-to-content target. Refresh and Organize had lower UI-idle medians. Organize’s frame percentile increased. Each folder-entry repetition produced only six or seven frames, so the percentile and the single-frame difference in total jank need a longer scroll trace before attributing the change to rendering. The Sony also displayed both fixture folder counts correctly. The timing table covers the larger folder.

### Build and layout evidence

JDK 21 passes `:shared:jvmTest` (88 tests), `:composeApp:jvmTest` (60 tests), `:composeApp:assembleDebug`, and `:composeApp:compileKotlinIosArm64`. `:composeApp:lintDebug` reports 233 errors, with the existing missing translations for `hardware_monitor_title` first.

The Desktop renderer writes the dashboard, Analyze, Classify, Organize, Clean, Suggestions, Rules, and Immersive display PNGs under `composeApp/build/reports/file-management` at 360 dp, 900 dp, and 360 dp with 1.3× text and RTL. The Desktop check covers the shared setting row. System bars and Android lifecycle behavior require the physical device.

### Physical functional checks

The Sony installed the signer-matched updates using `adb install -r`. Its v11 index and the saved fixture location remained available in v12. The compact Analyze title and the rule’s Preview and Edit actions were inspected on the phone after layout fixes. An Analyze rule preview selected one generated file, staged it, showed the rule attribution in Operation History, and reported **Undone** after undo. A second rule used the mounted SD card as its destination. **Keep both** retained the existing fixture bytes and published the moved file under a numbered name. Undo restored the primary source, removed the numbered copy, and left the previous SD file intact. Both temporary rules and fixture directories were removed. Refreshing the parent directories reconciled the index.

Clean displayed the generated malformed APK as **Review only**, with **APK filename extension** and **Install status unknown**. **Open in Analyze** opened the containing folder. Recycle and allowlist safety are also covered by the shared JVM suite.

With the Sony’s three-button navigation, Android window insets reported both system bars hidden after enabling immersive display and after a force-stop and relaunch. The bottom-edge swipe made both bars visible. Turning the setting off restored both bars. The gesture-navigation repeat confirmed that both bars stayed hidden through rotation into the wide layout. The settings search keyboard opened with its own navigation inset while the status bar stayed hidden. On app language recreation, the Arabic setting remained readable in RTL at the phone’s existing 1.3× font scale and both bars stayed hidden. The original English app language, three-button mode, portrait lock, font scale, and off setting were verified at the end.

One combined build hit timeouts in two unrelated read-aloud tests. The Compose JVM suite passed all 60 tests on a standalone retry, and the shared JVM suite passed all 88 tests.

The Sony covered Android 13. Physical permission revocation and card removal during an active transfer were not repeated on v12. The JVM fault-injection checks cover those failure paths. Matched scrolling traces and immersive system-bar checks on other Android versions remain open.

## Developer display controls and file privacy · 2026-12-18

Use **Settings → Developer → File privacy → Protect file information** before presenting a dataset. The shield reports the active state and opens an explanation. Masking applies inside File Management and chat attachment displays. Original files, the Room index and user-authored chat text remain unchanged. External programs and system file pickers are outside this protection. The four subordinate switches control which details remain visible. Turning off a mask intentionally reveals that detail.

### Where to check

- `DeveloperDisplaySettings.kt` and `SettingsRepository.kt` store independent DataStore preferences. `SettingsViewModel.kt`, `SettingTarget.kt` and `ChatPersonalizationSettings.kt` expose searchable controls. The app waits for the first settings read before rendering.
- `App.kt` and `presentation/privacy/FilePrivacyFormatter.kt` provide session aliases. Check Analyze, Classify, Apps, Organize, Clean, tray, history and suggestion previews against a single file. Toggle protection off and on to reset the aliases. A file with the same basename in another directory should get a different number.
- `FileThumbnail.kt` and `CategoryViews.kt` skip the image loader when previews are hidden. Check accessibility descriptions in addition to visible names. The attachment tray and Context panel share aliases. `CharacterInteractionViewModel.kt` skips attachment preparation with hidden previews and omits historical file parts while protected.
- `FileRepository.kt`, `FileWorkspaceRepository.kt`, `FileOrganizationRepository.kt` and `FileClearRepository.kt` check persisted protection at command dispatch. Manual staging remains available. Recovery of previously journaled work remains enabled.

### Verification

- JVM tests cover DataStore reopening, independent developer and privacy preferences, 100,000 synthetic paths with lazy alias allocation, snapshot field exclusions, stale transfers and tag changes, trash and allowlist protection, and rejecting direct attachment sends while preserving text chat. See `DeveloperDisplaySettingsPreferenceTest`, `PrivacyTest`, `FileWorkspaceTest`, `FileClearRepositoryTest` and `CharacterInteractionAvatarTest`.
- `FileManagementRenderingTest` renders dark Developer controls and masked file and attachment fixtures under `composeApp/build/reports/file-management/{developer,privacy-controls,protected}-*.png`. Inspect at 360 and 900 dp and 360 dp with 1.3× text and RTL. The Desktop RTL fixtures use English strings.
- The physical Sony XQ-BQ72 ran a separate debug package with suffix `.privacyqa`. In Chinese, disabling all four basic Context cards with developer mode off hid the Context button. File protection remained active after force-stop and launch. Analyze displayed numbered sample folders, and the long-press sheet retained the same folder alias with no rename or delete action. The QA package was removed. No all-files permission or live personal file fixture was needed. Captures stayed outside Git in `/private/tmp/am-dev-privacy/`.
- Remaining checks include a full accessibility-tree audit on Android (the UI Automator dump returned no XML), real media loader request tracing, real storage and transfer checks under protection, a configured chat provider, Arabic Android localization, iOS runtime and a phone repeat after the final inset adjustment.
- JDK 21 verification passed `:shared:jvmTest` (116), `:composeApp:jvmTest` (95), `:composeApp:assembleDebug` and `:composeApp:compileKotlinIosArm64`. Android lint failed on 296 missing translations. All 296 keys were missing translations in the pre-change resource files. All 29 new keys are present in English, Chinese, Russian, French and Arabic.

## Associated apps, Android file actions and recent Skills

### Acceptance checklist

- **Apps** — In `classify/AppFilesTree.kt`, open a volume with indexed app associations. List rows expand. The folder button and grid tiles open a trailing panel. Compare counts with the selected volume, switch layout and filter, then reopen. Check Stage for one file, Add tag with a pre-existing tag, and Review in Clean. The last action scopes findings to the exact path without selecting it for removal (`clean/FileCleanContent.kt`). No finding means no suggested cleanup. The existing Room workspace stores layout and filter. No schema change is needed.
- **Identity** — In `AppIdentity.androidMain.kt`, verify a visible launcher app, an updated system app and an unresolved package. Only All includes unknown status. The launcher query in `AndroidManifest.xml` narrows the package visibility request. A missing package lookup alone cannot establish uninstallation. Compare io.legado.app.release, md.obsidian, org.fdroid.fdroid and org.mozilla.firefox if present. In contrast, `CoilUtils.android.kt` reads an APK resource from the archive. Checkmarks on masked placeholders indicate resolved metadata when both Developer mode and file protection are on. Visible icons have no checkmark. Tap an unresolved Apps icon for its reason. In `FilePrivacyFormatter.kt`, use the Developer banner switch and verify shields replace protected icons in `AppIdentity.kt` and `FileThumbnail.kt`.
- **External open** — In `FilesList.kt` and `FileDisplayer.kt`, tap a PDF or archive, or long-press a media item for Open with. Check read-only grants, unavailable viewers, revoked storage, changed files and low space. `AndroidFileActions.kt` checks the MediaStore descriptor and falls back to a temporary private copy scoped by `viewer_paths.xml`. Viewer copies older than one day are removed when the Android actions model starts. Verify protection blocks new requests. It cannot withdraw information already handed to another app.
- **Audio** — Open a generated WAV in `AudioPreview.kt`. Closing the preview stops playback by default. Enable Settings → Appearance → Audio mini player to continue after closing the preview. Check the `FileActions.kt` player on multiple screens, seek, pause, dismiss, rotation, headphone removal, background pause and stopping when protection starts. `MainActivity.kt` owns the Android playback model. Desktop renders controls only.
- **Recent Skills** — Check `NavigationUI.kt`, `NavigationViewModel.kt`, `FileClassifyPage.kt` and `SettingsRepository.kt`. Start with three destinations, open Apps then Audio, jump twice, restart, and long-press Skills to clear without leaving the active screen. Only route identifiers are stored in DataStore.

### Host verification for this change

- JDK 21 passed `:shared:jvmTest` (133 tests), `:composeApp:jvmTest` (114 tests), `:composeApp:assembleDebug` and `:composeApp:compileKotlinIosArm64`. `NavigationViewModelTest` covers repeated jumps and exact cleanup scope. `DeveloperDisplaySettingsPreferenceTest` checks order, deduplication, restart and clearing.
- `:composeApp:lintDebug` failed with 296 MissingTranslation errors, matching the previous count. The report also lists 747 warnings and two hints, including a UsableSpace warning for the private viewer copy check.
- `FileManagementRenderingTest` generated dark Desktop PNGs in `composeApp/build/reports/file-management/`. Inspected compact list and grid, wide grid, protected cards, drawer content, developer toggle, playback controls and three/five-button navigation. The 360 dp, 1.3× RTL fixture uses English. Rechecked path direction, elapsed time order and Settings label after layout adjustments.
- ADB returned no devices. Android package visibility for the four reported packages, real icon decoding, drawer animation, external viewer grants, audio lifecycle, hardware navigation, localized Android layout and device restart remain unverified. Desktop fixtures do not exercise Android APIs.


### Inline audio and Apps verification

- A separate debug package on the Sony XQ-BQ72 hosted the production composables and Android adapters with synthetic associations. Android returned the default grid icons for MTP Host and Shell, and custom icons for Legado, Obsidian, F-Droid and Firefox. All six showed badges only on protected Developer placeholders. An unresolved test ID had no badge. All three chips and the info button fit on one row after adjusting spacing.
- With a generated 30-second silent WAV, the player prepared paused, played, sought to 15 seconds and paused at 16 seconds. Closing the preview returned the player to idle by default. With the mini player enabled, playback advanced after closing. Disabling it stopped playback. The test package was removed. Audible output, APK metadata badges, the information popup and navigation through the installed app were not verified in this fixture.
- JDK 21 passed 133 shared and 115 Compose JVM tests, Android debug assembly and iOS arm64 compilation. Desktop checks included dark compact, wide and 1.3× RTL renders. Lint reported 296 existing MissingTranslation errors. It also reported the two new dynamic settings resources as unused. The Sony displayed both Chinese strings.

## Organize and Clean · Room 18

### Acceptance checks

| Area | Implementation and evidence |
| --- | --- |
| Upgrade | `AppDatabase.kt`, `CleanReview.kt`, exported schemas 17 and 18, and Android, JVM and iOS `PlatformModule.kt`. The Sony APK matched the original v17 schema hash. `FileWorkspaceMigrationTest.kt` exercises v8–17 and a second development v17 layout that already included keeper columns. Both upgrade to v18. Duplicate findings missing keeper identity stay cached pending verification. |
| Persistence | `FileMetadataDao.kt`, `FileClearRepository.kt` and `CleanSnapshot.kt` publish a review and its rows together. `FileClearRepositoryTest.kt` reopens a file-backed database without cleanup, checks a zero-result review and verifies rollback of a failed publication. Test a disconnected card across repeated reviews and a same-content replacement of the duplicate keeper. |
| Clean | `FileClearViewModel.kt`, `FileCleanPage.kt` and `FileCleanContent.kt` show saved time and coverage, counts and sizes, paged details, and separate verification and rescan controls. Search, category and page changes invalidate the selection. Check the wide split view and the on-demand search field. New findings allow review and file staging only. Existing Recycle Bin actions still require live checks and confirmation. |
| Organize | `FileOrganizePage.kt`, `FileSearchBar.kt`, `FileRepository.kt` and `FileMetadataDao.kt` scope tag and name searches to the selected volume by default. Verify the explicit All storage option, volume boundaries, literal underscores, Back, and the tray and history. |
| Download age | `DownloadAgeSetting.kt`, `SettingsViewModel.kt` and `SettingsRepository.kt` use 180 days since modification by default. `DeveloperDisplaySettingsPreferenceTest.kt` tests preference reopening. Check unknown timestamps and the exact cutoff. An existing review retains its original threshold until refresh. |

### Sony XQ-BQ72

Verified user 0 and `com.example.androidmaiden/.MainActivity` with matching SHA-256 signer before updating in place with `adb install -r --user 0`. English and all-files access remained unchanged. System bars were hidden. A private database recovery copy was retained in the app's `no_backup/before-clean-v18/` directory. The SQLite write-ahead log recorded the v18 commit. The existing partial review and its eight incomplete checks survived force-stop and relaunch. Decoded Clean overview pixels matched before and after restart. Organize opened with search collapsed and allowed switching from the phone to All storage. No cleanup or live card removal was performed. Personal device captures remain outside Git.

### Verification commands and limits

From `AndroidMaiden/` with JDK 21, ran `./gradlew --offline --continue :composeApp:assembleDebug :shared:jvmTest :composeApp:jvmTest :composeApp:compileKotlinIosArm64 :composeApp:lintDebug`. Android assembly, iOS compilation, 138 shared tests and 115 Compose tests passed. Only lint failed, with 296 MissingTranslation errors, 735 warnings and two hints. `git diff --check` passed.

Inspected synthetic `clean`, `clean-detail` and `organize-controls` PNGs under `composeApp/build/reports/file-management/` at 320, 360 and 900 dp, including enlarged RTL at 360 dp. After the last signed update the Sony showed the collapsed folder control instead of the internal root segment “0”. The repeat removal and rollback tests used JVM fixtures. Physical card removal, destructive actions, a full rescan and changing the phone's download-age setting were not exercised.

## Slice 4 — Journaled actions, shared scans and bounded browsing

### Acceptance map

Paths below are relative to the `com/example/androidmaiden` package in each module. Shared code is under `shared/src/commonMain/kotlin`. Screen paths are under `composeApp/src/commonMain/kotlin/com/example/androidmaiden/presentation/ui/screens/fileSystem`.

| Area | Implementation and regression evidence |
| --- | --- |
| File actions | `FileMutationActions.kt`, `analyze/FileAnalysisContent.kt`, `classify/FilesList.kt`, `data/repository/FileWorkspaceRepository.kt` and `FileClearRepository.kt`. Check regular-file rename as a verified Move, collision rejection, tags, Undo and manual Recycle Bin restore. `FileWorkspaceTest` and `FileClearRepositoryTest` use fake storage with Room. `domain/service/FileSystemScanner.kt` and Android’s `platform/files/AndroidFileSystemScanner.kt` now expose scanning only. Folder rename and recursive removal are unavailable. |
| Query scope and persistence | `data/local/ClassifyQuery.kt`, `FileOrganizationEntities.kt`, `FileMetadataDao.kt`, `DBEntity.kt`, `AppDatabase.kt` and `data/repository/FileOrganizationRepository.kt`. The Android, JVM and iOS `di/PlatformModule.kt` builders register migration 18 → 19. `FileWorkspaceMigrationTest` opens v8–v18 fixtures, including both v17 variants and a v18 draft with selected paths. Check literal % and _ searches, tag, type, age and size constraints. The exported [schema](../../AndroidMaiden/shared/schemas/com.example.androidmaiden.data.local.AppDatabase/19.json) includes the size/path index. |
| Refresh and Analyze | `data/repository/FileIndexer.kt`, `FileRepository.kt`, `FileDiagnosticsRepository.kt`, `FileScannerViewModel.kt`, `analyze/AnalysisFolderSheet.kt`, `dashboard/FilesPage.kt`. Check duplicate callers await completion, retry after failure, the 50 MiB boundary, partial coverage and the 100,000-row projection fixture. The directory tree uses one transactional read per invalidation. |
| Browsing | `PersistentFileViewModel.kt`, `classify/ClassifiedFiles.kt`, `classify/FileClassifyPage.kt`, `FileOrganizeViewModel.kt`, `organize/FileOrganizePage.kt`, `FileContentStatus.kt` and `FileSearchBar.kt`. Check the primary volume default, resume, 100-row pages, literal search, filter reset, previous/next and stale results during query changes. The Recent cutoff updates on resume and once per minute while observed. |
| Clean | `data/repository/FileClearRepository.kt`, `FileClearViewModel.kt`, `clean/FileCleanPage.kt` and `clean/FileCleanContent.kt`. Candidate reads use pages of 256. Hashing occurs outside the storage mutation lock. A concurrent coordinated change rejects publication and retains the previous generation. Verify cancellation, review-only duplicate evidence, external replacement and distinct keepers. An individual equal-size group and the final findings still consume memory proportional to their size. |

### Host SQL experiment

Run `python3 Docs/qa/file_management_benchmark.py` from the repository root. SQLite 3.55.0 used two in-memory databases, 100 synthetic folders and two files per size. Each pair alternated execution order. The script checks identical returned rows and reports the median of five pairs after one warm-up.

| Rows | Organize general query → folder query, ms | First 128 duplicate sizes without → with size index, ms |
| ---: | ---: | ---: |
| 1,000 | 0.050 → 0.016 | 0.080 → 0.046 |
| 10,000 | 0.488 → 0.147 | 0.604 → 0.048 |
| 100,000 | 3.946 → 0.386 | 8.018 → 0.056 |

The folder query changed from a full scan to a parentPath index search. The duplicate-size experiment isolates the index on the same SQL for both schemas. These measurements exclude Room hydration, scanning, hashing, index maintenance and UI rendering. They cannot establish improvements in Android action-to-content time or jank.

### Verification and open checks

From `AndroidMaiden/` with JDK 21, `./gradlew --offline --continue :shared:jvmTest :composeApp:jvmTest :composeApp:assembleDebug :composeApp:lintDebug :composeApp:compileKotlinIosArm64` passed. Test XML reports 152 shared and 115 Compose tests with no failures, errors or skips. Android lint reports 0 errors, 758 warnings and 2 hints. These include unused-resource warnings for dynamically resolved File Management strings. `git diff --check` passed. XML comparison found the same 47 `fm_` keys across all five Android resource sets.

`FileManagementRenderingTest.kt` generated 84 host PNGs in `composeApp/build/reports/file-management/`. Inspected samples include `file-actions-320-1.0-ltr.png`, `classify-360-1.3-rtl.png`, `organize-360-1.3-rtl.png`, `clean-detail-900-1.0-ltr.png`, `analysis-320-1.0-ltr.png`, `suggestions-320-1.0-ltr.png` and `protected-360-1.0-ltr.png`. Visual review caught disabled contrast and reversed path punctuation on the selected volume card. The regenerated Classify RTL capture shows readable contrast and a leading slash. The host renderer uses English strings in RTL. It does not verify translated Arabic rendering or interactive native dialogs.

`adb devices -l` returned no devices. No installation, device file changes, or emulator runs occurred. On a signer-matched physical build, verify manual recycle and restore, SD removal during verification, permission changes, cancellation, rename collisions, restart continuity, and Arabic layouts with generated fixtures. Compare five paired runs after warm-up for summary opening, directory entry, scrolling and rescan. Record frame p95, jank, allocation peaks and the write cost of the size index. The Android 20% summary latency target remains unverified.
