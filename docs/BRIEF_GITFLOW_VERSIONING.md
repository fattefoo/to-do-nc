# Brief: GitFlow branch and versioning setup

Repo: `~/Sources/to-do-nc`
Current branch for this run: `feature/gitflow-versioning` (created from `dev`, which was created from `main` at v1.6.7).
Do not create or push tags/releases. Do not touch git branches or merge.

## Goal

Establish a GitFlow development process and an automatic Android version scheme.

### Branch model

- `main` = release branch; only merged from `dev` after explicit user approval.
- `dev` = integration branch.
- `feature/<theme>` and `bug/<theme>` = short-lived branches from `dev`.
- A single feature/bug branch may contain several related bugs/features, grouped by theme, code area and test area. Build/test once per bundle, not after each individual item.
- Only the orchestrator pushes; do not force-push or rewrite `main`/`dev`.

Document this in `docs/GITFLOW.md`, including the release-approval rule:
**never create a GitHub release, tag or upload without the user's explicit approval**.

### Version scheme

Base app version: `MAJOR.MINOR.PATCH` (current `1.6.7`).

Branch builds use:

```text
MAJOR.MINOR.PATCH+dev+XYZ
```

`XYZ` is always three digits:

- hundreds digit = feature-bundle counter (0–9)
- last two digits = bug counter (00–99)
- combined value = `featureCount * 100 + bugCount`, zero-padded to 3 digits.

Examples:
- first bug bundle: `1.6.7+dev+001`
- first feature bundle: `1.6.7+dev+100`
- one feature + one bug: `1.6.7+dev+101`
- two features + five bugs: `1.6.7+dev+205`

`main` builds use only `1.6.7` (no dev suffix).

Implement this so it is computed, not manually typed into `defaultConfig`:

- Add `gradle/version.properties` with:
  ```properties
  baseVersion=1.6.7
  featureCount=0
  bugCount=1
  ```
  This makes the current branch version `1.6.7+dev+001`.
- In `app/build.gradle.kts`, read those properties.
  - Parse `baseVersion` as exactly three numeric components; fail the build with a clear error on invalid values.
  - `featureCount` must be 0..9; `bugCount` must be 0..99.
  - Detect the current git branch (`git rev-parse --abbrev-ref HEAD`). `main` => release version without suffix; every other branch (`dev`, feature, bug) => `baseVersion+dev+XYZ`.
  - Keep the existing debug `versionNameSuffix = "-debug"` behavior.
- `versionCode` must remain a monotonically useful integer. Use:
  `major * 1_000_000 + minor * 10_000 + patch * 100 + devCode`
  where `devCode` is 0 on `main` and `featureCount*100+bugCount` on dev/branches.
  For 1.6.7+dev+001 this is `1060701`; main 1.6.7 is `1060700`.
- Add a Gradle task `printVersion` that prints `versionName=...` and `versionCode=...` so the workflow is verifiable.

Update `docs/GITFLOW.md` with:
- exact branch commands,
- counter update rules (increment feature/bug counts in `gradle/version.properties` on the feature/bug branch; update `dev` counts when merged),
- one build/test per bundled branch,
- release approval gate,
- current starting state `1.6.7+dev+001`.

## Acceptance

Run and report actual output:

```bash
cd ~/Sources/to-do-nc
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:printVersion --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:assembleRelease --console=plain
```

Expected on this branch: `versionName=1.6.7+dev+001`, `versionCode=1060701`.
Do not install, do not release, do not create tags, do not merge branches.

Commit exactly one commit on `feature/gitflow-versioning`:
`Add GitFlow versioning`
with trailer:

```
Co-authored-by: OpenCode <noreply@opencode.ai>
```
