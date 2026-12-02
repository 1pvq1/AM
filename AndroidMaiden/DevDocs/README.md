# 📚 AndroidMaiden Developer Documentation

Welcome to the internal documentation for **AndroidMaiden**. This folder contains architectural designs, coding guidelines, and development status reports.

## 🧭 Documentation Index

### 🛠️ Guidelines & Standards
*   **[KMP Architecture](Architecture.md)** — Module responsibilities, source sets, engineering guidelines, and follow-up boundaries.
*   **[Coding Guidelines](Coding_Guidelines.md)**: General project standards, naming conventions, and package structure.
*   **[UI Architecture & Naming](UI_Architecture_and_Naming.md)**: Detailed standards for Jetpack Compose, state hoisting, and "Content" views.

### 🏗️ Feature Designs
*   **[Task Management Development Plan](Todo_Development_Plan.md)** — Android workflows, Room upgrades, reminder behavior, and release verification.
*   **[Character Chat Design](CharacterChatDesign.md)**: Deep dive into the chat system, view modes (Regular vs. Virtual), and LLM integration.
*   **[GLB Avatar Architecture](Avatar3DArchitecture.md)** documents motion frames, diagnostics, rig bindings, and Filament compatibility.
*   **[File Analysis Design](FileAnalysis_Design.md)**: Architecture for the file system analysis and organization features.
*   **[Theme Refactoring Plan](ThemeRefactoringPlan.md)**: Strategy for implementing dynamic themes and Material You support.

### 📊 Project Status
*   **[Development Status](DevelopmentStatus.md)**: Current progress overview across Android, Desktop, iOS, and Web.
*   **[Roadmap](Roadmap.md)**: Planned features and versioning milestones.
*   **[FileSystem Analysis](FileSystemAnalysis.md)**: Specific status of file system related features.

### 💡 Troubleshooting & Lessons Learned
*   **[File Classification & Asset Decoding Guide](QA/FileClassification_LessonsLearned.md)**: Technical lessons on Scoped Storage scanning, APK icon extraction, memory management, and Compose grid layout optimization.

---

## 📝 Documenting New Features

When adding a new major feature, please create a corresponding design document in this folder and update this `README.md` index. Use the templates in the `templates/` directory for consistency.

---
*Last Updated: Feb 2025*
