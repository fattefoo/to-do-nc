# Brief: Pull request workflow for every up-merge

Repo: `~/Sources/to-do-nc`
Current branch: `feature/pr-workflow` (from `dev` at `913f8ca`).
Do not merge, tag, release, or push branches in this run.

## Goal

Every up-merge must go through a pull request.

- `feature/*` or `bug/*` → `dev`: Hermes/OpenCode may create the PR, review it and merge
  it directly after checks.
- `dev` → `main`: create the PR, but **do not merge** until the user explicitly approves.
  No release/tag either, per the standing rule.

Update `docs/GITFLOW.md` and add `.github/pull_request_template.md`.

## Required PR content

Every PR body must contain a concise bullet list of all new/changed features and fixed
bugs in that branch:

```markdown
## Features
- [FEAT-...] Short title — link to user story if available

## Fixed bugs
- [BUG-...] Short title — link to bug report if available

## Identifiers
- FEAT-... / BUG-... / GitHub issue #... / commit SHA
```

If a user story or bug report exists, link it. If not, use a stable unique identifier
(`FEAT-...`, `BUG-...`, GitHub issue number, or commit SHA); never leave a change without
an identifier. The same identifiers belong in the merge commit message.

## Merge commit convention

Use a real merge commit, not squash/rebase, and include the PR number and identifiers:

```text
Merge PR #123: <short summary> [FEAT-...] [BUG-...]
```

If multiple identifiers are present, include all of them.

## Documentation changes

In `docs/GITFLOW.md`:
- Add a prominent “Pull requests” section with the two rules above.
- State that every up-merge is a PR, never a direct push/merge.
- State that feature/bug → dev PRs may be self-reviewed and merged by Hermes after tests.
- State that dev → main PRs require explicit user approval before merge; do not create a
  release, tag, or upload without that approval.
- Document the PR body bullet-list/identifier requirement and merge-commit convention.
- Include a short example PR body and merge commit.

Add `.github/pull_request_template.md` with sections:
- Summary
- Features (bullet list, each with identifier/link)
- Fixed bugs (bullet list, each with identifier/link)
- Verification (tests/build commands and results)
- Up-merge type (`feature/bug → dev` or `dev → main`)
- Approval gate (only for dev → main; explicit user approval required)

Keep the template practical and short. Do not change application code, tests, versioning,
branches, or GitHub settings.

## Acceptance

```bash
cd ~/Sources/to-do-nc
git diff --check
git status --short
```

Commit once on `feature/pr-workflow`:
`Require pull requests for up-merges`
with trailer:

```
Co-authored-by: OpenCode <noreply@opencode.ai>
```

Do not push, tag, release, or merge.
