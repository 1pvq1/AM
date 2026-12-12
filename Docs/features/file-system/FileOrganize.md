## I. Tag Model and Dual-Track Collaboration of "Virtual View + Physical Directory" 

Traditional file management only recognizes "physical paths," while the value of tags lies in breaking the constraints of a single directory tree. However, it's important to note that on Android mobile devices, physical files can be moved, renamed, or deleted by external applications at any time; therefore, tags must be fault-tolerant and interpretable.

Tag Data Model and Hierarchical Design

Supports basic tags (such as #invoice, #pending review, #materials) and lightweight hierarchical/grouping (such as project/Plan A, status/pending archive), and can be accompanied by colors or semantic roles (e.g., distinguishing between "content tags" and "action/status tags").

Define unified FileTag, TagRule, and query expressions (such as intersection A AND B, union A OR B, exclusion NOT C, and the "untagged files" view) in commonMain, facilitating cross-platform reuse of retrieval and filtering logic.

Collaboration Strategy with Physical Paths

Default "Soft Binding (Metadata Index)": Tags are stored in a local database (e.g., SQLDelight/Room KMP), associated through unique file identifiers/path mappings, avoiding frequent physical name changes that could disrupt the original directory structure.

Optional "Rule Linkage (Automatic Relocation)": When a user tags a file type with a specific tag or triggers "Organize by Tag," the system can preview and execute physical moves/archives according to rules, while simultaneously recording change logs for retrospective analysis.

Broken Links and Drift Fault Tolerance

After mobile files are externally cleaned up or renamed, the Tag index should not be silently lost. Instead, it should be marked as "Pending Verification/Path Changed," and during background scanning or access, an attempt should be made to recover it by fingerprint/filename matching, or the user should be prompted for confirmation.

## II. Efficient Interaction Between Cross-Directory Organization and "Batch Move" The "constant back-and-forth path selection and movement" you mentioned earlier is essentially caused by linear navigation within a single mobile view. The core of cross-directory organization is decoupling "file selection" from "target determination."

Staging Tray Workflow

When browsing any directory or tag view, long-press or select files to add them to the bottom/collapse the staging tray. The staging tray remains active while switching pages, searching, or browsing target directories, displaying the current number and size of selected files.

After reaching the target folder or selecting a tag, you can perform "Move Here," "Copy Here," or "Batch Attach/Remove Tags" with a single click within the staging tray, eliminating the need to repeatedly backtrack and reselect between "Select Files" and "Select Directories."

Target Path Quick Anchors

The move/archive panel prioritizes displaying: recently used target directories, pinned favorites, directories recommended based on the current file type/category, and quick entry points for creating subfolders, reducing the number of times you need to open deep directories level by level.

Preview Before Organizing and Safe Rollback

When dealing with batch moves, batch renames, or automatic organization according to rules, a change preview list is provided first (source path -> target path, name conflict handling strategies such as "Skip/Overwrite/Automatic Rename").

Combining local operation history stacks with undo or short-term temporary storage reduces the psychological burden of batch operations.

## III. Semi-automatic organization suggestions based on "analysis and classification"
Since analysis and classification capabilities are already available, the organization phase can naturally involve "machine suggestions + manual confirmation," instead of purely manual file dragging:

Batch organization suggestions based on classification/features

For example, after scanning for a large number of screenshots, installation packages, duplicate files, or specific types of documents scattered in a directory, a one-click action can be provided: "Batch tag #screenshots," "Place in specified organization directory," or "Move to cleanup/archive area."

Rule-based organization (Rules / Smart Actions)

Allows users to accumulate frequently used organization actions (e.g., "Compressed packages/installation packages older than 30 days and not tagged in the download directory -> prompt for archiving or cleanup"), transforming one-time manual operations into reusable organization solutions.

## IV. Boundary Delineation between KMP Architecture and Android Advanced Modes

To avoid the problem of "strong coupling at the underlying level, a single failure leads to a complete system crash," it is recommended to clearly separate the organization logic from the underlying file access/advanced capabilities:

**commonMain (Pure Business and State Layer)**

Responsible for the Tag system, query and filtering engine, staging basket state management, organization plan/preview calculation, operation undo stack, and local index persistence.

Ensure this part of the logic does not depend on Android Context or specific file system APIs, facilitating unit testing and subsequent multi-platform reuse.

**Platform Adaptation Layer (Android actual + Advanced Capability Bridging)**

Encapsulates a unified file operation interface for different permission levels (standard storage access, full disk management permissions, Shizuku/Root, etc. advanced modes), clearly indicating the return status as success, partial failure, or restricted permissions.

When a directory cannot be accessed/modified due to permission or system restrictions, only the operation result and prompt for that entry are isolated, without affecting the normal use of the staging basket, Tag retrieval, and other directories.