# AndroidMaiden KMP architecture

## Responsibility matrix

| Owner | Responsibilities | Dependency boundary |
| --- | --- | --- |
| `:composeApp` | App entry points, navigation, Compose rendering, screen state, ViewModels, and UI adapters for pickers, permissions, resources, media, and themes | Depends on `:shared`. Resolve ViewModels at screen entry points and pass state and callbacks to UI components. |
| `:shared` domain | Feature models, business rules, use cases, repository interfaces, and service interfaces | Use Kotlin types and coroutine APIs. Keep Room, Ktor, Koin, and platform SDK types outside the domain. |
| `:shared` data and platform | Room and DataStore persistence, Ktor and provider SDK calls, device integrations, background work, and mapping to domain models | Implement domain interfaces and own the details of storage, transport, and platform capabilities. Keep Compose UI out of the module. |
| `:shared` DI | Common, network, and target-specific service bindings | App entry points load the shared bindings alongside presentation bindings. Constructors declare dependencies. |
| `:server` | Ktor startup, routes, and server tests | Depends on `:shared` for the current greeting and port. Server routing stays in this module. |
| `legacy/` | Archived prototypes and unused helpers | Outside the Gradle source sets. Active source must be independent of the archive. |

## Source-set map

| Source set | Placement |
| --- | --- |
| `:composeApp/commonMain` | Feature screens, their ViewModels and state, shared UI components and theme, app shell, and presentation DI. Keep previews and simulated data with their feature. |
| `:composeApp/{androidMain,jvmMain,iosMain}` | Platform app entry points, UI actuals, and platform presentation bindings. Match each actual's Kotlin package and directory to its common declaration. |
| `:shared/commonMain` | Domain, cross-platform data code, narrowly shared utilities, service bindings, and common platform contracts. |
| `:shared/{androidMain,jvmMain,iosMain}` | Device and OS adapters, HTTP engines, database setup, native integrations, and platform bindings. |
| `commonTest` and `jvmTest` | Tests owned by the module and package they exercise. Use JVM tests for real SQLite, desktop adapters, and the installed-model smoke test. |
| `:server/src/{main,test}` | Server implementation and route tests. |
| `jsMain`, `wasmJsMain`, and `webMain` | Existing Web scaffolding. The Web targets are currently disabled. |

## Engineering guidelines

- Give each feature a clear owner. Keep feature-specific UI and state together. Promote components or utilities to shared packages when more than one feature needs them.
- Expose immutable UI state through `StateFlow` and accept named UI actions on the ViewModel. Keep layout and rendering in composables. Run screen work in `viewModelScope` and preserve coroutine cancellation.
- Inject feature interfaces through constructors. Use Koin to assemble implementations at startup. Use `expect` and `actual` for APIs that need platform-specific implementations at the call site.
- Keep transport and persistence details behind app-owned Kotlin interfaces. For example, network settings consumes `ConnectionDiagnostics`, while `NetworkManager` owns Ktor responses, host resolution, and request headers.
- Preserve the application ID, database upgrade paths, and DataStore keys during package moves. Back changes to I/O contracts with adapter and caller tests. Compile each enabled target after moving an actual.
- Before archiving code, check callers, DI bindings, routes, previews, and tests. Inventory archived files and prune empty source directories from the leaves up. [Legacy inventory](../../AndroidMaiden/legacy/README.md)

## Follow-up boundaries

- Chat presentation still consumes the Room `ChatSession` type and LLM configuration types in `data.network`. Establish app-facing types and map persistence and transport representations in `:shared`.
- Files, hardware, chat, and settings ViewModels still use some concrete repositories. Introduce narrow interfaces when moving each feature boundary, with tests for the existing UI workflows.
- Some active ViewModels still extend `BaseViewModel`. Move each screen toward feature-owned state before retiring that base class.
