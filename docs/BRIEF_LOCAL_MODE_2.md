# Brief: Local Mode M2 — Transfer a local list to a Nextcloud profile

**Branch:** `feature/local-mode`  
**Base:** `1.5.6+dev+307` (`1050907`)  
**Issues:** #5 (US-LOCAL-001), #8 (`TASK-LOCAL-003`)  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Goal

Implement the local-list transfer from a local profile to a user-selected Nextcloud profile.

The user story requires:

- The action is in the three-dot menu of the task overview (the list detail screen).
- A dialog lets the user edit the list title and choose the target Nextcloud profile.
- “Delete from source” is a switch, default **on**.
- If the target already has a list with the same title, a separate rename dialog must appear; do not silently overwrite.
- All content is transferred: sublists, tasks, sub-tasks, attachments, reminders and recurrence data.
- Source data is deleted only after the whole transfer succeeds and only when the switch is on.
- A failure leaves both source and target usable; no partial target tree is left behind.

## Decisions already made

- The user chooses the target Nextcloud profile.
- All supported content is transferred.
- The source is a local profile list (local mode); transfer starts from the active local profile.
- Local mode excludes Nextcloud sync/sharing except for this explicit transfer.

## Required implementation

### 1. Cross-profile database access

- Add a small account-database opener/resolver that can open the Room database for any stored account using the existing database naming and migration list. The active container must not be closed or replaced.
- Close target database connections when the transfer finishes.
- Do not switch the active account during a list transfer.

### 2. Transfer service

Add a service (for example `ListTransferService`) with a typed result and a single public operation:

```kotlin
suspend fun transfer(
    sourceListId: String,
    targetAccountId: String,
    newTitle: String,
    deleteSource: Boolean,
): TransferResult
```

Requirements:

- Read the source list subtree and all its tasks from the active local database.
- Build a source-parent → target-list mapping; create parent lists before children on the target account.
- Create target lists through the target account’s own credentials and `CalDavDiscovery`/`CalDavCalendarApi`; do not use the active `SessionManager` for the target.
- Copy tasks with stable parent/child mapping. Preserve task fields (title, notes, status, priority, due, reminder, rrule, sort order, attachments, etc.) and generate new task UIDs to avoid collisions; remap `parentTaskId` through the UID mapping.
- Upload local attachments to the target account and replace each attachment URL with the target URL. If any upload fails, abort the whole transfer.
- Persist target list/task rows in the target database and push them to the target account (pending operations plus a target sync, or direct DAV writes). A target task must end up with a real server `href`/etag after success.
- `DuplicateListTitle` must be returned before any mutation when a target list with the same normalized (trimmed, case-insensitive) title already exists. The UI then opens the rename dialog and calls the transfer again with the new title.
- On any failure after target work started, remove the created target lists/tasks (remote and local) and return a typed error; never delete source data.
- On success and `deleteSource = true`, delete the source list tree from the local profile. On `false`, keep it.
- Do not transfer shares; local lists have none. Do not transfer local-only settings.

### 3. UI

- Add “In anderes Profil verschieben” to the three-dot menu of `TaskListScreen` when:
  - the active account is local,
  - a real list is open,
  - the list is writable.
- Tapping it opens a dialog with:
  - editable title (initial: current list name),
  - target Nextcloud profile selector (all non-local stored accounts),
  - switch “Aus Quelle löschen” default on,
  - confirm/cancel.
- If there is no Nextcloud target, show a clear message and do not start a transfer.
- If the target has a duplicate title, open the required rename dialog with the title field and explain the collision. Confirm runs the transfer with the edited title.
- Show progress, success and error feedback; do not leave a stuck dialog.
- After success with source deletion, navigate back to the overview so the deleted list is not opened. If source is kept, refresh normally.
- Keep all existing list menu actions (sort, rename, color, print, delete) intact.

### 4. Tests

- Transfer service tests with Room + a fake target API:
  - parent and child lists, tasks and sub-tasks;
  - attachments (local file → target upload) and reminders;
  - duplicate title returns the typed result and mutates nothing;
  - delete-source on success; keep-source when off;
  - failure rolls back target and leaves source intact.
- UI/Compose tests:
  - menu action visible only for local writable list;
  - target selector and delete switch render;
  - duplicate rename dialog appears and resubmits;
  - cancel does nothing.
- Run full `:app:testDebugUnitTest --rerun-tasks` and inspect JUnit XML; `:app:assembleDebug`.
- Install debug on the connected Pixel (`de.todonc.debug`) and verify:
  1. Local list menu shows the new action.
  2. Dialog opens with title, target selector and default-on switch.
  3. With no Nextcloud target, the clear message is shown (do not create real credentials).
  4. Existing local list operations still work.
- Capture UI dump/screenshot evidence in `/tmp`.

## Out of scope

- Complete-profile transfer (#13) and trash-all (#9).
- Sync scheduling for inactive Nextcloud accounts beyond the explicit transfer sync.
- New GitHub releases/tags; no changes to `main` or issues.

## Version and commit

- Keep `1.5.6+dev+307` / `1050907`; do not bump counters for this task.
- One commit:
  `feat(local-mode): transfer local lists to Nextcloud profiles (#8, #5)`
  with trailer `Co-authored-by: OpenCode <noreply@opencode.ai>`.
