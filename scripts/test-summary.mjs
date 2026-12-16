#!/usr/bin/env node
// Totals per test kind for the check "Test report" (ADR-026): reads the JUnit XML files of the downloaded artifacts
// (results/results-<kind>/*.xml) and prints a Markdown table – appended to the job summary in CI. Failed tests are
// listed in detail by the publish action; this table answers "how many of which kind".
//
// Usage: node scripts/test-summary.mjs <results directory>   (no dependencies; regular expressions on JUnit XML)

import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';

const KINDS = [
  ['backend-unit', 'Backend unit'],
  ['backend-integration', 'Backend integration'],
  ['frontend-unit', 'Frontend unit'],
  ['e2e', 'End-to-end'],
];

/** Counts of one JUnit XML file: test cases, failures (incl. errors), skipped, and flaky (passed on retry). */
export function count(xml) {
  const cases = xml.match(/<testcase\b[^>]*?(\/>|>[\s\S]*?<\/testcase>)/g) ?? [];
  let failed = 0;
  let skipped = 0;
  let flaky = 0;
  for (const c of cases) {
    if (/<(failure|error)\b/.test(c)) {
      failed++;
    } else if (/<skipped\b/.test(c)) {
      skipped++;
    } else if (/<(flakyFailure|flakyError|rerunFailure)\b/.test(c)) {
      flaky++;
    }
  }
  return { tests: cases.length, failed, skipped, flaky };
}

function files(dir) {
  if (!existsSync(dir)) {
    return [];
  }
  return readdirSync(dir).flatMap((name) => {
    const path = join(dir, name);
    return statSync(path).isDirectory() ? files(path) : name.endsWith('.xml') ? [path] : [];
  });
}

export function summary(resultsDir) {
  const dirs = existsSync(resultsDir) ? readdirSync(resultsDir) : [];
  const rows = KINDS.map(([kind, label]) => {
    const matching = dirs.filter((d) => d === `results-${kind}` || d.startsWith(`results-${kind}-`));
    const xmls = matching.flatMap((d) => files(join(resultsDir, d)));
    if (xmls.length === 0) {
      return `| ${label} | – | – | – | – | ⚠️ no results |`;
    }
    const total = xmls
      .map((f) => count(readFileSync(f, 'utf8')))
      .reduce(
        (a, b) => ({
          tests: a.tests + b.tests,
          failed: a.failed + b.failed,
          skipped: a.skipped + b.skipped,
          flaky: a.flaky + b.flaky,
        }),
        { tests: 0, failed: 0, skipped: 0, flaky: 0 },
      );
    const status = total.failed > 0 ? '❌' : '✅';
    return `| ${label} | ${total.tests} | ${total.failed} | ${total.skipped} | ${total.flaky} | ${status} |`;
  });
  return [
    '### Tests per kind',
    '',
    '| Kind | Tests | Failed | Skipped | Flaky | |',
    '| --- | ---: | ---: | ---: | ---: | --- |',
    ...rows,
    '',
  ].join('\n');
}

if (process.argv[1] && import.meta.url.endsWith(process.argv[1].split('/').pop())) {
  console.log(summary(process.argv[2] ?? 'results'));
}
