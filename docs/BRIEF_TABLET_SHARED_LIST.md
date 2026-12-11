# Brief: Tablet overview composition and owner-only shared-list deletion

**Branch:** `bug/tablet-overview-list-permissions`  
**Base:** `dev` at `1.5.6+dev+307` (`1050907`)  
**Issues:** #17 (`US-TABLET-002`), #18 (`US-SHARED-001`), tasks #19/#20/#21  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Goal

Fix two user-visible issues:

1. On the Galaxy Tab S10 Ultra, the left pane must retain the complete overview — profile header, pinned views (“Mein Tag”, “Aufgaben”, “Geplant”, “Wichtig”), list tree, “Papierkorb” and sync status — while account options are open. Account options must be a compact overlay/dropdown, not a full replacement of the left pane.
2. A list shared with the current user but owned by another user must not be deletable. The delete menu item must be hidden; the repository must also reject a direct delete call. Owner-shared lists and local lists remain deletable.

## Evidence / reproduction

- Current tablet overview (account menu closed): `~/.hermes/cache/scratch/tablet-overview.png` shows the desired full overview.
- Current tablet account menu open: `~/.hermes/cache/scratch/tablet-now.png` shows only the three account options in the left pane; the overview is covered.
- Code: `TabletHomeScreen` embeds `MainScreen`; `MainScreen.AccountMenuOverlay` uses a full-size `AccountMenu`, which replaces the left-pane overview on tablet.
- Existing owner detection is wrong: `TaskViewModels.kt` uses `isOwner = uiState.list?.shared != true`; `ListHeader` shows the delete item whenever `canManage` is true; `ListRepository.deleteList` only checks writability.

## Required implementation

### 1. Tablet account options

- Make the tablet account options compact: a dropdown/popover anchored to the account header, or a small overlay with a bounded width/height, based on the left pane.
- The full overview must remain visible and unobstructed (or only minimally covered by the compact menu) before, during and after opening account options.
- Tapping outside, system back, and the existing close affordance must dismiss the options and leave the overview in place.
- Keep phone behavior as-is unless a shared helper naturally improves it.
- Preserve the account menu spacing/size behavior from #12 and all three options.
- Do not remove `statusBarsPadding` or reintroduce status-bar overlap.

### 2. Shared-list deletion permission

- Add a correct owner predicate based on `TaskList.ownerPrincipal` and the active account login (last path segment, case-insensitive). A null owner principal means the list is local/legacy and is treated as owned.
- Pass the current login into `TaskListViewModel` (and its factory/call sites) and use the owner predicate for `isOwner`.
- Keep `canManage`/other actions available for shared writable lists; only the delete action is owner-only. Hide the delete menu item when not owner and keep rename/color/sort/print/transfer/sharing behavior as appropriate.
- Add a repository-level guard in `ListRepository.deleteList` using a current-user provider; direct calls must fail with a clear German error and leave data untouched.
- Ensure owner-shared lists can still be deleted.
- The active container should provide `{ sessionManager.credentials.value?.loginName }`; per-profile trash repositories should provide the owning account login.

### 3. Version

Update `gradle/version.properties`:

```properties
baseVersion=1.5.6
releaseVersion=1.5.6
featureCount=3
bugCount=9
```

Expected:

```text
versionName=1.5.6+dev+309
versionCode=1050909
```

Do not change `releaseVersion`, `main`, or create a release/tag.

## Tests

- Tablet Compose/Robolectric test: opening account options does not remove the overview; overview nodes (profile header, pill views, list tree, trash, sync status) remain present; compact menu has all three options; outside/back closes it.
- Phone regression: account menu still works.
- Owner predicate tests: owner principal current, sharee principal different, null/local list, case/URL normalization.
- `ListRepository` test: non-owner shared delete rejected; local and owner-shared delete allowed.
- UI test: delete menu absent for non-owner shared list, present for owner/local; other menu actions remain.
- Full `:app:testDebugUnitTest --rerun-tasks` + `:app:assembleDebug` + `:app:assembleRelease`.
- Pixel and Galaxy Tab S10 Ultra (both connected): install debug/release, verify account-options behavior and shared-list delete visibility. Do not clear release app data. Capture screenshots/UI dumps in `/tmp`.
- One known flaky attachment test may fail once; rerun once if it is the only failure and report honestly.

## Out of scope

- Local-mode features, releases, `main`, issue hierarchy changes, unrelated list actions.

## Commit

One commit:

```text
fix(tablet): keep overview visible and restrict shared-list deletion (#17, #18, #19, #20, #21)

Co-authored-by: OpenCode <noreply@opencode.ai>
```
