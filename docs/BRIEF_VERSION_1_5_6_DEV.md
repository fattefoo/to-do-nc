# Brief: Correct dev base after the 1.5.6 release

**Branch:** `feature/local-mode`  
**Trigger:** User correction: `1.4.2+dev+307` cannot be the build version when the release is already `1.5.6`.  
**Authoring:** OpenCode/GPT-6-Luna only.

## Required change

The local-mode feature starts after the shipped `1.5.6` release. Move the dev base forward:

`gradle/version.properties`:

```properties
baseVersion=1.5.6
releaseVersion=1.5.6
featureCount=3
bugCount=7
```

Expected `./gradlew :app:printVersion`:

```text
versionName=1.5.6+dev+307
versionCode=1050907
```

- Do not change `releaseVersion` to a new release yet; it stays `1.5.6`.
- Do not create a tag or GitHub release.
- Update `docs/GITFLOW.md` so the current dev/feature line reads `1.5.6+dev+307`, the released main line is `1.5.6`, and the example explains the post-1.5.6 local-mode line. Do not rewrite historical briefs.

## Verification

```bash
JAVA_HOME=$HOME/.local/opt/jdk-21 ./gradlew :app:printVersion --console=plain
git diff --check
```

One commit with trailer:

```text
chore(version): base local mode dev line on 1.5.6 (#5)

Co-authored-by: OpenCode <noreply@opencode.ai>
```
