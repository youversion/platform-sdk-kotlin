#!/usr/bin/env node
// Check a pull request title the way the squash merge will use it.
//
// The squash merge turns the PR title into the commit subject on main, and
// that subject is what the release analyzer reads. Commitlint only checks the
// branch's commits, so a bad title slipped through twice: #259 ("Merge videos
// and notes features to main") would have shipped 3.0.1 instead of 3.1.0, and
// #248 would have shipped the video API as `chore(sample)`.
//
// Fails (exit 1) when:
//   1. the title is not a conventional commit under commitlint.config.js;
//   2. the title is `chore`, `docs` or `ci` without `!` while the PR changes
//      SDK code (`platform-*/src/main`) or a public API dump (`*.api`);
//   3. the squash commit (the title over the branch's commit messages) releases
//      less than the branch's commits, so squashing would drop a bump. A
//      commit reverted on the branch counts for nothing, as in the release.
//
// Usage:
//   check-pr-title.mjs --title <title> --base <ref> --head <ref> [--repo <dir>]
//
// `--base` is the target branch; commits and files are taken from
// `base...head`, the same range the PR shows. `--repo` lets the tests point
// at a disposable history.

import { readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { dirname, resolve } from "node:path";
import load from "@commitlint/load";
import lint from "@commitlint/lint";
import { analyzeCommits } from "@semantic-release/commit-analyzer";

const REPO_ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const RANK = { null: 0, patch: 1, minor: 2, major: 3 };
const NON_RELEASE_TYPES = new Set(["chore", "docs", "ci"]);
const SDK_PATH = /^platform-[^/]+\/src\/main\/|\.api$/;

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i += 2) {
    out[argv[i]?.replace(/^--/, "")] = argv[i + 1];
  }
  return out;
}

function git(repo, args) {
  return execFileSync("git", args, { cwd: repo, encoding: "utf8", maxBuffer: 64 * 1024 * 1024 });
}

function analyzerConfig() {
  const { plugins } = JSON.parse(readFileSync(resolve(REPO_ROOT, ".releaserc.json"), "utf8"));
  const entry = plugins.find((p) => (Array.isArray(p) ? p[0] : p) === "@semantic-release/commit-analyzer");
  return Array.isArray(entry) ? entry[1] : {};
}

function reapplyAsRevert(message) {
  const [header, ...body] = message.split("\n");
  const chain = header.match(/^(?:(?:Revert|Reapply) ")+/)?.[0] ?? "";
  const reapplyCount = chain.split('Reapply "').length - 1;
  if (reapplyCount === 0) {
    return message;
  }
  const rewrittenHeader =
    chain.replaceAll('Reapply "', 'Revert "Revert "') + header.slice(chain.length).trimEnd() + '"'.repeat(reapplyCount);
  return [rewrittenHeader, ...body].join("\n");
}

const quiet = { log() {}, info() {}, warn() {}, error() {}, success() {} };
const releaseType = (commits) =>
  analyzeCommits(analyzerConfig(), {
    commits,
    logger: quiet,
    cwd: REPO_ROOT,
  });

async function main() {
  const { title, base, head, repo: repoArg } = parseArgs(process.argv.slice(2));
  if (!title || !base || !head) {
    console.error("Usage: check-pr-title.mjs --title <title> --base <ref> --head <ref> [--repo <dir>]");
    process.exit(2);
  }
  const repo = repoArg ? resolve(repoArg) : REPO_ROOT;
  const errors = [];

  const config = await load({}, { cwd: REPO_ROOT });
  // defaultIgnores would wave through `Merge branch 'main'` and bare versions, which then land as subjects on main.
  const report = await lint(title, config.rules, {
    parserOpts: config.parserPreset?.parserOpts,
    defaultIgnores: false,
  });
  if (!report.valid) {
    errors.push(
      `The title is not a conventional commit:\n${report.errors.map((e) => `  - ${e.message}`).join("\n")}`
    );
  }

  const titleType = title.match(/^(\w+)/)?.[1];
  const sdkFiles = git(repo, ["diff", "--no-renames", "--name-only", "-z", `${base}...${head}`])
    .split("\0")
    .filter((path) => SDK_PATH.test(path));
  const titleRelease = await releaseType([{ hash: "title", message: title }]);
  if (NON_RELEASE_TYPES.has(titleType) && titleRelease !== "major" && sdkFiles.length > 0) {
    errors.push(
      `\`${titleType}\` titles are for changes outside the SDK, but this PR changes SDK code or an API dump:\n` +
        sdkFiles.slice(0, 10).map((path) => `  - ${path}`).join("\n")
    );
  }

  const commits = git(repo, ["log", "-z", "--format=%H%n%B", `${base}..${head}`])
    .split("\0")
    .filter(Boolean)
    .map((entry) => {
      const hashEnd = entry.indexOf("\n");
      return { hash: entry.slice(0, hashEnd), message: reapplyAsRevert(entry.slice(hashEnd + 1).trim()) };
    });
  const squashMessage = [title, ...commits.map(({ message }) => message)].join("\n\n");
  const [squashRelease, commitsRelease] = [
    await releaseType([{ hash: "squash", message: squashMessage }]),
    await releaseType(commits),
  ];
  if (RANK[squashRelease] < RANK[commitsRelease]) {
    errors.push(
      `The title releases ${squashRelease ?? "nothing"}, but the branch's commits release a ${commitsRelease}. ` +
        `The squash commit's subject is the title, so retitle it with a type that releases a ${commitsRelease}` +
        (commitsRelease === "major" ? " (`feat!:` or `fix!:`)." : ".")
    );
  }

  if (errors.length > 0) {
    console.error(`PR title: ${title}\n\n${errors.join("\n\n")}`);
    process.exit(1);
  }
  console.log(`PR title OK (${squashRelease ?? "no"} release): ${title}`);
}

main().catch((err) => {
  console.error(err?.stack || String(err));
  process.exit(1);
});
