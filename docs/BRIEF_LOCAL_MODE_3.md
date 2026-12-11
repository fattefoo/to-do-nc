# Brief: Local Mode M3 — Profile-aware trash (active profile, session override, permanent setting)

**Branch:** `feature/local-mode`  
**Base:** `1.5.6+dev+307` (`1050907`)  
**Issues:** #5 (US-LOCAL-001), #9 (`TASK-LOCAL-004`)  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Goal

Implement the trash behavior from the user story:

- By default, the trash shows only items from the **selected/active profile**.
- A temporary option for the current session shows **all profiles** (local and Nextcloud).
- A permanent setting in Settings controls the default, as a switch analogous to “Dynamische Farben”.
- When the permanent setting is on, the temporary option can turn the combined view off for the session.
- The combined view includes local and Nextcloud profiles; restore and permanent-delete work directly from it.

## Required implementation

### 1. Settings and session state

Add to `AppSettings` / `SettingsStore`:

- `trashShowAllProfiles: Boolean = false`
- setter and persisted key.

Add an in-memory session state owned by `AppContainer` (not persisted):

- `MutableStateFlow<Boolean?>` where `null` means “follow the permanent setting”.
- Setting it to `true`/`false` is the temporary override for the current app session.
- It survives navigation within the session but resets on process/app restart.
- Changing the permanent setting must not overwrite an existing session override.

### 2. Profile-aware trash data

- Extend `TrashGroup` with backward-compatible `profileId` and `profileName` defaults so existing callers/tests still compile.
- Introduce a profile-scoped trash source that exposes groups and actions for one account.
- The active profile continues to use the active `AppContainer` repositories.
- Inactive profiles must be opened through the existing `AccountDatabaseResolver` (or an equivalent shared opener), with:
  - their own `RoomSyncStore`,
  - `TaskRepository`,
  - a `ListRepository` whose `ListCalendarApi` is:
    - `LocalCalendarApi` for an inactive local profile,
    - a Nextcloud account-scoped list API for an inactive Nextcloud profile (create/update/delete using that account’s credentials; do not use the active `SessionManager`).
  - Close these databases when the app container closes.
- Implement an aggregate/trash view model layer that combines the active profile (when it should be visible) and all stored profiles (when “all” is active). Do not duplicate tasks; each profile DB owns its rows.
- The default active view must never include rows from another profile.

### 3. Actions

- `restore(task, profileId)`, `restoreGroup(listId, profileId)`, `deletePermanently(task, profileId)`, and `deleteGroupPermanently(listId, profileId)` must route to the owning profile.
- Restore of a deleted list must use that profile’s list API, so it can be recreated on its Nextcloud server if needed.
- Restored/deleted data must not affect the active profile’s database.
- Permanent delete applies only to the owning profile.
- Purge expired trash across all profiles when the combined view is active; active-only purge otherwise.
- Show profile context (name/label) in group headers when multiple profiles are visible to avoid ambiguity.

### 4. UI

- Trash top area: a clear switch/row “Alle Profile anzeigen” with test tag `trash-show-all`.
  - It reflects the effective value (permanent setting or session override).
  - Tapping it sets the session override.
  - A short caption explains that this is temporary for the current session.
- Group headers show the profile name when the combined view is active.
- All existing restore/permanent-delete/swipe/group actions continue to work.
- Settings > Papierkorb: add a switch “Alle Profile anzeigen” (test tag `settings-trash-show-all`) wired to the permanent setting; keep the retention selector.
- German labels consistent with the app; preserve existing labels where possible.

### 5. Tests

- Settings persistence: default false; setter persists; session override does not persist.
- Aggregate flow: active-only excludes other profiles; all mode includes local + Nextcloud groups; no duplicates.
- Actions route to the correct profile DB; active profile data untouched when acting on another.
- Deleted-list restore uses the owning profile’s list API.
- UI tests: toggle visible and works; group profile labels appear in all mode; settings switch wired.
- Existing trash tests remain green.
- Full `:app:testDebugUnitTest --rerun-tasks` + `:app:assembleDebug`.
- Install `de.todonc.debug` on the connected Pixel and verify:
  1. Default trash shows the active local profile only.
  2. Toggle “Alle Profile anzeigen” and back; temporary state works.
  3. Settings switch persists across an app restart (debug only; do not clear release data).
  4. Existing restore/delete actions remain usable.
- Capture UI dump/screenshot evidence in `/tmp`.

## Out of scope

- Complete-profile transfer (#13).
- Releases/tags, `main`, GitHub issues.
- New version counter bump; keep `1.5.6+dev+307` / `1050907`.

## Commit

One commit:

```text
feat(local-mode): add profile-aware trash view (#9, #5)

Co-authored-by: OpenCode <noreply@opencode.ai>
```
