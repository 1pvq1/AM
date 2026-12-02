# GLB-first avatar foundation

## Runtime boundary

`CharacterRenderState` is the immutable snapshot for one character. Its base layer carries breathing and micro-sway. The body track identifies the action instance, phase, progress, and pose weight and includes the chat head roll and reply nod. The face track carries screen-relative gaze, blink cadence and weight, expression, and mouth openness. Positive gaze points right and down.

The shared `AnimationDirector` advances these tracks. The versioned manifest binds semantic action IDs to timed renderer inputs and neutral anchors. The pixel binding preserves authored sprite boundaries from `PixelArtClips`. The raster and SVG renderers share the layered binding. An interrupted illustration exits from the sampled pose before the next action starts.

The Compose host supplies one clock for each visible scene. It suspends frame updates below the started lifecycle state and resets its baseline on resume. ThemeMatching groups Pixel Art under **2D** and both illustration styles under **2.5D**. **3D** shows diagnostics for the same director and preserves the playhead. Tap, Thinking, and Reply are offline inputs.

Rive and Cubism bindings can describe staged native motions. The optional platform factory resolves a renderer only when a runtime and neutral binding are available. A future adapter should initialize to the current snapshot on attach, apply continuous parameters per frame, and fire stage transitions once per action instance. Keep native resources and rendering threads behind the platform bridge.

## First GLB rig

Use one self-contained glTF 2.0 binary with embedded buffers and textures. Keep the root at floor level, distances in meters, +Y up, and the character facing +Z. The prototype uses a skinned mesh with `Idle` and `Wave` animation clips. Idle loops and Wave begins and ends at rest so it can play once in chat or loop in ThemeMatching. Validate the exported GLB before wiring it into a renderer. [glTF specification](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html#coordinate-system-and-units) [Khronos glTF Validator](https://github.com/KhronosGroup/glTF-Validator)

Use unique names for the bound nodes and clips. Author the head and eye control nodes with local +Z forward and +Y up. Resolve each morph target to its index on the named mesh at asset load time. The exporter convention `mesh.extras.targetNames` can supply those indices. Apply the controls after evaluating the base clip, relative to that frame's pose, and keep the blink weights free of baked animation tracks. [glTF morph targets](https://registry.khronos.org/glTF/specs/2.0/glTF-2.0.html#morph-targets)

| AM input | GLB binding |
| --- | --- |
| `IDLE` and `WAVING` | Sample animation clips `Idle` and `Wave` at the supplied clip position. |
| `headRollDegrees` | Apply additive rotation on `Head` around local +Z. Negate the screen-space roll when converting degrees to radians. |
| `replyNod` | Pitch `Head` around local +X from neutral to 8° at full weight. |
| `gaze.x` and `gaze.y` | Yaw both `Eye.L` and `Eye.R` about local +Y up to ±18°. Pitch about local +X up to ±12°. |
| `blink` | Set `BlinkLeft` and `BlinkRight` on the `Face` mesh to the same input weight. |
| `breathing` | Drive `Breath` on the `Torso` mesh when the model supplies it. |

## Local model viewer

On Apple Silicon macOS, open **Skills → Theme Matching → 3D → Open 3D viewer** to test and debug models in a separate window. The viewer discovers the checkout's `Private/civital` library when available. **Choose folder** selects any local library, and **Refresh** scans it again after adding models.

GLB variants with a shared filename stem in the same directory are grouped. The scanner recognizes `.base` and `.rigged` suffixes, including dash and underscore separators. A file with a skinned mesh takes priority even if variant names are misleading. Rigged models expose their embedded clips and a Nod action when a head bone is available. Static models expose view controls.

The desktop package includes a small AppKit host with an offline WKWebView and Three.js r180. Compose launches this window and the viewer exits when its parent process exits. WKWebView reads only the selected local GLB files and the bundled viewer resources. The downloaded models are loaded in place because the supplied folder has no license records. The renderer source and its MIT license ship together. [Three.js r180 source](https://github.com/mrdoob/three.js/tree/r180)

## Filament compatibility

The planned native renderer uses Filament KMP and `gltfio`, with Metal on Apple Silicon macOS and OpenGL ES on Android for the first prototype. The foundation uses AM's existing build stack. The published requirements below apply to the upstream Compose integration guide. Resolving a pinned set of artifacts, including a lower-level adapter if needed, belongs to the renderer prototype. [Filament KMP getting started](https://github.com/Erkko68/filament-kmp/blob/main/docs/guide/getting-started.md)

| Component | AM baseline | Compatibility check |
| --- | --- | --- |
| Kotlin | 2.2.20 | The guide lists 2.0+ for Kotlin. Check the Kotlin metadata of the pinned JVM and Android artifacts with AM's compiler. |
| Compose Multiplatform | 1.9.0 | The current `filament-compose` guide lists 1.12+. A direct adoption of the documented setup would change AM's Compose baseline. |
| Android build | AGP 8.13.1, compile SDK 36, min SDK 24 | The documented integration lists AGP 9.1+, compile SDK 37, and min SDK 24. Check AAR requirements and packaged JNI ABIs for the pinned release. |
| macOS packaging | Compose Desktop JVM with jpackage on Apple Silicon | Check that the signed or packaged app loads the correct arm64 native library from its bundle. The project's 0.10.1 release notes report a fix for loading on macOS 11 and later. |

Before enabling a 3D style, load a validated GLB from local app resources in a packaged macOS build and on an Android device. Check resize, pause and resume, and resource release when the surface leaves composition. Measure desktop frame time and readback at compact and expanded sizes. The documented desktop Compose path copies frames through CPU memory by default, with an experimental GPU-sharing path. Keep the dependency and any toolchain changes scoped to the renderer integration. [Filament KMP releases](https://github.com/Erkko68/filament-kmp/releases) [Filament KMP platform notes](https://github.com/Erkko68/filament-kmp/blob/main/docs/guide/platform-notes.md)
