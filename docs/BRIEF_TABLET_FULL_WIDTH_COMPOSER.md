# Brief: Tablet quick-add composer must span the full screen width

Repo: `~/Sources/to-do-nc`
Baseline: commit `3549510` (v1.6.5), clean working tree.
Current tablet screenshot: `/home/n4rf/.hermes/cache/scratch/quickadd-165.png`

## Defect

On the tablet two-pane layout, tapping the floating `+` opens the quick-add composer only
inside the right task pane. The composer is therefore only as wide as the task overview
(x≈right pane). The user wants the **tablet composer to span the full screen width**
across both panes, while keeping the floating `+` behaviour and removing it as soon as the
composer opens.

Phone layout must remain unchanged: the composer stays in the phone task screen, full width
of the phone.

## Required UX

- Tablet still has a floating circular/rounded `+` FAB at the bottom-right of the right
  task pane, matching the phone FAB.
- Tapping that FAB opens `QuickAddTaskComposer` as a **bottom overlay across the entire
  tablet width** (left sidebar + right task pane), with the same content and keyboard
  behaviour as now.
- While the tablet composer is open, the FAB is hidden.
- Closing the composer restores the FAB; changing the selected list/filter dismisses the
  composer.
- No new persistent bottom row is introduced.
- On phone, `TaskListScreen` keeps its existing internal FAB/composer unchanged.

## Suggested implementation (keep it minimal)

- Add an optional external quick-add request callback to `TaskListScreen`, e.g.
  `onQuickAddRequested: (() -> Unit)? = null`.
  - When non-null, tapping the built-in `AddTaskFab` calls that callback instead of setting
    the internal `composerOpen`; the internal bottom composer must not be shown.
  - When null, current phone behavior remains exactly as-is.
- In `TabletHomeScreen`, keep the selected list/detail ViewModel and add
  `var composerOpen by remember { mutableStateOf(false) }`.
  - Wrap the two-pane layout and composer in a root `Box`:
    - `TabletTwoPaneLayout` as before, with `showAddFab = !composerOpen` passed to the
      detail pane.
    - `onQuickAddRequested = { composerOpen = true }` passed through `TabletDetailPane`
      to `TaskListScreen`.
    - If `composerOpen`, render one `QuickAddTaskComposer` at
      `Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()` in the root Box;
      `onAdd = detailViewModel::addQuickTask`, `onDismiss = { composerOpen = false }`.
  - Dismiss the composer when `selected` changes (`LaunchedEffect(selected)`).
- Do not duplicate the FAB: use the existing `TaskListScreen` FAB via the external callback.
- Ensure the composer is genuinely outside the right-pane width constraint; its measured
  width should equal the root screen width (minus its own horizontal 10.dp margins).
- Add a Compose regression test:
  - Tablet layout with composer open.
  - Assert the composer bounds start at the root's left edge (within margins) and its width
    is clearly larger than the left pane width; assert no bottom add row exists.
  - Assert closing hides the composer and the FAB returns.
- Add a test that phone `TaskListScreen` with `onQuickAddRequested = null` still opens its
  internal composer.

## Out of scope

- Do not change the chips/timing row alignment committed in `1cc6f34`.
- Do not change trash, list recovery, sync, or phone visuals.
- No APK install by the coding agent; Hermes handles install/UI verification.

## Acceptance

Run yourself:
```bash
cd ~/Sources/to-do-nc
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:assembleRelease --console=plain
```

Report actual JUnit XML counts. Commit once with message
`Open tablet quick-add across full width` and trailer
`Co-authored-by: OpenCode <noreply@opencode.ai>`.
