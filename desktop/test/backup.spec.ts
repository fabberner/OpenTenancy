import {
  chmodSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  utimesSync,
  writeFileSync,
  readdirSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { describe, expect, it } from 'vitest';

import {
  backupKey,
  backupName,
  checkPassword,
  listBackups,
  prune,
  readBackup,
  writeBackup,
} from '../src/local/backup';

const temp = () => mkdtempSync(join(tmpdir(), 'ot-backup-'));
const secrets = { ownerPassword: 'owner', appPassword: 'app', rememberMeKey: 'remember' };

function dataFolder(): string {
  const data = temp();
  mkdirSync(join(data, 'database', 'base'), { recursive: true });
  mkdirSync(join(data, 'documents', '1'), { recursive: true });
  mkdirSync(join(data, 'logs'));
  writeFileSync(join(data, 'database', 'PG_VERSION'), '18\n');
  writeFileSync(join(data, 'database', 'base', 'table'), Buffer.alloc(200_000, 7));
  writeFileSync(join(data, 'documents', '1', 'contract'), 'Mietvertrag Lindenhof');
  writeFileSync(join(data, 'logs', 'backend.log'), 'not in the backup');
  return data;
}

describe('backups (decision 294)', () => {
  it('write the database and documents encrypted and restore them with the password alone', async () => {
    const data = dataFolder();
    const folder = temp();
    const file = await writeBackup(data, folder, secrets, backupKey('backup password'));

    const content = readFileSync(file);
    expect(content.subarray(0, 9).toString()).toBe('PMBACKUP1');
    expect(content.includes(Buffer.from('Mietvertrag'))).toBe(false);
    expect(content.includes(Buffer.from('rememberMeKey'))).toBe(false);

    const target = join(temp(), 'restored');
    await expect(readBackup(file, 'backup password', target)).resolves.toEqual(secrets);
    expect(readFileSync(join(target, 'documents', '1', 'contract'), 'utf8')).toBe(
      'Mietvertrag Lindenhof',
    );
    expect(readFileSync(join(target, 'database', 'base', 'table'))).toEqual(
      Buffer.alloc(200_000, 7),
    );
    expect(readdirSync(target).sort()).toEqual(['database', 'documents']);
  });

  it('refuse a wrong password and other files', async () => {
    const file = await writeBackup(dataFolder(), temp(), secrets, backupKey('right'));
    expect(await checkPassword(file, 'right')).toBe(true);
    expect(await checkPassword(file, 'wrong')).toBe(false);
    await expect(readBackup(file, 'wrong', join(temp(), 'x'))).rejects.toThrow();

    const other = join(temp(), 'other.otbackup');
    writeFileSync(other, 'something else entirely, long enough to read a header');
    await expect(readBackup(other, 'right', join(temp(), 'y'))).rejects.toThrow('Not a backup');
  });

  it('unpack nothing from a damaged file (finding 5.6)', async () => {
    const file = await writeBackup(dataFolder(), temp(), secrets, backupKey('right'));
    const content = readFileSync(file);
    // One flipped byte near the end of the encrypted part: only the tag check notices it.
    content[content.length - 40] ^= 0xff;
    writeFileSync(file, content);
    const parent = temp();
    const target = join(parent, 'restored');

    await expect(readBackup(file, 'right', target)).rejects.toThrow();
    expect(readdirSync(target)).toEqual([]);
    expect(readdirSync(parent)).toEqual(['restored']);
  });

  // Windows has no file mode that forbids reading.
  it.skipIf(process.platform === 'win32')(
    'leave nothing unfinished behind when they fail',
    async () => {
      const data = dataFolder();
      chmodSync(join(data, 'documents', '1', 'contract'), 0o000);
      const folder = temp();

      await expect(
        writeBackup(data, folder, secrets, backupKey('backup password')),
      ).rejects.toThrow(/Backup failed/);
      expect(readdirSync(folder)).toEqual([]);
    },
  );

  it('keep the newest 30 and are named by their time', () => {
    const folder = temp();
    for (let day = 1; day <= 33; day++) {
      const name = backupName(new Date(2026, 10, day, 18, 30, 0));
      writeFileSync(join(folder, name), '');
      utimesSync(join(folder, name), new Date(2026, 10, day), new Date(2026, 10, day));
    }
    writeFileSync(join(folder, 'notes.txt'), '');
    prune(folder);
    const kept = listBackups(folder);
    expect(kept).toHaveLength(30);
    expect(kept[0].name).toBe('opentenancy-2026-12-03-183000.otbackup');
    expect(kept.at(-1)?.name).toBe('opentenancy-2026-11-04-183000.otbackup');
    expect(readdirSync(folder)).toContain('notes.txt');
  });
});
