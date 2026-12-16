import type { TextKey } from './i18n';

/**
 * What the app tells about the backups of a local installation (requirement 207, decision 587). A backup on quit can
 * fail when nobody looks any more, so its failure is stored and shown at the next start.
 */

/** Why a backup did not work; `interrupted`: the app was ended while it was running, e.g. by shutting down. */
export type BackupFailureReason =
  'folder' | 'space' | 'permission' | 'password' | 'interrupted' | 'other';

export interface BackupFailure {
  readonly at: string;
  readonly reason: BackupFailureReason;
}

/** The backups of an installation (decision 294): the folder and the key of the backup password, encrypted. */
export interface BackupSettings {
  readonly folder: string;
  readonly key: string;
  /** The last backup that worked. */
  readonly lastAt?: string;
  /** The last backup if it did not work; gone after the next one that did. */
  readonly failure?: BackupFailure;
}

const HOUR = 60 * 60 * 1000;
const REASONS: Readonly<Record<string, BackupFailureReason>> = {
  ENOSPC: 'space',
  EDQUOT: 'space',
  EFBIG: 'space',
  EACCES: 'permission',
  EPERM: 'permission',
  EROFS: 'permission',
  ENOENT: 'folder',
  ENOTDIR: 'folder',
  ENODEV: 'folder',
  ENXIO: 'folder',
  EIO: 'folder',
};

/** The stored password of the backups cannot be read, e.g. after the settings moved to another computer. */
export class BackupKeyError extends Error {}

/** The folder of the backups is not there, e.g. because the USB drive is missing. */
export class BackupFolderError extends Error {}

export function failureReason(error: unknown): BackupFailureReason {
  if (error instanceof BackupKeyError) {
    return 'password';
  }
  if (error instanceof BackupFolderError) {
    return 'folder';
  }
  const code = (error as NodeJS.ErrnoException | undefined)?.code;
  return (typeof code === 'string' && REASONS[code]) || 'other';
}

export const REASON_TEXTS: Readonly<Record<BackupFailureReason, TextKey>> = {
  folder: 'backupReasonFolder',
  space: 'backupReasonSpace',
  permission: 'backupReasonPermission',
  password: 'backupReasonPassword',
  interrupted: 'backupReasonInterrupted',
  other: 'backupReasonOther',
};

/** On quit a backup is due at most once a day, but always again after one that did not work. */
export function backupDue(backup: BackupSettings, now: number): boolean {
  return !!backup.failure || !backup.lastAt || now - Date.parse(backup.lastAt) >= 20 * HOUR;
}

export type BackupWarning =
  | { readonly kind: 'none' | 'missing' | 'never' | 'old' }
  | { readonly kind: 'failed'; readonly failure: BackupFailure };

/** What to warn about at start; undefined while everything is fine. */
export function backupWarning(
  backup: BackupSettings | undefined,
  folderExists: boolean,
  now: number,
): BackupWarning | undefined {
  if (!backup) {
    return { kind: 'none' };
  }
  if (!folderExists) {
    return { kind: 'missing' };
  }
  if (backup.failure) {
    return { kind: 'failed', failure: backup.failure };
  }
  if (!backup.lastAt) {
    return { kind: 'never' };
  }
  return now - Date.parse(backup.lastAt) > 7 * 24 * HOUR ? { kind: 'old' } : undefined;
}
