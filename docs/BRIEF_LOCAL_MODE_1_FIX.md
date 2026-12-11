# Brief: Local Mode M1 fix — activation crash and local widget freshness

**Branch:** `feature/local-mode`  
**Issues:** #14 (`BUG-LOCAL-001`), #5, #6, #7, #11, #12  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes orchestrates; do not ask questions.

## Context

The first M1 implementation is committed as `5fd2048`. On a Pixel 8 Pro debug build, skipping login and confirming the local profile crashes before the local overview opens:

```text
java.lang.IllegalStateException: Database is closed
  at de.todonc.data.repo.TaskRepository.observeLists(TaskRepository.kt:29)
  at de.todonc.ui.screen.MainViewModel.<init>(MainViewModel.kt:40)
```

The account reload closes the old `AppContainer`, while the login screen also explicitly navigates to `MAIN`; the old composition creates `MainViewModel` against the closed Room database. See issue #14 and `~/.hermes/cache/scratch/local-main.png`.

## Required fixes

### 1. Local activation must not race the container reload

- Remove or restructure the explicit navigation in the skip-login confirmation that races the account reload.
- The first `MAIN` composition must always receive the new, open `AppContainer` for the active local profile. Do not instantiate repositories/ViewModels against a container whose database has been closed.
- A robust solution is preferred: introduce a small container-generation/active-account state that the NavHost observes and rebuilds after the reload, or otherwise ensure the new activity owns the first main composition. Do not simply catch `IllegalStateException`.
- Switching local ↔ Nextcloud and adding a Nextcloud account from local mode must use the same safe path.
- Preserve the existing Nextcloud login flow.

### 2. Local widget freshness

- Local profiles never run `SyncWorker`, so the current `WidgetUpdater` only runs on app start. Local list/task create/update/delete/complete/restore operations must refresh the scoped widget snapshot without requiring an app restart.
- Implement this cleanly (for example a debounced Room invalidation observer in `AppContainer` for local mode, or an explicit local update callback after mutations). Avoid recursive/duplicate update loops and avoid network calls.
- Add/keep a test proving widget data reflects a local list/task mutation.

### 3. Verification

- `./gradlew :app:printVersion` remains `1.4.2+dev+307` / `1040507`.
- Full `:app:testDebugUnitTest --rerun-tasks` green; inspect JUnit XML.
- `:app:assembleDebug` successful.
- Install the debug APK on the connected Pixel (`adb install -r -d ...`; debug package is `de.todonc.debug`) and verify:
  1. Skip → notice → confirm opens the local overview, no crash.
  2. Account menu opens below the status bar with the new spacing.
  3. Create a local list and quick task; open the account menu and verify local profile label.
- Capture `uiautomator dump` + screenshot evidence in `/tmp` and report exact paths. Do not clear the user’s release app data (`de.todonc`); only use `de.todonc.debug`.
- Create one commit with:
  `fix(local-mode): prevent closed-database race and refresh local widgets (#14, #5)`
  and trailer `Co-authored-by: OpenCode <noreply@opencode.ai>`.

## Out of scope

- List/profile transfer (#8, #13), trash-all (#9), and any release/tag.
- No changes to `main`, GitHub issues, or release artifacts.
