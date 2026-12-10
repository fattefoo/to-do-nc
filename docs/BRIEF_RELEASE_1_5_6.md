# Brief: Rebase release metadata onto 1.4.2 dev line for 1.5.6

Repo: `~/Sources/to-do-nc`
Current branch: `feature/release-1.5.6` (from `dev`).
Do not merge, push, tag, release, reset branches, or delete releases in this run.

## Intent

All post-1.4.2 work is being reorganized under the 1.4.2 development line:

- Dev integration version: `1.4.2+dev+206`
  - `featureCount = 2` (Papierkorb, TLS 1.3 / post-quantum TLS)
  - `bugCount = 6` (six bundled bug fixes after 1.4.2)
- Release version on `main`: `1.5.6`

The existing versioning code uses `baseVersion` for both main and dev. Add a
**release version override** so main can be 1.5.6 while dev/feature branches remain
`1.4.2+dev+206`.

## Changes

### `gradle/version.properties`

Set exactly:

```properties
baseVersion=1.4.2
releaseVersion=1.5.6
featureCount=2
bugCount=6
```

### `app/build.gradle.kts`

- Read and validate optional `releaseVersion` (same strict MAJOR.MINOR.PATCH validation as
  `baseVersion`). It is required for this release migration, so fail with a clear error if
  missing/invalid.
- On `main`: use `releaseVersion` for `versionName` and for the `versionCode` components.
  Expected on main: `versionName=1.5.6`, `versionCode=1050600`.
- On every non-main branch: use `baseVersion` and the existing dev suffix/counters.
  Expected on this feature branch: `versionName=1.4.2+dev+206`, `versionCode=1040406`.
- Preserve `printVersion`, monotonic versionCode arithmetic, branch detection, and debug
  suffix behavior.
- Do not change app code, tests, or branch state.

### `docs/GITFLOW.md`

- State that the current dev/feature line is `1.4.2+dev+206` and the corresponding main
  release is `1.5.6`.
- Document the `releaseVersion` override: main uses it; dev/feature use `baseVersion` and
  the counters.
- Clarify that the post-1.4.2 commits are integrated through `dev` and merged to `main` as
  the 1.5.6 release.

## Verification

Run:

```bash
cd ~/Sources/to-do-nc
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:printVersion --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain
JAVA_HOME=/home/n4rf/.local/opt/jdk-21 ./gradlew :app:assembleRelease --console=plain
```

On this branch expected: `versionName=1.4.2+dev+206`, `versionCode=1040406`. Report actual
JUnit XML counts. Do not install; Hermes will install and publish later.

Commit once:
`Prepare 1.4.2 dev line for 1.5.6 release`
with trailer:

```
Co-authored-by: OpenCode <noreply@opencode.ai>
```
