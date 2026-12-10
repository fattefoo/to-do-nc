# Brief: Tablet FAB, collapsible trash groups, deleted-list recovery

Repo: `~/Sources/to-do-nc`
Baseline: commit `51c9f2f` / tag `v1.6.3` (working tree must be clean)
Stack: Kotlin, Jetpack Compose, Room, Gradle. Do not use a local model.

## Goal

Implement three user-facing fixes. Do not change unrelated behavior.

### A. Tablet: floating + instead of bottom add row

Current `TabletHomeScreen` renders a full-width `TabletAddBar` at the bottom and a separate
`QuickAddTaskComposer` below the two panes. That is wrong for tablets.

Requirements:
- Remove `TabletAddBar` entirely and remove the bottom-level composer/`composerOpen` state
  from `TabletHomeScreen`.
- Use the existing `TaskListScreen` floating action button (FAB) in the right detail pane:
  set `showAddFab = true` (or remove the `false` override) and let the built-in
  `QuickAddTaskComposer` open from that FAB.
- The FAB must be a circular floating `+` in the bottom-right of the right detail pane,
  matching the phone behavior. There must be no full-width "Aufgabe hinzufügen" row at the
  bottom.
- Keep the existing tablet two-pane layout and split.
- Add/adjust a Compose test that asserts the tablet screen uses the FAB and does not render
  the old bottom bar. If a test cannot instantiate the full tablet container, extract the
  relevant layout decision into a testable composable/parameter and test that.

### B. Trash: collapsible list groups

Current `TrashScreen` always renders every task inside every list group.

Requirements:
- Each group header is tappable and toggles expanded/collapsed state.
- Header displays list name, task count and a chevron (`KeyboardArrowDown` when expanded,
  `KeyboardArrowRight` when collapsed).
- Default state: expanded.
- Collapsing hides all task rows in that group; expanding restores them.
- State must survive recomposition and updates of the task flow; use `rememberSaveable`
  (or an equivalent stable keyed state) keyed by list ID. New groups start expanded.
- Keep the existing intro text, grouping order, restore action, swipe-to-permanently-delete
  and trash icon behavior.
- Add a Compose test that collapses a group, asserts its tasks disappear, expands it and
  asserts they return.

### C. Deleted complete list: group restore / permanent delete / restore one task

A complete list can currently be deleted via `ListRepository.deleteList()`. That removes
the list and tasks from Room immediately. We need a local trash entry for the deleted list.

Data model:
- Add nullable `deletedAt: Instant? = null` to `TaskListEntity` and `TaskList` (domain),
  map it in `EntityMappers.kt`, and add an index for `deletedAt`.
- Bump the Room database to version 6 and add `MIGRATION_5_6`:
  `ALTER TABLE task_lists ADD COLUMN deletedAt TEXT` plus an index
  `index_task_lists_deletedAt`. Wire it into `AppContainer`'s database builder.
- Active list queries (`TaskListDao.observeAll`, `getAll`, `getById`) must exclude
  `deletedAt IS NOT NULL`. Add explicit including-trash/observe-trash queries needed by
  `TrashRepository` (for example `observeAllIncludingTrash`). Existing list/tree/sync code
  must see only active lists.
- `RoomSyncStore`/`InMemorySyncStore` list methods should preserve deleted-list tombstones
  just like tasks: an incoming active list must not resurrect a deleted local list.

Deleting a list:
- `ListRepository.deleteList()` must still delete the list on the server. After the server
  deletion succeeds, do NOT call `store.deleteList(listId)`.
- Instead mark the list row `deletedAt = now`, mark all its tasks `deletedAt = now`, cancel
  their reminders, and remove all pending task ops for that list (CREATE/UPDATE/DELETE)
  because the calendar and all its tasks are already gone on the server. Keep the list and
  task rows for the local trash.
- Do not create a pending list DELETE op; there is no such op type.
- Preserve the existing rule that a list with sublists cannot be deleted.

Trash grouping:
- `TrashRepository` must include deleted lists even when they have no trashed tasks, and
  expose a group flag `isDeletedList` (or equivalent).
- Group headers for deleted-list groups get two actions:
  - **Liste wiederherstellen**: restore the list and all its trashed tasks.
  - **Endgültig löschen**: permanently delete the list row and every task in the group.
- Restoring the whole group:
  - Recreate the list on the server using `ListCalendarApi.createList` with the original
    name, color and parent list ID. Use the existing list ID in `ListMetadata` if supported;
    otherwise generate a new list ID consistently and move the restored tasks to it.
  - Clear `deletedAt` on the list and on the restored tasks.
  - Restore all tasks through `TaskRepository.restoreTasks` (queues CREATE ops as the
    existing restore logic does).
  - The group disappears after all tasks are restored; if a list is restored but some tasks
    remain trashed, the group remains for those tasks.
- Restoring one task in a deleted-list group:
  - Restore the list first (server create + clear tombstone), then restore the selected
    task; other tasks remain in trash.
  - The task must not be inserted while its list is still tombstoned.
- Permanently deleting a group:
  - Delete all tasks and the list row locally. Do not call the server again (the list was
  already deleted when it was trashed).
- If the list was deleted outside this app / the local list row is missing, keep the
  existing fallback behavior and show the group as "Unbekannte Liste"; restoring a task then
  must create a fallback list or report a clear error rather than inserting an orphan.

UI:
- In `TrashScreen`, deleted-list group headers show the restore/delete actions (overflow
  menu or compact icon buttons). Keep the collapse chevron independent from those actions.
- Permanent deletion prompts for confirmation. Restore shows the existing success message.
- Keep the existing task-level restore and swipe permanent-delete behavior.

## Acceptance / required verification

Run yourself and report command output:

```bash
cd ~/Sources/to-do-nc
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:assembleRelease --console=plain
```

Read the JUnit XML and report actual counts, not just `BUILD SUCCESSFUL`.
Required new tests:
- Tablet FAB/no bottom bar.
- Trash group collapse/expand.
- List delete moves list and tasks to trash; restore one task restores list + task;
  restore group restores list + all tasks; permanent group delete removes all.
- Room migration 5 -> 6 adds `deletedAt` and preserves rows.

Do not install the APK; Hermes will install it. Do not edit `docs/` except this brief.
Commit exactly one commit with message `Tablet FAB and deleted-list trash recovery` and the
trailer:

```
Co-authored-by: OpenCode <noreply@opencode.ai>
```

If a requirement is technically impossible, stop and write the blocker into
`docs/NEXT_STEPS.md`; do not silently implement a different behavior.
