# AndroidMaiden task management

## Product benchmark

Microsoft To Do gives due dates, reminders, and repeats their own controls. TickTick separates quick capture from date-based views, and Todoist combines priority, tags, and date filters. AndroidMaiden uses these workflows to guide the Android-first release. [Microsoft To Do](https://support.microsoft.com/en-us/todo/add-due-dates-and-reminders-in-microsoft-to-do) · [TickTick](https://help.ticktick.com/articles/7055782283059396608) · [Todoist](https://www.todoist.com/help/todoist/features/introduction-to-filters-V98wIH)

## Android workflows

- Quick add accepts a title and optional due date. The editor also handles notes, category, tags, priority, one-level checklists, reminders, and daily or weekly task repetition.
- Inbox shows active tasks without a category. Overdue and Today use the device's calendar date. Upcoming includes tomorrow through seven days from today. The day refreshes at midnight and on resume. A foreground clock check also picks up clock or zone changes within 30 seconds.
- Search matches titles, notes, categories, and tags. Selected tags match case-insensitively and all must match. The home panel ranks up to three active tasks by overdue status, due date, priority, and creation time.
- Checklist progress is independent of parent completion. Completion records a timestamp. Delete and Clear completed move tasks to Recently Deleted and offer Undo. Recently Deleted supports restore and confirmed permanent deletion.
- Completing a repeating task keeps the current occurrence and creates the next eligible date on its schedule. Its checklist starts unchecked. A one-time reminder carries its calendar offset into the next occurrence. Daily and weekly notifications stay with the occurrence on which they were configured.

## Architecture and storage

Compose collects lifecycle-aware state from the task ViewModel. The domain defines task rules, queries, and a coroutine-friendly repository contract. Room implements task mutations and their reminder scheduling changes in the same transaction. The Android adapter drains the scheduling outbox on process startup and on committed changes. Its worker rechecks the task ID, schedule revision, and trigger, then posts the current title and advances repeating notifications. Android may delay WorkManager delivery. The editor reports disabled delivery and links to app notification settings. [Android WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work)

Room supports upgrades from v5 and v6 to v7. The migration keeps IDs and other app tables, converts legacy due instants to dates in the device zone, and backfills JSON checklist and tag data. It retains the original delimiter fields for recovery where the old encoding is ambiguous. Migrated reminders keep their configured time zone across daylight-saving changes. Database versions without a full migration path fail explicitly to preserve their data.

## Release verification

- Exercise v5 and v6 upgrades with the production Room graph and fixture rows for tasks, file metadata, and chat.
- Run shared calendar and task selection tests plus repository checks for stale edits, batch deletion, restore, reminder revisions, and duplicate recurrence.
- Run Android build and lint. Verify notification permission, scheduled delivery, stale work, task navigation, date pickers, and undo on an Android device or emulator. Use the compact, medium, expanded, editor, checklist, and home mock previews when checking layout.

### Verification in this change

The Android debug APK built successfully. Tablet and compact emulator checks covered capture, due-date editing, Upcoming, weekly recurrence, and undo. An unsaved editor draft survived resizing from the compact layout to the tablet layout. A scheduled WorkManager reminder fired after the app process was stopped, and tapping it opened the corresponding task editor. The editor also showed the disabled-notification state.

Eight isolated task tests passed, including Room upgrades from v5 and v6, calendar and daylight-saving rules, stale editor writes, reminder revisions, deletion recovery, and the ViewModel draft flow. The project-wide JVM task remains blocked by existing Desktop expect/actual declarations. Android lint reports existing missing translations for hardware, chat, and appearance resources.

Desktop and iOS background delivery, first-class projects, saved filters, calendar layout, natural-language capture, sync, and collaboration are future work.
