import { spawn } from 'node:child_process';
import { createCipheriv, createDecipheriv, randomBytes, scryptSync } from 'node:crypto';
import {
  closeSync,
  createReadStream,
  createWriteStream,
  existsSync,
  mkdirSync,
  openSync,
  readSync,
  readdirSync,
  renameSync,
  rmSync,
  statSync,
} from 'node:fs';
import { join } from 'node:path';
import { Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';

import type { LocalSecrets } from './secrets';
import { tarCommand } from './tar';

/**
 * Backups of the local app (requirement 100, decision 294): after the database stopped cleanly, the database
 * folder, the documents and the secrets go into one file in the backup folder, encrypted with the backup password
 * (AES-256-GCM, key from scrypt). The file can be restored on another computer with the password alone.
 *
 * File: "PMBACKUP1" | salt (16) | iv (12) | encrypted (4-byte length | secrets JSON | tar.gz) | tag (16).
 */
const MAGIC = Buffer.from('PMBACKUP1');
const SALT = 16;
const IV = 12;
const TAG = 16;
export const KEEP = 30;
export const EXTENSION = '.otbackup';

/** The key of a backup password; the salt is stored in every file, so the password alone opens it. */
export function backupKey(
  password: string,
  salt: Buffer = randomBytes(SALT),
): { key: Buffer; salt: Buffer } {
  return {
    key: scryptSync(password, salt, 32, { N: 2 ** 15, r: 8, p: 1, maxmem: 64 * 1024 * 1024 }),
    salt,
  };
}

/** File names of backups. */
const PREFIX = 'opentenancy-';

export function backupName(at: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `opentenancy-${at.getFullYear()}-${pad(at.getMonth() + 1)}-${pad(at.getDate())}-${pad(
    at.getHours(),
  )}${pad(at.getMinutes())}${pad(at.getSeconds())}${EXTENSION}`;
}

/** The backups of a folder, newest first. */
export function listBackups(folder: string): { name: string; size: number; at: Date }[] {
  if (!existsSync(folder)) {
    return [];
  }
  return readdirSync(folder)
    .filter((name) => name.startsWith(PREFIX) && name.endsWith(EXTENSION))
    .map((name) => {
      const stat = statSync(join(folder, name));
      return { name, size: stat.size, at: stat.mtime };
    })
    .sort((a, b) => b.at.getTime() - a.at.getTime());
}

/** Keeps the newest {@link KEEP} backups. */
export function prune(folder: string, keep = KEEP): void {
  for (const old of listBackups(folder).slice(keep)) {
    rmSync(join(folder, old.name), { force: true });
  }
}

/** Writes a backup of `dataDir` (database, documents) with the secrets into `folder`; returns the file. */
export async function writeBackup(
  dataDir: string,
  folder: string,
  secrets: LocalSecrets,
  key: { key: Buffer; salt: Buffer },
  at = new Date(),
): Promise<string> {
  mkdirSync(folder, { recursive: true });
  const file = join(folder, backupName(at));
  const partial = `${file}.partial`;
  const iv = randomBytes(IV);
  const cipher = createCipheriv('aes-256-gcm', key.key, iv);
  const out = createWriteStream(partial, { mode: 0o600 });
  out.write(Buffer.concat([MAGIC, key.salt, iv]));
  const header = Buffer.from(JSON.stringify(secrets));
  const length = Buffer.alloc(4);
  length.writeUInt32BE(header.length);
  const parts = ['database', 'documents'].filter((name) => existsSync(join(dataDir, name)));
  const tar = spawn(tarCommand(), ['-czf', '-', '-C', dataDir, ...parts], {
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  let errors = '';
  tar.stderr.on('data', (chunk: Buffer) => (errors += chunk.toString()));
  const exited = new Promise<number>((resolve) => {
    tar.on('close', (code) => resolve(code ?? 1));
    // Without a listener a missing tar would end the app.
    tar.on('error', (error) => {
      errors += error.message;
      resolve(1);
    });
  });
  cipher.write(Buffer.concat([length, header]));
  try {
    await pipeline(tar.stdout, cipher, out, { end: false });
    if ((await exited) !== 0) {
      throw new Error(`Backup failed: ${errors.slice(0, 300)}`);
    }
    await new Promise<void>((resolve, reject) =>
      out.end(cipher.getAuthTag(), () => resolve()).on('error', reject),
    );
    renameSync(partial, file);
  } catch (error) {
    // E.g. a full disk or an unplugged drive: nothing unfinished stays behind, as far as the folder still answers.
    out.destroy();
    try {
      rmSync(partial, { force: true });
    } catch {
      // The reason of the failure is the one to report.
    }
    throw error;
  }
  return file;
}

/** Reads salt and checks the format; throws for other files. */
function readHeader(file: string): { salt: Buffer; iv: Buffer; size: number } {
  const fd = openSync(file, 'r');
  try {
    const head = Buffer.alloc(MAGIC.length + SALT + IV);
    readSync(fd, head, 0, head.length, 0);
    if (!head.subarray(0, MAGIC.length).equals(MAGIC)) {
      throw new Error('Not a backup of the app');
    }
    return {
      salt: head.subarray(MAGIC.length, MAGIC.length + SALT),
      iv: head.subarray(MAGIC.length + SALT),
      size: statSync(file).size,
    };
  } finally {
    closeSync(fd);
  }
}

function readTag(file: string, size: number): Buffer {
  const fd = openSync(file, 'r');
  try {
    const tag = Buffer.alloc(TAG);
    readSync(fd, tag, 0, TAG, size - TAG);
    return tag;
  } finally {
    closeSync(fd);
  }
}

/**
 * Restores a backup into `target` (a new, empty folder) and returns its secrets. A wrong password or a damaged file
 * throws before anything is unpacked: the content is decrypted into a file next to `target` first and unpacked only
 * after the GCM tag has been checked (finding 5.6 of the open-source audit); the decrypted file is removed again.
 */
export async function readBackup(
  file: string,
  password: string,
  target: string,
): Promise<LocalSecrets> {
  const { salt, iv, size } = readHeader(file);
  const { key } = backupKey(password, salt);
  const decipher = createDecipheriv('aes-256-gcm', key, iv);
  decipher.setAuthTag(readTag(file, size));
  mkdirSync(target, { recursive: true });
  let header: Buffer | undefined;
  let pending = Buffer.alloc(0);
  const split = new Transform({
    transform(chunk: Buffer, _encoding, callback) {
      if (header) {
        callback(null, chunk);
        return;
      }
      pending = Buffer.concat([pending, chunk]);
      if (pending.length >= 4 && pending.length >= 4 + pending.readUInt32BE(0)) {
        const length = pending.readUInt32BE(0);
        header = pending.subarray(4, 4 + length);
        callback(null, pending.subarray(4 + length));
      } else {
        callback();
      }
    },
  });
  const archive = `${target}.restoring.tar.gz`;
  try {
    const input = createReadStream(file, { start: MAGIC.length + SALT + IV, end: size - TAG - 1 });
    // The decipher checks the tag at the end and fails the pipeline for a wrong password or a damaged file.
    await pipeline(input, decipher, split, createWriteStream(archive, { mode: 0o600 }));
    if (!header) {
      throw new Error('Restore failed: the backup has no secrets');
    }
    const tar = spawn(tarCommand(), ['-xzf', archive, '-C', target], {
      stdio: ['ignore', 'ignore', 'pipe'],
    });
    let errors = '';
    tar.stderr.on('data', (chunk: Buffer) => (errors += chunk.toString()));
    const exited = await new Promise<number>((resolve) =>
      tar.on('close', (code) => resolve(code ?? 1)),
    );
    if (exited !== 0) {
      throw new Error(`Restore failed: ${errors.slice(0, 300)}`);
    }
    return JSON.parse(header.toString()) as LocalSecrets;
  } finally {
    rmSync(archive, { force: true });
  }
}

/** Checks that a password opens a backup, without unpacking it. */
export async function checkPassword(file: string, password: string): Promise<boolean> {
  const { salt, iv, size } = readHeader(file);
  const decipher = createDecipheriv('aes-256-gcm', backupKey(password, salt).key, iv);
  decipher.setAuthTag(readTag(file, size));
  try {
    await pipeline(
      createReadStream(file, { start: MAGIC.length + SALT + IV, end: size - TAG - 1 }),
      decipher,
      new Transform({ transform: (_chunk, _encoding, callback) => callback() }),
    );
    return true;
  } catch {
    return false;
  }
}
