# Repository guidelines

**MUST** means required. **MUST NOT** means prohibited. **SHOULD** means the default unless there is a stated reason to depart. **MAY** means optional. **WHEN** specifies when a rule applies. Follow direct instructions within their stated scope.

## 1. Project architecture

Paths start at the repository root unless a section names a different base. The Kotlin Multiplatform project lives in `AndroidMaiden/`. [Documentation index](Docs/README.md)

| Module | Responsibility |
| --- | --- |
| `composeApp` | Compose UI, ViewModels, navigation and app entry points |
| `shared` | Domain logic, persistence, networking and platform services. This module MUST NOT depend on Compose UI. |
| `server` | Ktor application |
| `iosApp` | Xcode host |

Within each KMP module, put common Kotlin in `src/commonMain/kotlin/` and platform adapters in `src/androidMain/kotlin/`, `src/jvmMain/kotlin/` or `src/iosMain/kotlin/`. Under `AndroidMaiden/composeApp/src/`, put shared Compose assets in `commonMain/composeResources/` and Android resources in `androidMain/res/`.

## 2. Development lifecycle

The project is in rapid development before store release. Distribution is limited to internal builds and GitHub Releases. Prioritize fast iteration, modularity and clear state contracts. Avoid premature store compliance work, complex release pipelines and multi-channel abstractions. Engineering, data, migration and UI safeguards apply at every stage.

| WHEN | Required checks |
| --- | --- |
| Developing or testing locally | Run the affected checks in section 7. Local builds alone do not trigger distribution checks. |
| Preparing a GitHub release | Verify version consistency, artifact hashes, target ABI compatibility and signing before distribution. |
| Implementing or running self-update | Verify the downloaded version, hash, ABI and signing compatibility before replacement. Protect existing data with backup, interruption recovery and rollback. |
| Entering formal store distribution | Review store policy, distribution channels, signing boundaries, downgrade protection and migration safeguards. |

Apply every row that matches the activity. Publishing a GitHub release does not by itself start the store phase.

## 3. Engineering standards

- Extend existing modules, state models and contracts incrementally. Do not rewrite working subsystems unnecessarily or add unrequested dependencies.
- Follow [Kotlin coding guidelines](Docs/architecture/Coding_Guidelines.md) and official Kotlin style. Use four spaces, PascalCase for types and single-type filenames, and camelCase for functions and variables.
- Keep screen state with its feature, for example `TodoViewModel` and `TodoUiState`. Model mutually exclusive states explicitly. Expose immutable UI state through read-only `StateFlow` and inject shared interfaces through constructors.

## 4. Data and operational safety

- Every asynchronous operation MUST expose failure and interruption states with a safe retry, recovery or rollback path. This includes network probes, downloads, hash verification, model loading and switching, and file operations.
- Distinguish an available update, a pending or unavailable fingerprint check, and a confirmed mismatch or corruption. Missing verification alone does not establish corruption.
- Agents **MUST NOT** silently overwrite or delete usable models or user data. Validate a replacement before switching, preserve a recovery path and obtain any required explicit confirmation before destructive changes. If validation fails or work stops midway, keep the last usable version recoverable.

## 5. UI and UX standards

**WHEN** designing, implementing, refining or visually reviewing UI, read the following in order under `Private/UI-UX/`. Skip UI guides for unrelated work.

1. Read `ui-ux-global-charter.md` first for the shared baseline.
2. Read each affected `<module>-ui-ux-charter.md`, including all modules touched by shared controls or connected workflows. Examples include `home`, `chat`, `settings` and `file`.
3. Read relevant `<module>-*.md` specifications. Apply the most specific layout guidance while retaining global safeguards.

If a private guide is missing, proceed with the available guides, repository rules, shared theme and established UI patterns.

Use centralized design tokens and tabular numerals (`tnum`) for live metrics, sizes, speeds and counts. Keep critical text readable on narrow screens without clipping labels mid-word. Balance spacing and avoid unnecessary nested surfaces or large empty gaps.

Keep editable and review-only artwork in Git-ignored `Private/Artwork/`. For Companion art authoring, rigging, export or visual QA, use `$am-character-artwork` when installed. See the [character artwork guide](Docs/features/character/CharacterArtwork.md).

## 6. Documentation and charter governance

- When consulting, drafting or updating UI charters or specifications, follow `Private/UI-UX/README.md` and `Private/UI-UX/CHARTER_AUTHORING_RULES.md`. The missing-guide fallback in section 5 applies.
- Keep rules, state contracts and acceptance checks in charters and specifications. Put human tutorials, detailed rationale and how-to guides in `Docs/guides/`. Use the repository's capitalized `Docs/` path.
- Stage experimental rules in `Private/UI-UX/patch-drafts/`. Verify them on the affected screens, remove duplication with higher layers and merge only new rules into the appropriate global charter, module charter or feature specification. Retire the merged draft by deleting it or archiving it outside active guidance.

## 7. Build and verification

Run Gradle from `AndroidMaiden/` with JDK 21. The Android app targets Java 11 bytecode. Android builds require the Android SDK. See the [KMP build and run guide](AndroidMaiden/README.md).

Run affected suites and compile affected targets where the host toolchain supports them. For documentation-only changes, check the changed instructions, paths, links and diff. Choose checks by scope.

| Change | Checks |
| --- | --- |
| Portable Kotlin and JVM behavior | Use `kotlin.test` in `commonTest` and JVM checks in `jvmTest`, including Room migrations. Run `./gradlew :shared:jvmTest` or `./gradlew :composeApp:jvmTest`, or both when affected. |
| Ktor routes | Use `testApplication` in `server/src/test/` and run `./gradlew :server:test`. |
| Android | Build and lint with `./gradlew :composeApp:assembleDebug :composeApp:lintDebug`. |
| iOS | Compile with `./gradlew :composeApp:compileKotlinIosArm64` on a supported host. |

Mirror source packages in tests. Use `<Subject>Test` classes and descriptive test names.

### UI changes

Verify on the current host OS by default. Agents **MUST NOT** boot, deploy to or run UI or instrumented tests on Android emulators (AVDs), iOS Simulators or other heavy virtualized mobile environments unless the user explicitly requests it. Android assembly and iOS compilation are allowed as build-only checks.

1. **Headless JVM first.** After UI code changes, render the affected states, run UI assertions and produce PNGs. Current Compose rendering tests run under `./gradlew :composeApp:jvmTest`. If a dedicated Gradle screenshot task is configured, run it for affected `@Preview` composables using the configured renderer, such as Robolectric with Roborazzi or Compose Preview Screenshot Testing.
2. **Desktop fallback.** For uncovered states, capture PNGs in Compose Desktop using `./gradlew :composeApp:run` or Compose Hot Reload. Use Desktop for interactive or full-screen review.
3. **Inspect the PNGs.** Open them and check alignment, spacing, text wrapping, clipping and visual consistency. Record any state the host cannot render as blocked, with the reason.
4. **Optional browser checks.** Web targets are currently disabled. When `wasmJs` is configured, you **MAY** run end-to-end checks with Playwright and headless Chromium.

## 8. Android device testing

**WHEN** using ADB, you **SHOULD** use the actual application as the acceptance target. A physical device check supplements host verification.

1. **Identify the target.** Confirm the device serial, Android user or profile, installed package and intended activity. The current default is `com.example.androidmaiden/.MainActivity`. Verify the actual build and resolved activity before launch. Check the foreground package and activity before interaction and capture. Stop and recheck if the target changes unexpectedly.
2. **Protect the installation.** Verify signing compatibility before replacing an installed build. If the signatures differ, stop and report the mismatch. Do not uninstall the app or clear its data as a workaround.
3. **Set repeatable conditions.** Record the starting language, settings, permissions and fixtures. Establish the required state deliberately and restore authorized temporary changes. Do not wipe preferences or reset language without an explicit request.
4. **Capture evidence.** Crop ordinary screenshots to app content, excluding system status and navigation or gesture bars. Only assess system chrome when edge-to-edge or system-bar behavior is explicitly in scope. Retain the relevant bars in that evidence.

A justified isolated QA package **MAY** supplement a specific check. Identify its package, purpose, fixtures and limitations separately. Its results cannot establish acceptance for the installed application. Never interact with an unintended duplicate or temporary variant.

## 9. Delivery requirements

- Report exact commands and checks, results, blocked or skipped checks and relevant environment or toolchain limits. Map the acceptance checklist to the files changed. Distinguish build success, host rendering and device evidence.
- Use short, descriptive commit subjects consistent with recent history, such as “Standardize the coordinator files.”
- In pull requests, summarize behavior changes, list verified platforms and checks, link relevant issues and include screenshots for visible UI changes.
