# Local model library and dispatch

Open Advanced LLM Settings and select an installed LiteRT-LM bundle. For an import, use **Check SHA-256**, compare the SHA-256 with a trusted source and approve the displayed file. Imported models stay separate from managed Hub downloads. The desktop scanner reads Gallery in place. Android supports shared storage with an optional runtime copy. See [model versions and replacement checks](ModelUpdates.md).

In Chat, open the model pill and choose **Manage / Download models**. Select **Download models** in Advanced LLM Settings. Choose **Browse curated** to fetch both E2B and E4B, enter a Hub search or inspect an exact owner/repository. A model page links to the publisher's terms and access flow. A token can be replaced or removed under **Hugging Face access**. The Hub client resolves a commit, accepts only files with published LFS sizes and SHA-256 hashes and drops credentials when following redirects to another origin. It supports standalone LiteRT-LM entry points plus same-directory hashed config, tokenizer and weights sidecars. It does not convert other weight formats.

Fast and Quality start unassigned. Auto uses the current selection until an assignment exists. Assigning one model to the other tier moves it. The direct chat picker selects **Selected**. Auto uses capabilities, an estimated context budget, prompt complexity and available memory. Native initialization can fall back before a conversation starts. A stopped or partially streamed reply is never replayed. Fast warms when local chat becomes visible. The idle retention targets are ten minutes on desktop and two minutes on Android, shortened under memory pressure.

## Android download folder discovery

1. In **Local Models → Download folder**, choose a writable folder containing a standalone `.litertlm` file and a prior AndroidMaiden download. Verify that the list refreshes immediately. Reopen settings and restart the app. The selected location should show a local path or a storage and folder name. Android retains its document grant separately.
2. Check both managed layouts, `.androidmaiden-models/<key>/<revision>` and `AndroidMaiden-<key>`. Skip staging and backup directories. Recheck recorded versions against every file in the manifest before restoring missing registrations. Check that an already registered model appears once.
3. Use a second installation with independent permissions and no download record. A self-contained v1 bundle with an embedded model and tokenizer can appear as **Previous download**. Confirm that declining a private copy leaves the original and current selection intact. With an approved test fixture, accept the copy and review its SHA-256 before loading. A reviewed import has no managed download privileges. A multi-file download needs its original file list and checksums.
4. Revoke access on a test fixture and check for a reconnect message. Re-select the folder to retry. An inaccessible folder, an incomplete download and a confirmed fingerprint mismatch require different recovery actions.

## Android Gemma loading

For the GPU builds of Gemma 4 E2B and E4B, choose **Auto** or **GPU** in the model’s backend settings. The **On-device routing** sheet in Chat controls model selection through Auto, Fast, Quality and Selected. After installing v0.3.1 over v0.3.0, keep the existing download and retry the interrupted reply.

If GPU initialization still fails, select **Standard** in Download models. For E2B the file is `gemma-4-E2B-it.litertlm`. Choose that installation, set its backend to **Auto** or **CPU**, and use **Selected** in chat to test it directly. Keep the original GPU file until you have verified the replacement. A missing CPU decoder in a GPU-only file is expected and does not indicate a damaged download.

## Download Center walkthrough

1. Open the dialog offline or with a fake Hub client. Check that opening alone sends no catalog request. Choose **Browse curated**. Simulate a gated E2B response and confirm E4B remains usable. Request access from the model page, save a read token and refresh only E2B.
2. Check that the readiness strip appears once. Select Standard, GPU and Tensor variants. Confirm target, size and file link follow the selection, including escaped nested paths and the revision. Combine an E2B filter with GPU and verify that a larger E2B file remains selectable while smaller E4B files are excluded. Check that the hidden count matches known mismatches and uncompiled builds. Reveal Intel, Qualcomm, CoreAI and Tensor targets in place. Keep uncertain acceleration visible. Reset an empty filter.
3. Pin E2B Standard, E2B GPU and E4B Standard. Change the filter and search. Verify all three columns persist, the fourth pin is disabled, and removing one pin leaves the other two aligned. The RAM allowance is twice the bundle size plus 1 GiB. Actual runtime demand varies.
4. Start a fixture transfer. Switch variants, pause, close the dialog, reopen and resume. Check that cancellation clears staged data and a corrupt file never exposes routing actions. Verify that only a fully registered file can be loaded or assigned. Try again after restarting with a different active model.
5. Run SettingsPreviewTest on the host and inspect the download PNGs under composeApp/build/reports/settings. Check expanded light and dark layouts, compact RTL with enlarged text, access recovery, comparison, verified actions and live progress. Use a fake browser handler to check the destination without opening an external page.

## Acceptance checklist

| Check | Implementation and evidence |
| --- | --- |
| Catalog revision, missing checksums, unsafe paths | HubClient and ModelManifest. ModelStorageTest parses fixture metadata, excludes unsafe and incomplete artifacts and checks unknown capability handling. |
| Resume, corruption and publication | ModelStorageTest covers 206, ignored ranges, 416, changed validators, invalid content ranges, corrupt sidecars, verification and insufficient space. |
| Restart and trust | ModelLibrary, ModelRecord and TierRouter. The restart test recreates DataStore with a retained test journal and rejects a modified import. Room migration tests exercise the migration chain through version 18. |
| Dispatch and fallback | ModelStorageTest exercises manual modes, memory pressure, failed Quality initialization, cancellation, post-output failure and reuse. DesktopInferenceEngineTest covers native ownership with fake engines. |
| Layout | SettingsPreviewTest writes dark compact and wide PNGs to composeApp/build/reports/settings/model-library-{360,800}.png. |
| Native desktop | InstalledGemmaTest ran with Gallery Gemma 4 E4B v2. The two-turn recall, cancellation, retry and instruction checks passed. The opt-in test uses the native runtime directly. |
| Live Hub acceptance pending | Download a public and a restricted bundle. Check permission denial, token replacement and removal, network loss, pause, process restart and retry. Compare the final digest with the pinned commit. The packaged preview retrieved live public E4B metadata and checked local storage. The separate command-line TLS probe failed. Full transfers and authenticated access remain unverified. |
| Android hardware acceptance pending | On a physical device, import a document and select a folder member, restart, exercise WorkManager interruption, approve an import, run both tiers, observe memory pressure and verify the draft survives an unsupported attachment. |
| Packaged two-model acceptance pending | Assign two trusted models, open local chat, compare a short and complex request with the Hardware Monitor, switch manually and check idle release. The packaged preview discovered E4B and 12B in Gallery and displayed the first-use E4B fingerprint. No tier assignments or trust approvals were made. |

## Native desktop measurements

One run per configuration. Each used 37 prefill tokens. Results vary with load, device and caches.

| Backend | Initialization | First token | Prefill tokens/s | Decode tokens | Decode tokens/s |
| --- | ---: | ---: | ---: | ---: | ---: |
| GPU | Reused | 0.379 s | 108.43 | 128 | 26.25 |
| GPU speculative | 8.754 s | 0.753 s | 50.99 | 129 | 36.27 |
| CPU | 9.335 s | 1.697 s | 22.53 | 128 | 18.37 |

The speculative run reported 129 native decode tokens with a 128-token reply budget. Counts are recorded as reported by LiteRT-LM.

Run Gradle from AndroidMaiden with JDK 21. Set ANDROIDMAIDEN_TEST_MODEL to an existing bundle path and rerun the shared JVM tests to include the opt-in model test. Launch the current build through `~/Applications/AndroidMaiden.app`. Alpha builds use a separate preview profile. Room upgrades are one way. Preserve the old profile when rolling back.
