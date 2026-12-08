#!/usr/bin/env node
// Check that the SDK lines a pull request changes are covered by tests.
//
// The per-module Kover floor (85%) averages over a whole module, so a PR can
// add an untested branch and still pass it: reviewers found 10 such cases in
// #242–#266, the #266 attribution fallback among them. This reads the same
// Kover XML reports and fails when the changed executable lines in
// `platform-*/src/main` are under the minimum. The sample app is exempt.
//
// A changed line counts when its module's report lists it as executable, and
// is covered when any of its instructions ran. Comments, blank lines and
// declarations without code are not in the report, so they never count.
//
// Exits 0 when covered enough or nothing executable changed, 1 when under the
// minimum, 2 on bad usage or a missing report.
//
// Usage:
//   check-diff-coverage.mjs --base <ref> [--head <ref>] [--min <percent>] [--repo <dir>]
//
// Lines are taken from `base...head`, the same range the PR shows, so run
// `./gradlew koverXmlReport` on head first. `--repo` lets the tests point at
// a disposable history.

import { existsSync, readFileSync } from "node:fs";
import { execFileSync } from "node:child_process";
import { join } from "node:path";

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

function changedLines(repo, base, head) {
  const diff = git(repo, [
    "-c", "core.quotePath=false",
    "diff", "--unified=0", "--no-color", "--no-ext-diff",
    "--src-prefix=a/", "--dst-prefix=b/", `${base}...${head}`, "--",
    ":(glob)platform-*/src/main/**/*.kt", ":(glob)platform-*/src/main/**/*.java",
  ]);
  const files = new Map();
  let lines = null;
  let inHeader = false;
  for (const row of diff.split("\n")) {
    if (row.startsWith("diff --git ")) {
      inHeader = true;
      lines = null;
    } else if (inHeader && row.startsWith("+++ b/")) {
      lines = [];
      files.set(row.slice("+++ b/".length), lines);
    }
    const hunk = row.match(/^@@ -\S+ \+(\d+)(?:,(\d+))? @@/);
    if (!hunk) continue;
    inHeader = false;
    if (!lines) continue;
    const start = Number(hunk[1]);
    const count = hunk[2] === undefined ? 1 : Number(hunk[2]);
    for (let n = start; n < start + count; n++) lines.push(n);
  }
  return files;
}

// Kover writes JaCoCo XML: <package name="a/b"><sourcefile name="C.kt"><line nr= mi= ci= .../>.
function readReport(file) {
  const lines = new Map();
  const xml = readFileSync(file, "utf8");
  for (const [, pkg, body] of xml.matchAll(/<package name="([^"]*)">([\s\S]*?)<\/package>/g)) {
    for (const [, name, source] of body.matchAll(/<sourcefile name="([^"]*)">([\s\S]*?)<\/sourcefile>/g)) {
      const covered = new Map();
      for (const [, nr, ci] of source.matchAll(/<line nr="(\d+)" mi="\d+" ci="(\d+)"/g)) {
        covered.set(Number(nr), Number(ci) > 0);
      }
      lines.set(pkg ? `${pkg}/${name}` : name, covered);
    }
  }
  return lines;
}

function withoutComments(source, isNesting) {
  let code = "";
  let depth = 0;
  for (let i = 0; i < source.length; i++) {
    if ((depth === 0 || isNesting) && source.startsWith("/*", i)) {
      depth++;
      i++;
    } else if (depth > 0 && source.startsWith("*/", i)) {
      depth--;
      i++;
    } else if (depth === 0 && source.startsWith("//", i)) {
      const end = source.indexOf("\n", i);
      if (end === -1) break;
      i = end - 1;
    } else if (depth === 0 || source[i] === "\n") {
      code += source[i];
    }
  }
  return code;
}

// The report keys files by their Kotlin package, which need not match the directory.
function reportKey(repo, head, path) {
  const source = withoutComments(git(repo, ["show", `${head}:${path}`]), path.endsWith(".kt"));
  const pkg = source.match(/^\s*package\s+([\w.`]+)/m)?.[1].replaceAll("`", "") ?? "";
  const name = path.slice(path.lastIndexOf("/") + 1);
  return pkg ? `${pkg.replaceAll(".", "/")}/${name}` : name;
}

const args = parseArgs(process.argv.slice(2));
const repo = args.repo ?? ".";
const head = args.head ?? "HEAD";
const min = Number(args.min ?? 85);
if (!args.base || !(min >= 0 && min <= 100)) {
  console.error("Usage: check-diff-coverage.mjs --base <ref> [--head <ref>] [--min <percent>] [--repo <dir>]");
  process.exit(2);
}

const reports = new Map();
const uncovered = [];
let total = 0;
for (const [path, lines] of changedLines(repo, args.base, head)) {
  const module = path.slice(0, path.indexOf("/"));
  const reportFile = join(repo, module, "build/reports/kover/report.xml");
  if (!reports.has(module)) {
    if (!existsSync(reportFile)) {
      console.error(`No Kover report at ${reportFile}. Run ./gradlew koverXmlReport first.`);
      process.exit(2);
    }
    reports.set(module, readReport(reportFile));
  }
  const coverage = reports.get(module).get(reportKey(repo, head, path));
  for (const line of lines) {
    if (!coverage?.has(line)) continue;
    total++;
    if (!coverage.get(line)) uncovered.push(`${path}:${line}`);
  }
}

if (total === 0) {
  console.log("Diff coverage: no executable lines changed in platform-*/src/main.");
  process.exit(0);
}
const covered = total - uncovered.length;
const percent = ((covered / total) * 100).toFixed(1);
console.log(`Diff coverage: ${covered}/${total} changed lines covered (${percent}%), minimum ${min}%.`);
if (uncovered.length > 0) console.log(`Not covered:\n${uncovered.map((line) => `  ${line}`).join("\n")}`);
if (covered * 100 < min * total) {
  console.error(`Diff coverage ${percent}% is under ${min}%. Add tests for the lines above.`);
  process.exit(1);
}
