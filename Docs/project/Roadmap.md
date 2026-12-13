# 🗺️ AndroidMaiden Roadmap

Welcome to the development journey of **AndroidMaiden**! This roadmap outlines our vision, current status, and the exciting features planned for the future.

---

## Local intelligence and voice

The [release matrix](../qa/LocalVoiceMultimodal.md) tracks evidence and remaining checks.

| Milestone | Status | Next acceptance check |
| --- | --- | --- |
| v0.2.0 RC1 | Packaged on macOS | Verify live dictation and permission recovery |
| v0.2.0 | Release candidate | Complete voice checks and document device coverage |
| v0.3.0 Alpha 1 | Ordered draft and message attachments | Exercise termination during large imports |
| Alpha 2 | Shared tray, desktop drops and native pickers | Check Finder drag and paste, mobile document access and accessibility |
| Alpha 3 | Local image and follow-up verified | Evaluate distinct images, OCR and translation with labeled fixtures |
| Alpha 4 | Audio questions, transcription and translation | Compare vocals and window boundaries with reference annotations |
| Beta | Mixed Gemma input and versioned history | Test long conversations, model switches and provider limits |
| v0.3.0 | Pending | Complete performance, accessibility and release checks |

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
