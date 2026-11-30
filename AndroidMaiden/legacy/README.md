# Legacy source archive

This folder preserves source files that have no active callers. It sits outside the Gradle source sets. The archived files retain their original source text.

Original package paths below are relative to `src/commonMain/kotlin/com/example/androidmaiden/` in the listed module.

| Archived file | Original package path | Reason |
| --- | --- | --- |
| [PlaceholderEg.kt](composeApp/PlaceholderEg.kt) | `composeApp`, `presentation/ui/features/eg/` | Standalone placeholder UI and preview. |
| [Example.kt](composeApp/Example.kt) | `composeApp`, `presentation/ui/features/eg/` | Example task panel and character section. |
| [DraftSkillTree.kt](composeApp/DraftSkillTree.kt) | `composeApp`, `presentation/ui/features/others/` | Early tree prototype. The Skills screen uses `SkillTree`. |
| [DraftUI.kt](composeApp/DraftUI.kt) | `composeApp`, `presentation/ui/features/others/` | Standalone media preview experiments. |
| [testing.kt](composeApp/testing.kt) | `composeApp`, `presentation/ui/features/others/` | Standalone greeting UI experiment. |
| [deprecated.kt](shared/deprecated.kt) | `shared`, `core/util/deprecated/` | Unused `FileMetadata.extensionGroup()` overload. |
