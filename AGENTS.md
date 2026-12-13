# Repository Guidelines

> Kotlin Multiplatform

## Project Structure

The Gradle project lives in `AndroidMaiden/`. `composeApp` owns Compose UI, ViewModels, navigation, and app entry points. `shared` owns domain logic, persistence, networking, and platform services, with no Compose UI dependency. `server` contains the Ktor app, and `iosApp` contains the Xcode host.

In KMP modules, put common Kotlin code in `src/commonMain/kotlin` and platform adapters in `androidMain`, `jvmMain`, or `iosMain`. Put shared Compose assets in `composeApp/src/commonMain/composeResources` and Android resources in `composeApp/src/androidMain/res`. Store editable and review-only artwork in the Git-ignored `Private/Artwork/` directory. [Documentation index](Docs/README.md)

## Build, Test, and Run

Use JDK 21 and run Gradle from `AndroidMaiden/`. Set up the Android SDK for Android builds. [KMP build and run guide](AndroidMaiden/README.md)

## Coding Style

Follow the official Kotlin style with four-space indentation. Use PascalCase for types and single-type filenames, camelCase for functions and variables, and names such as `TodoViewModel` and `TodoUiState`. Keep screen state with its feature. Expose immutable UI state through read-only `StateFlow` and inject shared interfaces through constructors. [Coding guidelines](Docs/architecture/Coding_Guidelines.md)

## UI/UX Design Guidance

For UI design, implementation, refinement, or visual review, read `Private/UI-UX/ui-ux-global-charter.md` first. Skip these guides for non-UI work.

In the same directory, read each affected module’s `<module>-ui-ux-charter.md` (e.g. `home`, `chat`, `settings`), then relevant `<module>-*.md` specifications. Include all affected modules for shared components and connected workflows. If any private guide is missing, use the available guidance, repository rules, shared theme, and established UI patterns.

## Testing and UI Verification

Use `kotlin.test` in `commonTest` for portable behavior and `jvmTest` for JVM checks, including Room migrations. Use Ktor’s `testApplication` for server routes in `server/src/test`. Mirror the source package and use `<Subject>Test` classes with descriptive test names. Run affected suites and compile affected platform targets when the host toolchain supports them.

Verify UI on the current host OS by default. **Never boot, deploy to, or run UI or instrumented tests on Android emulators (AVDs), iOS Simulators, or other heavy virtualized mobile environments unless the user explicitly requests it.** Android assembly and iOS compilation are allowed as build-only checks.

- **Headless JVM first.** After any UI code change, run the configured Gradle screenshot task to render affected `@Preview` composables, run UI assertions, and produce PNGs. Use Robolectric + Roborazzi, Compose Preview Screenshot Testing, or the configured JVM equivalent.
- **Host Compose Desktop.** Use `./gradlew :composeApp:run` or Compose Hot Reload for interactive or full-screen review. Until a screenshot task is configured, run `./gradlew :composeApp:jvmTest` and capture PNGs of the affected states in the Desktop app.
- **Optional browser E2E.** Use `wasmJs` with headless Playwright/Chromium when configured. Web targets are currently disabled.

Open the PNGs and check alignment, text truncation, spacing, and visual consistency before finishing. Report any affected state that the host cannot render as blocked.

## Commits and Pull Requests

Use short, descriptive commit subjects such as “Standardize the coordinator files,” consistent with recent history. In pull requests, summarize the behavior change, list the platforms and checks verified, link relevant issues, and include screenshots for visible UI changes.


## Artwork Guidance

For Companion art authoring, rigging, export, or visual QA, use `$am-character-artwork` when installed. [Character artwork guide](Docs/features/character/CharacterArtwork.md)
