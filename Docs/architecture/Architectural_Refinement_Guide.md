# Architectural Refinement Guide: Experimental & Core Abstractions

This guide covers experimental features and platform-specific implementations. See [KMP Architecture](Architecture.md) for current module responsibilities and the source-set map.

## 1. The "Interface-First" Principle
Define a domain interface when a feature needs external I/O or platform behavior. Keep pure Kotlin helpers as functions or value types when they need no adapter.

### 1.1 Time Abstraction (`TimeProvider`)
Inject a clock where the current time drives feature behavior. Use explicit conversions where data crosses the persistence or API boundary.

**Standard Pattern:**
1. **Define** `TimeProvider` interface.
2. **Implement** `SystemTimeProvider`.
3. **Place** both in `core.experimental.time` to localize the `@OptIn` burden.
4. **Provide** via Koin in `sharedModule`.
5. **Usage:** Inject `TimeProvider` into ViewModels to facilitate unit testing and isolate experimental time APIs.

### 1.2 Background Job Management (`BackgroundJobManager`)
Android-specific services like `WorkManager` must be abstracted to allow for future iOS or Desktop background task implementations. Place the interface in `core.experimental.job`.

### 1.3 LLM & AI Services (`LlmService`)
Direct usage of library-specific AI clients (like `com.google.ai.client.generativeai`) must be restricted to the **Platform** or **Data** layers. The UI should only interact with a stable `LlmService` interface defined in the `domain.service`.

### 1.4 Network Client (`HttpClient`)
ViewModels depend on `ConnectionDiagnostics` for reachability checks. The shared `networkModule` binds that interface to `NetworkManager` in `data.network`, which uses the shared Ktor client.

## 2. Experimental API Wrapper Pattern
When using library features marked with `@Experimental...`, contain the opt-in in the smallest adapter or UI wrapper that owns the library call.

| Experimental API | Wrapper/Strategy | Path |
| :--- | :--- | :--- |
| `kotlin.time` | Abstract behind `TimeProvider`. | `core.experimental.time` |
| `androidx.room` (KMP) | Strictly isolate within `data.local`. Repositories must map Entities to stable Domain Models. | `data.local` |
| `androidx.work` | Use the `BackgroundJobManager` interface. | `core.experimental.job` |
| `Material3Api` | Standardize common components (TopAppBar, Dialogs). | `core.experimental.ui` |

## 3. Engineering checkpoints

- Keep external types inside their adapters. Map Room entities and network DTOs to domain models at the boundary.
- Use constructor injection for adapters that need external dependencies or test doubles.
- Keep SDK and experimental-library opt-ins local to the code that uses those APIs.

## 4. Architectural Component Lifecycle: The "Promotion" Path
To maintain a high-quality "Stable Core," components follow a structured migration path.

### 4.1 Stage 1: Experimental Shield (`core/experimental/`)
**Criteria:**
- Uses external libraries in Alpha/Beta (e.g., Room KMP, Material3 Experimental).
- Requires `@OptIn` annotations.
- The internal abstraction is new and needs validation across multiple platforms.
- **Example:** `core/experimental/job` is placed here because KMP background task management is volatile and varies significantly between platforms.

### 4.2 Stage 2: Core Promotion (`core/`)
**Criteria for Promotion:**
- The underlying external library is declared **Stable** by the provider.
- All `@OptIn` requirements are removed.
- The internal interface has remained unchanged through 2+ feature implementations and 2+ platforms.
- **Action:** Move the package from `core/experimental/[feature]` to `core/[feature]`.
