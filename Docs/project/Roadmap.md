# 🗺️ AndroidMaiden Roadmap

Welcome to the development journey of **AndroidMaiden**! This roadmap outlines our vision, current status, and the exciting features planned for the future.

---

## v0.3.0 — Multimodal Composer

The Android release brings ordered attachments, editable audio instructions, streamed segment progress and persistent reply versions to chat. The local model library adds verified downloads, model selection and recoverable replacements. See the [release checks](../qa/LocalVoiceMultimodal.md), [model library](../qa/ModelLibrary.md) and [model updates](../qa/ModelUpdates.md).

The APK supports arm64-v8a and x86_64. Local inference depends on a compatible model and sufficient memory. Hardware-specific behavior still requires physical device validation.

## v0.4.0 — Reliability and everyday use

These are proposed objectives for planning only. Implementation has not started.

| Objective | Acceptance target |
| --- | --- |
| Mobile reliability | Exercise imports, microphone permission recovery, speech handoff, memory pressure and model switching on representative devices. Publish a capability matrix with measured limits. |
| Long conversations | Profile scrolling, Markdown parsing, first output and memory with 1,000 messages. Improve the largest measured bottleneck and verify that edits and context changes invalidate reused state. |
| Audio and accessibility | Compare recognition and translation with time-aligned references. Check keyboard navigation, screen readers, reduced motion, RTL and large text across both chat layouts. |
| Model and file recovery | Exercise interrupted transfers, revoked folder permissions and storage exhaustion. Demonstrate rollback with two real model revisions and preserve working files and assignments. |
| Safe upgrades | Plan backup and restore checks for chats, attachments and settings. Define an upgrade path for existing APK signers before considering any signing change. |

## Foundation

- [x] **Core UI Framework:** Jetpack Compose Multiplatform integration.
- [x] **Android File System:** Explorer, storage analysis, smart sub-classification (Audio, Documents, APKs, Archives, Images, Videos).
- [x] **LLM Integration (Android):** Gemini API connection for character interaction.
- [x] **Task Management Foundation:** Local tasks, notes, checklist steps, and completion tracking.
- [ ] **Android Task Refinement Release:** Calendar views, multi-tag filters, recoverable deletion, durable reminders, and recurring tasks are implemented. Track verification in the [task development plan](../features/todo/Todo_Development_Plan.md).
- [x] **Base Components:** Extracted reusable `BaseCard` and `FileActions` toolbar.

---

## 🛤️ Short-Term: Enhancement & Polish (v0.2.0 - v0.5.0)


### 📁 File Management 2.0
- [ ] **Real-time Sync:** Functional `FileSyncManager` for cross-device consistency.
- [ ] **Advanced Organization:** Automated "One-click Clean" and folder rules.
- [ ] **Deep Analysis:** Visual storage charts (Pie/Bar) for file distribution.

### 💬 Character & AI
- [ ] Extend verified model capabilities on mobile.
- [ ] **Memory System:** Long-term conversation memory for the AI character.
- [x] Integrate system dictation and reply speech with shared chat controls.

### 🛠️ Utilities
- [ ] **Hardware Monitor:** Real-time CPU/GPU/Battery status dashboard.
- [ ] **Theming Engine:** Dynamic Material You support across all platforms.

---

## 🏔️ Long-Term: Ecosystem & Intelligence (v1.0.0+)
*Timeline: 1 Year+* 🌟

### 🌐 Full Multi-Platform Parity
- [ ] **Desktop/iOS/Web:** 100% feature parity with the Android version.
- [ ] **Cloud Sync:** Secure cloud backup for tasks and AI personality settings.

### 🧠 Advanced AI Features
- [ ] **Agentic Capabilities:** AI can perform file operations (rename/move) via natural language.
- [ ] **Custom Characters:** Tooling for users to create and share character "Personalities".

### 🔌 Extensibility
- [ ] **Plugin System:** Allow 3rd party developers to add new "Skills" or file analysis modules.

---
