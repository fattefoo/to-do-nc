# Brief: Local Mode M1 — Profile, skip login, local operation, account-menu spacing

**Branch:** `feature/local-mode`  
**Base:** `dev` at `1.4.2+dev+206`  
**Issues:** #5 (US-LOCAL-001), #6, #7, #11, #12; later #8, #9, #10, #13 are out of scope for this run.  
**Authoring:** OpenCode/GPT-6-Luna only. Hermes is orchestrator; do not ask questions.

## Goal

Implement the first production slice of local mode:

1. A user can skip Nextcloud sign-in, see the required notice, and use exactly one local profile.
2. The local profile is a first-class account that coexists with Nextcloud profiles and can be switched to/from.
3. The local profile supports the normal app surface without any Nextcloud network call: lists, tasks, sub-tasks, My Day, reminders, search, widgets, trash, and attachments.
4. Fix `BUG-ACCOUNTMENU-001`: the account options menu must have more top spacing on Pixel and tablet; the top gap must equal the visual gap between menu options; tablet items are slightly larger. This is bundled because it is the same account UI and test area.
5. Bump the dev counters from 206 to 307: `featureCount=3`, `bugCount=7`.

## Decisions already made (do not re-open)

- One local profile per installation. Skipping again opens the existing local profile.
- One active profile at a time; other profiles stay stored and are switchable.
- Local mode includes all existing features except Nextcloud synchronization and sharing. Local attachments are supported.
- Sharing UI must not be offered for the local profile; local lists cannot be shared.
- List transfer, complete-profile transfer, and trash “show all profiles” are **out of scope for this run**; do not implement them here. Keep the architecture ready for later tasks.
- Account-menu spacing: top gap equals the gap between the options; tablet items slightly larger.

## Required implementation

### 1. Account model and credential store

- Extend the persisted account model so a local profile is distinguishable from a server account without fake server credentials leaking into network code.
- Keep backward compatibility with the existing encrypted `AccountVault` JSON and legacy single-credential migration.
- Exactly one stable local profile ID; repeated skip must resolve to that same account.
- Provide a `SessionManager` API to create/activate the local profile. The local profile has a friendly display name (e.g. “Lokales Profil”) and a local identifier shown in the UI (e.g. “Lokal”).
- `AccountCredentials`/account type must expose a reliable `isLocal`/account-kind property used by repositories and UI. Do not use a blank server URL as the only discriminator.
- Saving a real Nextcloud account while a local profile exists must not overwrite or delete the local profile; it becomes a separate account.
- Removing the local profile must delete its database only after explicit confirmation, as with existing accounts.
- `SessionManager.logout()` must remain safe for local profiles.

### 2. Skip login and notice

- On `LoginScreen`, below the “Mit Nextcloud verbinden” button, show a link-style action “Überspringen” (blue, underlined, accessible, test tag `local-mode-skip`).
- Tapping it opens an `AlertDialog` notice: data is stored locally and can later be transferred to a Nextcloud account. Confirm action creates/activates the local profile; cancel does nothing. Confirm test tag `local-mode-confirm`.
- The existing login flow and language selector must keep working.
- After confirmation, navigate to the main screen as with a successful login.
- If the local profile already exists, skip must activate the existing profile, not create a second one.

### 3. Local-only operation (no network)

- `AppContainer`/repository construction must choose local implementations when the active account is local.
- Add a local list API implementing `ListCalendarApi`; create/rename/color/move/delete/restore operations affect Room only and return deterministic local hrefs. No `DavClient`, no HTTP.
- Add a local My Day API implementing `MyDayCalendarApi`; ensure it reuses the existing hidden `isMyDay` list instead of creating a new one every call.
- Add a local attachment repository implementing the existing `AttachmentApi`; copy selected bytes into app-internal storage, enforce the existing 25 MiB limit, return an `Attachment` whose URL can be resolved later, and implement `download` for opening. No HTTP.
- `SessionManager.sync()` must be a safe no-op for local profiles; `SyncWorker` must not attempt network work for local profiles; `onActiveAccountReady` must not schedule sync work for local profiles.
- The main UI and settings must not show a broken “sync failed” experience in local mode: hide/disable the sync action, show a clear local-mode status, and keep the rest of the UI working.
- Hide sharing affordances for local profiles (list share menu, member dialogs, share actions). Do not make network sharing calls.
- Reminders, search, widgets, trash, quick-add, list/task editing, My Day and local attachments must work.
- Existing Nextcloud profiles must continue to use the current behavior unchanged.

### 4. Account switching and account management

- The Accounts screen lists the local profile and Nextcloud profiles; the local profile is marked active when selected.
- Switching between local and Nextcloud profiles rebuilds the container/DB as today and preserves all account databases.
- “Add account” still opens the login screen; the local profile remains stored.
- The account menu/account header displays a sensible local URL/status rather than an empty Nextcloud URL.
- Do not clear or delete other account databases during switching.

### 5. Account menu spacing bug (#11/#12)

- `AccountMenu` is a full-screen overlay and currently starts at the top of the window without status-bar insets.
- Add `statusBarsPadding()` (or equivalent) so the content begins below the Android status bar.
- The top gap from the status bar to the first option must equal the visual gap between two adjacent options. Derive both from one shared spacing value; do not hardcode unrelated magic values.
- Remove or reposition the existing divider if it distorts that equality.
- Pixel: visibly more top spacing than the current 8 dp header/zero overlay.
- Tablet (`screenWidthDp >= 720`): increase spacing further and make the three items slightly larger (icon and text/touch target), while keeping the top gap equal to the inter-option gap.
- Preserve the three items exactly: “Konto hinzufügen”, “Konten verwalten”, “Einstellungen”.
- Keep existing click behavior and test tags.

### 6. Versioning

Update `gradle/version.properties` on this feature branch:

```properties
baseVersion=1.4.2
releaseVersion=1.5.6
featureCount=3
bugCount=7
```

Expected `./gradlew :app:printVersion`:

```text
versionName=1.4.2+dev+307
versionCode=1040507
```

Do not change `releaseVersion` or `main`. Do not create a tag or release.

## Tests required in this run

- Credential-store tests: legacy migration still works; a local account persists; repeated skip resolves one local account; a Nextcloud account added alongside local remains separate; account removal selects a remaining account.
- Session/account routing tests: local profile uses its own DB name; local sync is a no-op; switching accounts keeps databases.
- Local operation tests: create/rename/move/delete/restore local list; local quick task; local My Day ensure reuses one hidden calendar; local attachment upload/download and size limit.
- Login Compose test: skip link visible; notice dialog appears; confirm invokes local creation; cancel does not.
- Account menu Compose/unit test: Pixel top spacing uses the shared inter-option gap; tablet item size is larger; top gap equals inter-option gap; all three labels present.
- Keep existing tests green. Run the full `:app:testDebugUnitTest` with `--rerun-tasks` at the end and inspect JUnit XML yourself. One known flaky attachment test may fail once; rerun once if that exact test is the only failure, and report it honestly.
- Build `:app:assembleDebug` successfully. Do not assemble a release, tag, or release artifact in this run.

## Constraints

- Do not modify `main`, tags, releases, or GitHub issues.
- Do not implement list transfer, complete-profile transfer, trash-all-profiles, or new settings toggles; later runs handle #8, #9, #13 and #10.
- Do not add network calls for local profiles.
- Do not touch unrelated behavior or localization beyond the labels needed here.
- Preserve existing test tags and public behavior for Nextcloud profiles.
- Use one commit at the end with the trailer:

```text
Co-authored-by: OpenCode <noreply@opencode.ai>
```

Commit subject: `feat(local-mode): add local profile and fix account menu spacing (#5, #12)`

## Acceptance commands

```bash
cd ~/Sources/to-do-nc
JAVA_HOME=$HOME/.local/opt/jdk-21 ./gradlew :app:printVersion --console=plain
JAVA_HOME=$HOME/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=$HOME/.local/opt/jdk-21 ./gradlew :app:assembleDebug --console=plain
git status --short
git log -1 --format=full
```

Do not claim success without the command output and JUnit counts. Stop and report a blocker if an existing test fails for an unrelated reason; do not rewrite unrelated tests to hide it.
