import { describe, expect, it } from 'vitest';

import {
  BackupFolderError,
  BackupKeyError,
  type BackupSettings,
  backupDue,
  backupWarning,
  failureReason,
} from '../src/backup-status';

const NOW = Date.parse('2026-12-14T18:00:00Z');
const ago = (hours: number) => new Date(NOW - hours * 60 * 60 * 1000).toISOString();
const backup = (change: Partial<BackupSettings> = {}): BackupSettings => ({
  folder: '/backups',
  key: 'key',
  ...change,
});
const failure = { at: ago(2), reason: 'space' } as const;

describe('the state of the backups (decision 587)', () => {
  it('warns without a backup, with a missing folder, a failed one and an old one', () => {
    expect(backupWarning(undefined, false, NOW)).toEqual({ kind: 'none' });
    expect(backupWarning(backup({ lastAt: ago(1) }), false, NOW)).toEqual({ kind: 'missing' });
    expect(backupWarning(backup({ lastAt: ago(24), failure }), true, NOW)).toEqual({
      kind: 'failed',
      failure,
    });
    expect(backupWarning(backup({ lastAt: ago(7 * 24 + 1) }), true, NOW)).toEqual({ kind: 'old' });
    expect(backupWarning(backup({ lastAt: ago(7 * 24 - 1) }), true, NOW)).toBeUndefined();
  });

  it('warns when no backup was made since it was set up', () => {
    expect(backupWarning(backup(), true, NOW)).toEqual({ kind: 'never' });
  });

  it('backs up on quit once a day, and always after a failure', () => {
    expect(backupDue(backup(), NOW)).toBe(true);
    expect(backupDue(backup({ lastAt: ago(19) }), NOW)).toBe(false);
    expect(backupDue(backup({ lastAt: ago(20) }), NOW)).toBe(true);
    expect(backupDue(backup({ lastAt: ago(1), failure }), NOW)).toBe(true);
  });

  it('names the reason of a failure', () => {
    const system = (code: string) => Object.assign(new Error(code), { code });
    expect(failureReason(system('ENOSPC'))).toBe('space');
    expect(failureReason(system('EROFS'))).toBe('permission');
    expect(failureReason(system('ENOENT'))).toBe('folder');
    expect(failureReason(system('EPIPE'))).toBe('other');
    expect(failureReason(new BackupFolderError())).toBe('folder');
    expect(failureReason(new BackupKeyError())).toBe('password');
    expect(failureReason('broken')).toBe('other');
  });
});
