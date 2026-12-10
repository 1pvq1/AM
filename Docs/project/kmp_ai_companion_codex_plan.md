# KMP AI Companion — Agent Implementation Plan & Acceptance Criteria

**Target Agent:** Autonomous coding agent (e.g., Codex)
**Primary Goal:** Build a Kotlin Multiplatform (KMP) + Compose Multiplatform AI companion application with full **2D** and **2.5D** virtual character rendering, an audio-clocked lifelike behavior engine, and a clean **3D foundation** ready for future VRM/glTF integration.
**Target Platforms:** Android (`androidTarget`), iOS (`iosArm64`, `iosSimulatorArm64`), Desktop (`jvm`), Web (`wasmJs` where supported).

---

## 1. Tech Stack & Dependency Baseline (Verified Nov 2026)

Use a `gradle/libs.versions.toml` version catalog with the following baseline:

- **Kotlin & Compose:** Kotlin `2.3.10+`, Compose Multiplatform `1.11.1` (Skia M144, iOS concurrent rendering enabled by default, min iOS `14.0`; `iosX64` removed). *Note: Only bump to Kotlin `2.4+` / CMP `1.12+` if enabling the optional experimental `Rive-CMP` module.*
- **AI & Transport (`commonMain`):**
  - `ai.koog:koog-agents:1.3.0` (agent graph, streaming, tool calls, history compression) — or `com.aallam.openai:openai-client:4.2.0` / `com.xemantic.ai:anthropic-sdk-kotlin:0.26.0`
  - `io.ktor:ktor-client-core:3.5.x` + `ktor-client-websockets` + `ktor-client-content-negotiation` (Use `OkHttp` on Android, `Darwin` on iOS, `Java` on Desktop JVM; **do not** use CIO for `GET` SSE behind AWS ELB, and **do not** call `engine.close()` mid-request on Darwin).
- **Audio, VAD & TTS:**
  - `io.github.nadeemiqbal:soundscape-core:0.4.0` (PCM/Opus capture & playback, live RMS `levels` Flow) or `space.kodio:core:0.3.0`
  - On-device Silero VAD via `sherpa-onnx` (`expect`/`actual` wrapping Android AAR/JNI + iOS Swift/C API)
  - Cloud TTS with viseme/phoneme timing: **Cartesia Sonic** (`sonic-3.6` WebSocket returning `phoneme_timestamps`) or **Azure AI Speech** (`1.53.1` returning 22 visemes / 55 ARKit blendshapes)
- **Local Memory:** `app.cash.sqldelight:2.4.1` (supports Android, iOS, JVM, JS, and `wasmJs`)
- **2D Rendering:** `io.github.alexzhirkevich:compottie:2.3.3` (`compottie`, `compottie-dot`, `compottie-resources`) + Compose `Canvas` + SkSL/AGSL (`SkShader.asComposeShader()`)
- **2.5D Rendering:**
  - Pure KMP tier: Compose `Modifier.graphicsLayer` (`rotationX`, `rotationY`, `cameraDistance`) + SkSL depth-displacement shader
  - Native bridge tier: `expect`/`actual` `NativeCharacterSurface` supporting **Spine Professional** (`spine-android:4.2.+` / `spine-ios` Metal) or **Live2D Cubism SDK for Native** (C++ JNI + iOS `cinterop` static `.a` + `MTKView`)

---

## 2. Repository & Gradle Module Layout

```text
kmp-ai-companion/
├── gradle/libs.versions.toml
├── composeApp/                     # App entrypoints (Android, iOS, Desktop, Wasm) & shared UI shell
├── shared/
│   ├── core-ai/                    # Koog/Ktor LLM client, streaming parser, emotion tagger, RAG/memory
│   ├── core-audio/                 # Soundscape/Kodio capture, AEC config, Silero VAD, TTS WebSocket, playback clock
│   ├── core-memory/                # SQLDelight schema, FTS5 search, conversation & persona persistence
│   ├── avatar-api/                 # Pure-Kotlin contracts: AvatarController, AvatarState, VisemeFrame, Blendshape52
│   ├── avatar-2d/                  # Compottie dotLottie state machine + Compose Canvas + SkSL/AGSL shader rig
│   ├── avatar-25d/                 # Layered graphicsLayer/SkSL parallax + expect/actual Native25DSurface (Spine/Live2D)
│   └── avatar-3d-foundation/       # 3D contracts, VRM-to-ARKit52 mapper, 60 Hz float-array bridge, Avatar3DSurface stub
└── iosApp/                         # Xcode host, AVAudioSession voiceChat config, MTKView/WKWebView Swift wrappers
```

---

## 3. Core Data Contracts (`shared/avatar-api/src/commonMain`)

Implement these contracts first so 2D, 2.5D, and future 3D renderers are hot-swappable without touching AI or audio code:

```kotlin
package com.companion.avatar.api

import kotlinx.coroutines.flow.StateFlow

enum class CompanionPhase { IDLE, LISTENING, THINKING, SPEAKING }
enum class Emotion { NEUTRAL, HAPPY, SAD, SURPRISED, ANGRY, RELAXED }

/** Normalized 0f..1f weights for lip-sync, eye gaze, and micro-expressions. */
data class AvatarFrameState(
    val phase: CompanionPhase = CompanionPhase.IDLE,
    val emotion: Emotion = Emotion.NEUTRAL,
    val emotionIntensity: Float = 0f,
    val mouthOpen: Float = 0f,          // RMS fallback or jawOpen
    val visemeWeights: Map<Viseme, Float> = emptyMap(),
    val blinkLeft: Float = 0f,          // 0f open, 1f closed
    val blinkRight: Float = 0f,
    val gazeX: Float = 0f,              // -1f left .. +1f right
    val gazeY: Float = 0f,              // -1f down .. +1f up
    val headYaw: Float = 0f,            // degrees (-30..30)
    val headPitch: Float = 0f,          // degrees (-20..20)
    val breathPhase: Float = 0f         // 0f..1f continuous idle cycle
)

enum class Viseme { SIL, AA, E, I, O, U, PP, FF, TH, DD, KK, CH, SS, NN, RR }

interface AvatarController {
    val state: StateFlow<AvatarFrameState>
    fun setPhase(phase: CompanionPhase)
    fun setEmotion(emotion: Emotion, intensity: Float = 1f)
    fun pushVisemeFrame(viseme: Viseme, weight: Float, playbackTimeMs: Long)
    fun pushAudioRms(rms: Float)
    fun triggerGesture(name: String)
}
```

---

## 4. Phased Implementation Plan & Acceptance Criteria

### Milestone 0: Project & Gradle Module Scaffolding
**Tasks:**
1. Initialize KMP project with targets `androidTarget`, `iosArm64`, `iosSimulatorArm64`, `jvm("desktop")`, and `wasmJs`.
2. Create `shared/core-ai`, `shared/core-audio`, `shared/core-memory`, `shared/avatar-api`, `shared/avatar-2d`, `shared/avatar-25d`, and `shared/avatar-3d-foundation`.
3. Configure `gradle/libs.versions.toml` and wire `composeApp` to depend on all `shared:*` modules.

**Acceptance Criteria (AC-M0):**
- [ ] All modules compile cleanly from a single Gradle invocation.
- [ ] No hardcoded API keys or secrets exist in `commonMain`, `androidMain`, `iosMain`, or `build.gradle.kts`.
- **Verification:**
  ```bash
  ./gradlew :shared:avatar-api:allTests :composeApp:assembleDebug :composeApp:desktopJar
  ```

---

### Milestone 1: Shared AI Brain, Memory, & Audio/VAD Pipeline
**Tasks:**
1. **`core-memory`**: Define SQLDelight `2.4.1` schema (`ConversationMessage`, `PersonaMemory`, `MemoryFact` with FTS5 virtual table) and expose `Flow`-based repository in `commonMain`.
2. **`core-ai`**: Implement `CompanionOrchestrator` using `koog-agents:1.3.0` (or Ktor proxy client) supporting streaming token output, structured emotion tag extraction (`[emotion:happy,0.8]`), and memory retrieval injection.
3. **`core-audio`**:
   - Configure platform Acoustic Echo Cancellation (`VOICE_COMMUNICATION` on Android; `AVAudioSession.Category.playAndRecord` + `.voiceChat` on iOS).
   - Integrate Silero VAD (`sherpa-onnx` behind `expect`/`actual` `VoiceActivityDetector`) running continuously on mic input.
   - Implement `TtsStreamClient` over Ktor WebSockets (Cartesia `phoneme_timestamps` or configurable backend proxy) and an `AudioPlaybackClock` exposing current played sample timestamp in milliseconds.
   - Implement **barge-in**: when VAD detects user speech during `SPEAKING`, cancel the active LLM/TTS coroutine job, send `cancel: true` on the TTS WebSocket, flush the PCM audio queue, and transition to `LISTENING`.

**Acceptance Criteria (AC-M1):**
- [ ] `core-memory` persists and retrieves conversation turns and FTS5 memory facts across app restarts on Android, iOS, and Desktop.
- [ ] Streaming LLM responses emit text tokens and parsed `Emotion` updates without blocking the UI thread.
- [ ] Barge-in stops TTS audio playback and cancels the active TTS stream within **< 150 ms** of VAD speech-onset detection.
- [ ] `AudioPlaybackClock` reports monotonic playback time (ms) synchronized to actual audio hardware output, not network packet arrival.
- **Verification:**
  ```bash
  ./gradlew :shared:core-memory:allTests :shared:core-ai:allTests :shared:core-audio:allTests
  ```

---

### Milestone 2: Lifelike Behavior Engine (`shared/avatar-api`)
**Tasks:**
1. Implement `DefaultAvatarController` in `commonMain` driving a 60 FPS `StateFlow<AvatarFrameState>` loop.
2. Implement `AudioClockedLipSync`:
   - Primary path: Consume `(Viseme, startMs, endMs)` events from TTS and interpolate weights against `AudioPlaybackClock.positionMs`.
   - Fallback path: Smooth PCM RMS (`attack = 40ms`, `release = 120ms`) into `mouthOpen` when viseme timestamps are unavailable.
3. Implement `IdleLifeGenerator` coroutine:
   - Stochastic eye blinks (every 2.5–5.5 s, 140 ms blink curve, occasional double-blink).
   - Subtle eye saccades (`gazeX`, `gazeY`) and sinusoidal breathing (`breathPhase`).
   - Emotion decay timer returning high-intensity expressions smoothly toward `NEUTRAL` or baseline persona mood.

**Acceptance Criteria (AC-M2):**
- [ ] Unit tests verify `AudioClockedLipSync` outputs `0f` mouth openness when paused/silent and accurately interpolates scheduled visemes against a fake `AudioPlaybackClock`.
- [ ] `IdleLifeGenerator` produces continuous non-zero `breathPhase` and periodic `blinkLeft`/`blinkRight` pulses while in `IDLE` and `LISTENING` phases.
- [ ] State transitions (`IDLE` → `LISTENING` → `THINKING` → `SPEAKING`) never throw or leak coroutines under rapid barge-in stress tests (100 rapid cancellations).
- **Verification:**
  ```bash
  ./gradlew :shared:avatar-api:allTests
  ```

---

### Milestone 3: 2D Character Implementation (`shared/avatar-2d`)
**Tasks:**
1. Build `@Composable fun Avatar2DView(controller: AvatarController, mode: Avatar2DMode, modifier: Modifier)`:
   - **Mode A — `Compottie` (`2.3.3`):** Load `.lottie` / Lottie JSON from `ComposeResources`, bind `compottie-dot` state machine inputs (`phase`, `emotion`) and `rememberLottieDynamicProperties` for real-time `mouthOpen`, `blinkLeft`/`blinkRight`, and `gazeX`/`gazeY` without per-frame object allocations.
   - **Mode B — `ComposeCanvas` + Shaders:** Render a multi-part vector/bitmap character in `Canvas` (`DrawScope`) with procedural mouth/eye/head transforms and an optional SkSL (non-Android via `SkShader.asComposeShader()`) / AGSL (Android) rim-light or mood-glow shader behind `expect`/`actual`.
2. *(Optional Feature-Flagged Mode C)*: Add an isolated `avatar-2d-rive` adapter stub for `Rive-CMP` (`0.6.0`) if the project opts into Kotlin `2.4+` / CMP `1.12+`.

**Acceptance Criteria (AC-M3):**
- [ ] `Avatar2DView` renders at 60 FPS (Android/Desktop/iOS) with zero per-frame allocations in `rememberLottieDynamicProperties` or `DrawScope`.
- [ ] Speaking audio visibly drives mouth shape in sync with `AudioPlaybackClock`, and `Emotion` changes visibly alter facial expression / shader mood tint.
- [ ] Runs identically on Android, iOS, Desktop JVM, and WasmJS without native C/C++ dependencies.
- **Verification:**
  ```bash
  ./gradlew :shared:avatar-2d:allTests :composeApp:assembleDebug
  ```

---

### Milestone 4: 2.5D Character Implementation (`shared/avatar-25d`)
**Tasks:**
1. **Pure-KMP 2.5D Parallax Rig (`ComposeParallax25D`):**
   - Implement a layered character renderer (`backHair`, `torso`, `head`, `eyes`, `mouth`, `frontHair`) using `Modifier.graphicsLayer` (`rotationX`, `rotationY`, `cameraDistance`, `translationX/Y`) driven by `headYaw`, `headPitch`, `gazeX/Y`, and `breathPhase` with depth-ordered parallax multipliers.
   - Add an `expect`/`actual` SkSL/AGSL depth-map displacement shader pass for subtle 2.5D head-turn volume.
2. **Native 2.5D Bridge (`expect @Composable fun Native25DCharacterView(...)`):**
   - Define a unified `Native25DBridge` interface in `commonMain` accepting `AvatarFrameState` updates (mapping `mouthOpen`/`Viseme` to Live2D `ParamMouthOpenY`/`ParamMouthForm` or Spine bone/track weights).
   - **Android (`androidMain`)**: Implement `AndroidView` hosting `GLSurfaceView` (for Live2D Cubism Native/Java or `SpineView`), ensuring `onPause()`/`onResume()` and `spineView.isRendering = false` when off-screen.
   - **iOS (`iosMain`)**: Implement `UIKitView` hosting `MTKView` (Metal) with `UIKitInteropProperties(interactionMode = null)` so Compose retains touch gestures, plus an observer for `UIApplicationDidEnterBackgroundNotification` that **immediately pauses GPU submissions** when backgrounded.
   - Provide a C/C++ `cinterop` `.def` template and CMakeLists stub for linking `libLive2DCubismCore.a` / `spine-cpp` without committing proprietary SDK binaries.

**Acceptance Criteria (AC-M4):**
- [ ] `ComposeParallax25D` runs on all KMP targets (including iOS & Desktop) with smooth head-turn parallax, breathing, blinking, and lip-sync.
- [ ] `Native25DCharacterView` compiles cleanly for Android and iOS targets, passes `AvatarFrameState` parameters across `expect`/`actual`, and cleanly pauses/resumes GPU rendering on lifecycle background/foreground transitions.
- [ ] *Licensing Guardrail:* If Live2D is enabled, include a build-time/config flag `allowUserImportedModels = false` with a documented warning about Live2D's Expandable Application licensing terms.
- **Verification:**
  ```bash
  ./gradlew :shared:avatar-25d:allTests :composeApp:assembleDebug
  ```
  *(On macOS host, also verify iOS compilation: `./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64`)*

---

### Milestone 5: 3D Foundation Layer (`shared/avatar-3d-foundation`)
**Tasks:**
1. **Standardized 3D Avatar Contract (`commonMain`):**
   - Define `Blendshape52` (mapping all 52 Apple `ARFaceAnchor.BlendShapeLocation` keys to `FloatArray(52)`).
   - Define `VrmExpressionSet` (`happy`, `angry`, `sad`, `relaxed`, `surprised`, `aa`, `ih`, `ou`, `ee`, `oh`, `blink`, `blinkLeft`, `blinkRight`, `lookUp`, `lookDown`, `lookLeft`, `lookRight`).
   - Implement `AvatarStateTo3DMapper`: converts `AvatarFrameState` (visemes + emotion + gaze + blink + head pose) into both `FloatArray(52)` (ARKit) and `VrmExpressionSet` weights.
2. **60 Hz Bridge Protocol:**
   - Implement a lock-free / conflated `Channel` or `StateFlow<FloatArray>` serializer (`BlendshapePacket`) designed to stream **only** lightweight 52-float weight arrays at 60 Hz across a WebView `postMessage` or native C++/Godot bridge—explicitly forbidding raw PCM audio over the bridge.
3. **`expect`/`actual` 3D Surface Stub (`Avatar3DSurface`):**
   - Create `expect @Composable fun Avatar3DSurface(modelUri: String, blendshapeStream: Flow<FloatArray>, modifier: Modifier)` in `commonMain`.
   - Implement a working placeholder/diagnostic `actual` on Android, iOS, and Desktop that binds `blendshapeStream`, displays live ARKit/VRM weight telemetry, and documents the two drop-in Phase 2 backends:
     - **Path A (Fastest VRM 1.0):** `compose-webview-multiplatform` + `@pixiv/three-vrm` (`3.6.0`) with WebGL 2 fallback.
     - **Path B (Native GPU):** `Godot` (`org.godotengine:godot` AAR + `LibGodot`/`SwiftGodotKit` + `godot-vrm`) or `filament-kmp` (`0.10.1`, glTF 2.0 only).

**Acceptance Criteria (AC-M5):**
- [ ] `AvatarStateTo3DMapper` has 100% unit-test coverage verifying all 15 `Viseme` values and 6 `Emotion` states map to valid `0f..1f` `Blendshape52` and `VrmExpressionSet` weights.
- [ ] `Avatar3DSurface` renders inside `composeApp` when the user toggles Dimension = `3D (Preview)` and displays live 60 Hz blendshape updates driven by `DefaultAvatarController` without dropping frames.
- [ ] Zero dependency on deprecated `SceneKit` or `SceneView` Apple SDKs.
- **Verification:**
  ```bash
  ./gradlew :shared:avatar-3d-foundation:allTests :composeApp:assembleDebug
  ```

---

## 5. Agent Guardrails (Do Not Violate)

1. **No Raw PCM Across Bridges:** Audio capture, VAD, and RMS/viseme extraction stay in Kotlin/native C++; only `AvatarFrameState` or `FloatArray(52)` crosses into 2.5D/3D renderers.
2. **iOS Background GPU Safety:** Every `UIKitView` wrapping Metal/OpenGL ES (`MTKView`/`GLKView`) must halt GPU command buffer submissions on `UIApplicationDidEnterBackgroundNotification`.
3. **API Key Hygiene:** Never place OpenAI, Anthropic, Gemini, ElevenLabs, or Cartesia API keys in KMP client resources; route through a backend proxy or Firebase AI Logic + App Check.
4. **Ktor Engine Rules:** Use `OkHttp` (Android), `Darwin` (iOS), and `Java` (Desktop); never call `engine.close()` on Darwin while requests are in-flight.
