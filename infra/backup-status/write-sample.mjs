#!/usr/bin/env node
// Writes the sample backup status (sample.json, format 1) for the backup status page of the development stack
// (requirement 083, requirement 223). Every time of the sample is shifted so that `updatedAt` is three minutes ago;
// fixed times would turn red after half an hour ("The backup service does not report").
//
//   node infra/backup-status/write-sample.mjs [target file]
//
// Default target: frontend/e2e/runtime/backup-status.json, which the backend of the Docker stack reads
// (infra/docker-compose.yml). For ./gradlew bootRun start with
// APP_BACKUP_STATUS_FILE=../frontend/e2e/runtime/backup-status.json. No dependencies.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const INSTANT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z$/;

/** Shifts every ISO instant in `value` by `offsetMs`; other values stay as they are. */
export function shift(value, offsetMs) {
  if (typeof value === 'string' && INSTANT.test(value)) {
    return new Date(Date.parse(value) + offsetMs).toISOString().replace('.000Z', 'Z');
  }
  if (Array.isArray(value)) {
    return value.map((item) => shift(item, offsetMs));
  }
  if (value && typeof value === 'object') {
    return Object.fromEntries(Object.entries(value).map(([key, item]) => [key, shift(item, offsetMs)]));
  }
  return value;
}

/** The sample with `updatedAt` three minutes before `now`. */
export function freshSample(sample, now = Date.now()) {
  return shift(sample, now - 3 * 60_000 - Date.parse(sample.updatedAt));
}

if (import.meta.url === pathToFileURL(process.argv[1] ?? '').href) {
  const target = resolve(process.argv[2] ?? resolve(here, '../../frontend/e2e/runtime/backup-status.json'));
  const sample = JSON.parse(readFileSync(resolve(here, 'sample.json'), 'utf8'));
  mkdirSync(dirname(target), { recursive: true });
  writeFileSync(target, JSON.stringify(freshSample(sample), null, 2) + '\n');
  console.log(`Backup status written to ${target}`);
}
