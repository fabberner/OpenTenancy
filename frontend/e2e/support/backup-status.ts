import { mkdirSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

/**
 * The status file of the backup service for E2E tests and help screenshots (requirement 083): the backend started
 * by Playwright reads it (APP_BACKUP_STATUS_FILE), the backup monitor job is off (APP_BACKUP_CRON=-), so no task or
 * email is created. The tests write it with times relative to now.
 */
// In frontend/e2e/runtime (not committed): the backend container of the Docker stack reads the folder too
// (infra/docker-compose.yml mounts it as /run/ot-e2e), so the tests work against both.
const RUNTIME = resolve(__dirname, '..', 'runtime');
export const BACKUP_STATUS_FILE = resolve(RUNTIME, 'backup-status.json');

/** The backend settings for a monitored backup with the job switched off. */
export const BACKUP_STATUS_ENV = {
  APP_BACKUP_STATUS_FILE: BACKUP_STATUS_FILE,
  APP_BACKUP_CRON: '-',
};

/** A healthy installation: last full backup on Sunday night, the restore test on the first Sunday of the month, 62 % of the disk free. */
export function writeBackupStatus(
  change: (status: Record<string, unknown>) => void = () => undefined,
): void {
  const now = Date.now();
  const at = (minutesAgo: number) => new Date(now - minutesAgo * 60_000).toISOString();
  const status: Record<string, unknown> = {
    format: 1,
    updatedAt: at(3),
    target: 's3',
    retentionFull: 4,
    fullBackup: { at: at(3 * 24 * 60), sizeBytes: 52_428_800, durationSeconds: 42, result: 'ok' },
    diffBackup: { at: at(12 * 60), sizeBytes: 1_572_864, durationSeconds: 7, result: 'ok' },
    oldestRestorePoint: at(30 * 24 * 60),
    walArchive: { lastArchivedAt: at(1), lastFailedAt: null },
    repository: { at: at(40), result: 'ok' },
    restoreTest: {
      at: at(10 * 24 * 60),
      result: 'ok',
      checks: ['restore', 'start', 'changelog', 'keycloak', 'rows-property', 'documents'].map(
        (name) => ({
          name,
          result: 'ok',
        }),
      ),
    },
    documents: { at: at(4), lastSuccessAt: at(4), result: 'ok', files: 318 },
    disk: { totalBytes: 107_374_182_400, freeBytes: 66_571_993_088, dataBytes: 73_400_320 },
  };
  change(status);
  mkdirSync(RUNTIME, { recursive: true });
  writeFileSync(BACKUP_STATUS_FILE, JSON.stringify(status, null, 2));
}
