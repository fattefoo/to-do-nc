# GitFlow and Android versioning

## Branch model

- `main` is the release branch. It receives changes from `dev` only after the user explicitly approves the merge.
- `dev` is the integration branch.
- `feature/<theme>` and `bug/<theme>` are short-lived work branches created from `dev`. A branch may bundle related work across the same theme, code area, and tests.
- The orchestrator is the only one who pushes. Never force-push or rewrite `main` or `dev`.

Create a feature or bug branch from the latest `dev`:

```bash
git switch dev
git pull --ff-only
git switch -c feature/my-theme
# or
git switch -c bug/my-theme
```

## Pull requests

Every up-merge must go through a pull request; never directly push or merge a branch into
its target branch.

- `feature/*` or `bug/*` → `dev`: create a PR. Hermes/OpenCode may review it and merge it
  after checks pass, including self-review.
- `dev` → `main`: create a PR, but do not merge until the user explicitly approves. Do not
  create a release, tag, or upload without that approval.

Only the orchestrator pushes branches. Do not push directly from feature/bug work unless
directed by the orchestrator.

Every PR body must include concise bullet lists of all new/changed features and fixed bugs.
Link each item to its user story or bug report when available. Otherwise, give every
change a stable unique identifier (`FEAT-...`, `BUG-...`, GitHub issue number, or commit
SHA); never leave a change without an identifier. Include the same identifiers in the
merge commit message.

Use a real merge commit, not squash or rebase. Include the PR number and all identifiers:

```text
Merge PR #123: <short summary> [FEAT-...] [BUG-...]
```

Example PR body:

```markdown
## Features
- [FEAT-123](https://example.com/story/123) Add task reminders

## Fixed bugs
- [BUG-456](https://example.com/bug/456) Keep completed tasks after restart

## Identifiers
- FEAT-123 / BUG-456
```

Example merge commit:

```text
Merge PR #123: Add task reminders and preserve completed tasks [FEAT-123] [BUG-456]
```

## Issue hierarchy

Every user story is a GitHub issue labelled `user-story` with a stable `US-...` ID. Every
implementation task is a separate GitHub issue labelled `task`, linked as a GitHub
**sub-issue** of its user story. Bug reports are GitHub issues labelled `bug`; when a bug
belongs to a story, link it as a sub-issue too.

- The **sub-issue sidebar is the authoritative task tracker**. Do not use markdown
  checkboxes in the story body as the task tracker; the story body keeps the description,
  acceptance criteria, decisions and links.
- Create the story issue first, then create each task issue, then add it with the GitHub
  sub-issues API. Verify the result with `sub_issues_summary` before starting work.
- A task issue must name its parent story in the body and carry its own stable ID
  (`TASK-...`, `BUG-...`, or a GitHub issue number).
- PR bodies and merge commits reference the story and task issue numbers/IDs.
- When a story is complete, all required sub-issues must be closed or explicitly waived;
  close the story only after its acceptance criteria are verified.

Example linking an existing task issue to story issue `#5`:

```bash
TASK_ID=$(gh api repos/OWNER/REPO/issues/6 --jq .id)
gh api --method POST repos/OWNER/REPO/issues/5/sub_issues -F sub_issue_id="$TASK_ID"
gh api repos/OWNER/REPO/issues/5 --jq .sub_issues_summary
```

## Bundled work and counters

Group related feature and bug work into one feature/bug branch and build/test once for the bundle, not after each individual item. Increment `featureCount` for a feature bundle and `bugCount` for a bug bundle in `gradle/version.properties` on that feature/bug branch. When the bundle is merged, update the corresponding counts on `dev` so its counters reflect the integrated work. `featureCount` is 0–9 and `bugCount` is 0–99; the combined counter resets only as part of an explicitly coordinated version update.

## Version scheme

`gradle/version.properties` stores the numeric `MAJOR.MINOR.PATCH` base version, the `releaseVersion` override, and the feature/bug counters. The current dev/feature line is **`1.5.6+dev+307`**, and the released `main` line is **`1.5.6`**. On `main`, the app uses `releaseVersion` with no development suffix. On every other branch, it uses `baseVersion` and the counters:

```text
MAJOR.MINOR.PATCH+dev+XYZ
```

`XYZ` is `featureCount * 100 + bugCount`, padded to three digits. For example, after the 1.5.6 release, the local-mode development line uses base `1.5.6` with three features and seven bugs, producing `1.5.6+dev+307`. This is a development version, not a new release; the released `main` line remains `1.5.6`.

The Android `versionCode` uses the selected version's components: `major * 1_000_000 + minor * 10_000 + patch * 100 + devCode`, where `devCode` is zero on `main` and the combined counter elsewhere. Use `:app:printVersion` to verify the calculated name and code.

## Release approval gate

Merge `dev` into `main` only after the user's explicit approval. **Never create a GitHub release, tag or upload without the user's explicit approval.** Do not force-push or rewrite either long-lived branch.
