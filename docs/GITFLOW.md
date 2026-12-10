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

After the bundled work is complete and verified, integrate it into `dev`:

```bash
git switch dev
git pull --ff-only
git merge --no-ff feature/my-theme
# or: git merge --no-ff bug/my-theme
```

Only the orchestrator pushes branches. Do not push directly from feature/bug work unless directed by the orchestrator.

## Bundled work and counters

Group related feature and bug work into one feature/bug branch and build/test once for the bundle, not after each individual item. Increment `featureCount` for a feature bundle and `bugCount` for a bug bundle in `gradle/version.properties` on that feature/bug branch. When the bundle is merged, update the corresponding counts on `dev` so its counters reflect the integrated work. `featureCount` is 0–9 and `bugCount` is 0–99; the combined counter resets only as part of an explicitly coordinated version update.

## Version scheme

`gradle/version.properties` stores the numeric `MAJOR.MINOR.PATCH` base version and the feature/bug counters. On `main`, the app version is the base version with no development suffix. On every other branch it is:

```text
MAJOR.MINOR.PATCH+dev+XYZ
```

`XYZ` is `featureCount * 100 + bugCount`, padded to three digits. For example, one feature and one bug produces `1.6.7+dev+101`. The starting state on this branch is **`1.6.7+dev+001`** (feature count 0, bug count 1).

The Android `versionCode` is `major * 1_000_000 + minor * 10_000 + patch * 100 + devCode`, where `devCode` is zero on `main` and the combined counter elsewhere. Use `:app:printVersion` to verify the calculated name and code.

## Release approval gate

Merge `dev` into `main` only after the user's explicit approval. **Never create a GitHub release, tag or upload without the user's explicit approval.** Do not force-push or rewrite either long-lived branch.
