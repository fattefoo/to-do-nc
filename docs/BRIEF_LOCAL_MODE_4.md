# Brief: Local Mode M4 — Complete local-profile transfer from Accounts

**Branch:** `feature/local-mode`  
**Base:** `1.5.6+dev+307` (`1050907`)  
**Issues:** #5 (US-LOCAL-001), #13 (`TASK-LOCAL-006`)  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Goal

Implement the complete local-profile transfer:

- Start from the **Accounts screen**, on the local profile (decision A in #13).
- The user selects a target Nextcloud profile.
- All supported local data is transferred: every local list tree, tasks, sub-tasks, attachments, reminders and recurrence data.
- The local profile is removed **only after the complete transfer succeeds**.
- If no target is available, or if a target list title collides, the transfer must not remove the local profile and must report the problem.
- A failure leaves the local profile and all its data intact.

## Required implementation

### 1. Batch transfer service

Add a service (for example `CompleteProfileTransferService`) that:

- Requires the active account to be local.
- Resolves the selected non-local stored account.
- Finds all local root lists (`parentListId == null`, `!isMyDay`, not deleted).
- Uses the existing `ListTransferService` for each root with:
  - target account,
  - the current title,
  - `deleteSource = false`.
- Stops on the first duplicate/failure and returns a typed result containing the affected list and the completed count.
- On all-success, returns a result with the target account and count. It must **not** remove the local profile itself; the caller owns the removal after the result is returned.
- Does not touch source data until the caller removes the local profile.
- Local attachment bytes are read through the existing local attachment helper.
- Add a cleanup helper for local attachment files and invoke it only when the local account is actually removed.

### 2. Accounts screen UI

- On the local account row (when it is the active account), add an action/button:
  **„In Nextcloud überführen“**.
- Tapping it opens a dialog:
  - target Nextcloud profile selector (all stored non-local accounts),
  - explanation that the local profile and its data will be removed only after a successful complete transfer,
  - confirm/cancel.
- If no Nextcloud target exists, show a clear message and disable the action.
- Show progress while transferring; prevent double submission.
- On success:
  - remove the local account through `SessionManager.removeAccount(localId)`,
  - delete its local attachment directory/database via the existing account-removal path,
  - show a success message and leave the target profile available.
- On duplicate/failure:
  - keep the local profile and data,
  - show the affected list/title and a clear error; do not silently drop or rename.
- If the local row is not active, either hide the action or explain that the local profile must be active first; do not switch accounts silently.

### 3. Tests

- `CompleteProfileTransferService`:
  - multiple local root lists and sublists, tasks/subtasks, attachments, reminders;
  - success returns count and does not delete source;
  - duplicate/failure stops and source remains;
  - target account selection validated.
- Accounts Compose test:
  - action visible for active local profile;
  - target selector/dialog appears;
  - no-target message;
  - cancel does not transfer;
  - success callback wired (fake service).
- Existing tests stay green.
- Full `:app:testDebugUnitTest --rerun-tasks` + `:app:assembleDebug`.
- Pixel debug verification:
  1. Open Accounts from the active local profile; confirm the new action and dialog.
  2. With no target, confirm the message and that the local profile remains.
  3. Do not create real credentials or delete the release profile.
- Evidence in `/tmp`.

## Out of scope

- Trash changes (already #9), new releases/tags, `main`, GitHub issues.
- Auto-renaming duplicate target lists; report the conflict instead.

## Commit

One commit:

```text
feat(local-mode): transfer a complete local profile (#13, #5)

Co-authored-by: OpenCode <noreply@opencode.ai>
```
