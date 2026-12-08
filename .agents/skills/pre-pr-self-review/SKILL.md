---
name: pre-pr-self-review
description: "Reviews your own change in platform-sdk-kotlin before you open a pull request or push to one: runs the local checks CI runs, reviews the whole diff against the PR template's must-fix list, checks every KDoc and PR-body claim, fills in Swift parity, and proves each test fails without its change. Use before opening a PR, before every push to an open PR, and after fixing review comments. Not for reviewing someone else's PR."
---

# Pre-PR self-review

Run this before you open a pull request and again before every push to one. A review finds problems in the diff it reads, so the last diff you push must be one that was reviewed. Reviewers on #242–#271 kept finding what this skill checks: claims in the PR body the diff did not support, KDoc that described different behavior, tests that passed with the change removed, and fixes that opened a new hole next to the one they closed.

## 1. Run the local checks

The workflows in the `.github/workflows` directory that run on `pull_request` are the list of checks; CONTRIBUTING.md explains each one and its local command. Read them, then run every Gradle task and script they use to check code, such as tests, detekt, formatting, the public API, module boundaries, coverage, and localization. Each must pass before you push. Skip only the steps CI alone can run, such as BrowserStack builds, commit-message and PR-title linting, and release signoff, and still run the other steps in the same workflow, such as `bash scripts/test-release-scripts.sh` next to the commit lint. Run a workflow that filters on paths only when the PR changes one of those paths.

CI runs the diff-coverage script on its merge commit with `--base HEAD^1`. Locally, run `./gradlew koverXmlReport` first, then `node scripts/check-diff-coverage.mjs --base origin/<base>`, where `<base>` is the branch the PR targets, as in step 3.

When `apiCheck` fails, read its diff before running `apiDump`. A removal or signature change you did not intend is a break.

## 2. Prove every test

For each behavior change and bug fix, undo the change in the source file, keeping the test, run the test, watch it fail, then restore the change and watch it pass. A test that passes with the change undone does not test the change; fix the test.

Undo only the change under test, by editing the source file, and leave the rest of the branch in place. For a new class or function, keep it and change its body back to the old behavior. The test must compile and then fail when it runs; a compile error proves nothing. Do not use `git stash`: the user may keep their own stashes, and popping the wrong one loses work.

Apply the Tests rules in AGENTS.md, including each side of every branch and fallback.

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

- Read every KDoc you added or changed, and every KDoc on a declaration whose behavior you changed. Each must state what the code does now.
- Read every sentence of the PR body. Each claim must match the diff. Remove or fix any claim you cannot point to in the diff.
- Read the matching Swift code in https://github.com/youversion/platform-sdk-swift and fill in the PR template's Swift parity line. When the behavior differs, apply the parity order in AGENTS.md and name the level that wins.
- Fill in every line of the PR template, including Ticket, Design, and Tests.

## 4. Get a second review when your tool can run one

When your tool can start a different model, have it review the same diff on its own against the same must-fix list and AGENTS.md, without your findings or conclusions. When it cannot, say so in the PR's Tests line, so reviewers know one model reviewed the change.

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
