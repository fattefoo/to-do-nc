# Brief: Cross-device list deletion reconciliation

**Branch:** `bug/sync-list-deletion`  
**Base:** `dev` at `1.5.6+dev+309` (`1050909`)  
**Issues:** #24 (`BUG-SYNC-002`), #25 (`TASK-SYNC-002`)  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Problem

Deleting a list on the Pixel puts it into the Pixel trash, but after syncing both devices the tablet still shows the list as active. Root cause in `SyncEngine.pull()`: discovery upserts the server list set, but never reconciles locally known lists that have disappeared from a successful discovery response. A CalDAV calendar deleted on one device therefore remains active in another device's Room database forever.

The list in the report is `isMyDay`; the fix must cover normal and hidden lists.

## Required implementation

In `SyncEngine.pull()`, after a successful `CalDavDiscovery.listCalendars(home)` result and before/after the normal upsert, reconcile locally known active lists that are absent from the discovered set:

- Compare discovered `listId`s with `store.getListsIncludingTrash()`.
- For each local list with `deletedAt == null` that is absent from discovery:
  - skip `readOnly` lists,
  - skip lists whose `href` starts with `pending://` (locally created, not yet on the server),
  - skip lists already deleted,
  - mark the rest deleted with `store.markListDeleted(list.listId, Instant.now())`.
- Preserve already tombstoned lists and all normal behavior for discovered lists.
- This must apply to normal lists and `isMyDay` lists.
- Do not hard-delete rows; the existing trash/tombstone semantics must apply.
- Do not reconcile after a failed/aborted discovery (the exception path already prevents this).
- Do not modify the server.

Suggested location: a small private `reconcileMissingLists(discovered, now)` helper called from `pull()` after `val lists = discovery.listCalendars(home)` and after/around `store.upsertLists(lists)`. Use a single timestamp for the batch.

## Versioning

`gradle/version.properties`:

```properties
baseVersion=1.5.6
releaseVersion=1.5.6
featureCount=3
bugCount=10
```

Expected:

```text
versionName=1.5.6+dev+310
versionCode=1050910
```

## Tests

Add to `SyncEngineTest` (and use `InMemorySyncStore`/MockWebServer as existing tests do):

1. `missingRemoteListIsMarkedDeletedLocally`: seed an active list (with sync state) and a task, discovery returns no calendars; after `pull()`:
   - list absent from `getLists()`,
   - present in `getListsIncludingTrash()` with `deletedAt != null`,
   - task present in `getTasksIncludingTrash()` with `deletedAt != null`.
2. `pendingLocalListIsPreserved`: seed `href = "pending://..."`, discovery empty; remains active.
3. `readOnlyListIsPreserved`: seed `readOnly = true`, discovery empty; remains active.
4. `existingTombstoneIsPreserved`: seed deleted list; discovery empty; still deleted, not duplicated.
5. `discoveredListIsNotDeleted`: normal existing test remains green.

Run full `:app:testDebugUnitTest --rerun-tasks`, `:app:assembleDebug`, `:app:assembleRelease`. Read JUnit XML; report counts. One known flaky attachment test may fail once; rerun once if it is the only failure.

## Device verification

If Pixel and/or tablet are connected:

- Install debug/release and trigger sync; confirm the missing list disappears from the active overview and appears in trash on the device that still had it.
- Do not clear release data.
- Capture UI dump/screenshot evidence in `/tmp`.
- If only one device is connected, verify the local post-sync state and report the other device as pending; do not fabricate cross-device evidence.

## Out of scope

- UI changes, versioning unrelated to this bug, releases, `main`, issue hierarchy changes.

## Commit

One commit:

```text
fix(sync): reconcile lists deleted on another device (#BUG-SYNC-002, #24, #25)

Co-authored-by: OpenCode <noreply@opencode.ai>
```
