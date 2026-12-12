---
name: pre-pr-self-review
description: "Self-reviews your own platform-sdk-kotlin change before you open a pull request and before every push to one. Not for reviewing someone else's PR."
---

# Pre-PR self-review

A review finds problems in the diff it reads, so the last diff you push must be one that was reviewed.

## 1. Run the local checks

The workflows in the `.github/workflows` directory that run on `pull_request` (not `pull_request_target` or `issue_comment`) are the list of checks; CONTRIBUTING.md explains most of them and their local commands. Read the workflows, then run every Gradle task and script they use to check code, such as tests, detekt, formatting, the public API, module boundaries, coverage, and localization. Each must pass before you push. Skip only the steps CI alone can run, such as commit-message and PR-title linting and release signoff, and still run the other steps in the same workflow, such as `bash scripts/test-release-scripts.sh` next to the commit lint. Run a workflow that filters on paths only when the PR changes one of those paths.

CI runs the diff-coverage script on its merge commit with `--base HEAD^1`. Locally, run `./gradlew koverXmlReport` first, then `node scripts/check-diff-coverage.mjs --base origin/<base>`, where `<base>` is the branch the PR targets, as in step 3.

When `apiCheck` fails, read its diff before running `apiDump`. A removal or signature change you did not intend is a break.

## 2. Prove every test

Follow the Tests section of AGENTS.md, including a test for each side of every branch and fallback. Prove each test: it goes red with the change undone and green with it restored. A test that stays green with the change undone does not test the change; fix the test.

Undo only the change under test, by editing the source file, and leave the rest of the branch in place. For a new class or function, keep it and change its body back to the old behavior. The test must compile and then fail when it runs; a compile error proves nothing. Do not use `git stash`: the user may keep their own stashes, and popping the wrong one loses work.

### Test what a narrowing lets through

Every narrowed pattern, exclusion, or skipped case comes with a test that puts the excluded thing somewhere that must still be checked. A narrowing is any change that makes code ignore or accept more than before: a tighter regex, a skipped directory, an ignored string type, an allowed name.

On PR #271, three of Greptile's five findings came from fixes like this. Each fix had a test for the case it targeted and none for what it newly let through:

- Narrowing the `compose` match to stop prose like "Jetpack Compose" from failing also let `androidx.activity:activity-compose` through.
- Skipping every `"""` string to ignore pom descriptions also hid dependency coordinates written in `"""`.
- Skipping test-named directories at every depth to skip test source sets also hid a production package named `testing/`.

The missing test in each case puts the excluded thing where it must still be caught: `activity-compose` in a `platform-core` dependency, a coordinate inside `"""`, and a production file under `src/main/.../testing/`.

## 3. Review the whole diff

Read the whole diff against the branch the PR targets, including uncommitted and untracked files, not only the files you remember changing. That base is `main`, an epic branch (see CONTRIBUTING.md), or the PR below yours in a stack; for an open PR, `gh pr view --json baseRefName` names it.

```bash
git fetch origin <base>
git diff origin/<base>...HEAD
git diff HEAD
git status --short --untracked-files=all
```

Read every untracked file that `git status` lists with `??`.

Check it against every must-fix item in `.github/pull_request_template.md` and against AGENTS.md. Then:

- For every `remember`, `derivedStateOf`, `LaunchedEffect`, and computed local value the diff adds to a composable, ask whether it is business logic as `.claude/rules/compose-and-viewmodels.md` defines it. Move business logic into the ViewModel's `State`, or into a `platform-core` repository for a reusable component, before you open the PR. A count such as `state.selectedVerses.size` passed to a child composable is business logic even when detekt's baseline hides it.
- For every sign-in, permission, or session check the diff adds or calls in a composable, including one it reuses from code nearby, move the decision into the ViewModel as a `State` property and have the ViewModel ignore actions the state does not allow.
- For every suspend function the diff adds or changes that blocks or does heavy work, check that it switches to an injected `CoroutineDispatcher`, and that no caller wraps a suspend call in `withContext`.
- For every ViewModel the diff touches, check that it holds no `Context`, `Resources` or `android.util.Log`, even through a field or parameter type that Konsist's import check does not see.
- For every value the user enters or chooses that the diff adds, such as a selection, a draft, or a scroll target they picked, check that it survives process death through `SavedStateHandle` or `rememberSaveable`. Check it by backgrounding the app, killing its process with `adb shell am kill <package>`, and reopening it from Recents, or with a test that restores the ViewModel from a `SavedStateHandle`. "Don't keep activities" is not enough, because the process and its singletons survive it. Say in the PR's Tests line how you checked it.
- For every `State` property and composable parameter the diff adds, check that it is a `val` of a read-only type, and that a class passed to a composable is stable or `@Immutable`.
- Every new public type is a plain class with hand-written `equals`, `hashCode`, and `toString`, never a data class, as the Kotlin section of AGENTS.md says. `bash scripts/check-no-public-data-classes.sh` catches the ones that reach the API dumps.
- Read every KDoc you added or changed, and every KDoc on a declaration whose behavior you changed. Each must state what the code does now.
- Read every sentence of the PR body. Each claim must match the diff. Remove or fix any claim you cannot point to in the diff.
- Read the matching Swift code in https://github.com/youversion/platform-sdk-swift and fill in the PR template's Swift parity line. When the behavior differs, apply the parity order in AGENTS.md and name the level that wins.

## 4. Get a second-model review when your tool can run one

When your tool can start a second model, have it review the same diff on its own against the same must-fix list and AGENTS.md, without your findings or conclusions. When it cannot, say so in the PR's Tests line, so reviewers know only one model reviewed the change.

## 5. Check each finding before you fix it

Check every finding, from you, a second model, Greptile, or a person, against the code, diff, and text before you change anything:

- Confirm a behavior finding by reproducing it with a test that fails. Fix it so that test passes.
- Confirm a KDoc, PR-body, or docs finding by pointing to the code, diff, or text that contradicts it. Fix it by correcting the text.
- Drop a finding when the code, diff, or text shows it is mistaken, or when you cannot confirm it either way, and say why.

## 6. Re-review every edit made after a review

Any edit made after a review, including a fix for a review finding, is reviewed again before it is pushed. The re-review:

- uses the same reviewers as the round before it, including the second model when one was used;
- covers the new edits and the code they touch, not the whole PR again;
- applies step 2 to each edit, so a narrowing gets its test before the round counts;
- repeats until a round makes no edits.

Run the local checks again after the last round. Push only the diff the last round reviewed.
