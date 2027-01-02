# 📚 AndroidMaiden Developer Documentation

Welcome to the internal documentation for **AndroidMaiden**. This folder contains architectural designs, coding guidelines, and development status reports.

## 🧭 Documentation Index

### 🛠️ Guidelines & Standards

*   **[Android release workflow](guides/AndroidRelease.md)** covers version updates, build checks, signing and GitHub publication.

*   **[KMP Architecture](architecture/Architecture.md)** — Module responsibilities, source sets, engineering guidelines, and follow-up boundaries.
*   **[Coding Guidelines](architecture/Coding_Guidelines.md)** covers naming conventions and package structure.
*   **[UI Architecture & Naming](architecture/UI_Architecture_and_Naming.md)** covers Compose state hoisting and content views.
*   **[Architectural Refinement](architecture/Architectural_Refinement_Guide.md)** covers experimental APIs and platform adapters.
*   **[Android Features](platforms/AndroidFeatures.md)** documents Android-specific capabilities.

### 🏗️ Feature Designs

*   **[Task Management Development Plan](features/todo/Todo_Development_Plan.md)** — Android workflows, Room upgrades, reminder behavior, and release verification.
*   **[Character Chat Design](features/character/CharacterChatDesign.md)** covers the chat system, Regular and Virtual views, and LLM integration.
*   **[GLB Avatar Architecture](features/character/Avatar3DArchitecture.md)** documents motion frames, diagnostics, rig bindings, and Filament compatibility.
*   **[Character action TODOs](features/character/TODO_Character_Actions.md)** tracks the 2D and 2.5D work needed for each planned motion.
*   **[Character Artwork](features/character/CharacterArtwork.md)** documents the Companion’s art styles, asset provenance, and local authoring workspace.
*   **[File Analysis Design](features/file-system/FileAnalysis_Design.md)** covers file analysis and organization.
*   **[FileSystem Analysis](features/file-system/FileSystemAnalysis.md)** records the status of the file system features.
*   **[Theme Refactoring Plan](features/theme/ThemeRefactoringPlan.md)** covers dynamic themes and Material You support.
*   **[Skill Tree Concept](features/skills/SkillTreeConcept.md)** records the original design and prototype.
*   **[Music Announcer](features/skills/MusicAnnouncer.md)** covers local playback, lyrics, and player layouts. See the [contextual assistant checks](qa/CompanionLyrics.md).
*   **[Hybrid Markdown TODO](features/markdown/TODO_Markdown_Hybrid.md)** tracks work on the Markdown renderer.

### 📊 Project Status

*   **[Development Status](project/DevelopmentStatus.md)** covers Android, Desktop, iOS, and Web.
*   [Local model library and dispatch](qa/ModelLibrary.md) covers imports, downloads, routing and device acceptance.
*   [Chat reliability and LiteRT-LM](qa/ChatReliability.md) covers token accounting, thinking controls, attachment approval, interrupted replies and local model checks.
*   [Local voice and multimodal release checks](qa/LocalVoiceMultimodal.md) track model fixtures and platform coverage.
*   **[Roadmap](project/Roadmap.md)** tracks planned features and milestones.
*   **[KMP AI Companion Plan](project/kmp_ai_companion_codex_plan.md)** records the proposed implementation and acceptance criteria.
*   [Changelogs](changeLogs/) · [Screenshots](screenshots/) · [Repository snapshot](archive/onefetch1.txt)

### 💡 Troubleshooting & Lessons Learned

*   **[File Classification & Asset Decoding Guide](qa/FileClassification_LessonsLearned.md)** covers Scoped Storage scanning, APK icon extraction, memory management, and Compose grid layout.
*   **[Markdown QA](qa/MarkdownSystem_QA.md)** describes Markdown rendering checks.

---

## 📝 Documenting New Features

When adding a new major feature, create its design document under `features/` and add it to this index. [Documentation templates](templates/)
