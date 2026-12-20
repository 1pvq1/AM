# Model versions and replacement checks

Open **Advanced LLM Settings → Local Models**. Desktop downloads default to `~/AI_Models`. Choose a different destination to store subsequent downloads elsewhere. Existing managed registrations stay at their original locations. **Open model folder** adds a discovery root separately. Gallery files are read in place.

Android asks for a writable shared folder. Directly accessible primary storage can run from a file path. A document provider may require a second, private copy. Review the additional storage before allowing it. Unload the runtime and move any active or tier selections away from a copy before removing it. Restore a managed copy from the shared folder using **Restore runtime copy**. Reimport an individual document through the picker.

## Walkthrough

1. Inspect the upstream repository in the Download Center. Check the installed file's SHA-256. An unambiguous digest match links the source. For other files, inspect **Source and version** and choose a repository artifact. Source matching and first-use trust are separate decisions.
2. Reopen Local Models. AndroidMaiden checks linked repositories and caches successful metadata for 24 hours. **Check for updates** bypasses the cache. No linked repositories means no update requests.
3. Download a changed version. Keep using the old installation while the candidate downloads and verifies. Restart at the review step and confirm that the candidate remains pending.
4. Leave Fast pinned and move the active model. Confirm that the previous version stays available. The normal handover waits for inference. **Stop and switch now** requests cancellation before validation.
5. Check the selected backend and the new registration after the short trial. An empty reply or initialization failure leaves the previous selections in place. Delete an older managed version only when it has no remaining pins and cleanup was explicitly selected. Shared provider documents and Gallery files stay in place.

## Implementation and acceptance checklist

| Area | Files and checks |
| --- | --- |
| Source identity | ModelManifest.kt, HubClient.kt and ModelStorage.kt preserve nested artifact paths and immutable version directories. ModelStorageTest checks two equal filenames in distinct upstream folders, HTTP range responses, corrupt sidecars and safe publication. |
| Update metadata | ModelVersions.kt caches successful results by repository. ReplacementTest checks reuse across instances, forced refresh, unchanged bytes and independent storage roots. Older Room JSON records read with default fields. The table layout is unchanged. |
| Pending replacement | ModelLibrary.kt stores the pending manifest in Room. ModelBindings commits selected roles, the active path, registration, profile and recovery receipt in one DataStore edit. ReplacementTest recreates the library from the journal, rejects an empty response and confirms a selective switch while keeping the old Fast assignment. |
| Native validation | DesktopInferenceEngine.kt and ReplacementRuntime.kt serialize the trial with chat. ReplacementTest checks ordering using fake engine handles. The opt-in native test used Gallery E4B v2 as a candidate in an isolated runtime and returned text. It did not install another revision. |
| Interface | VersionControls.kt, LocalModelPickerSection.kt, TransferPanel.kt and FamilyCard.kt show source information, hashes, consent and recovery. SettingsPreviewTest writes replacement-360.png and replacement-800.png to composeApp/build/reports/settings. |
| Android | SharedModelStorage.kt and AndroidModelScanner.kt handle provider grants, direct access and private copies. Physical validation remains pending for revoked grants, storage exhaustion, interruption during provider writes and removal followed by restoration. |
| Remaining end-to-end checks | Run a complete remote update with two real revisions, test gated access, interrupt the process at the commit boundary and verify recovery on both platforms. The v0.3.0 resources supply the missing translations for Android lint. |

From AndroidMaiden with JDK 21, run `./gradlew :shared:jvmTest :shared:lintDebug :composeApp:jvmTest :composeApp:assembleDebug`. Set `ANDROIDMAIDEN_TRIAL_MODEL` to the full path of a local bundle for the native probe. The alpha deployment script uses the Preview launcher and separate application data.
