import {
  chmodSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  statSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { describe, expect, it } from 'vitest';

import {
  DatabaseStartError,
  DatabaseVersionError,
  LocalInstallation,
  bundledMajor,
  exportEnvironment,
  hasLocalResources,
  mailEnvironment,
} from '../src/local/local';
import { backupKey, writeBackup } from '../src/local/backup';
import { freePort, waitFor } from '../src/local/ports';
import {
  type Protector,
  completeSecrets,
  generateSecrets,
  readSecrets,
  writeSecrets,
} from '../src/local/secrets';

const folder = () => mkdtempSync(join(tmpdir(), 'ot-local-'));

/** A reversible stand-in for the operating system's encryption. */
const reversed: Protector = {
  available: true,
  encrypt: (text) => Buffer.from([...text].reverse().join('')),
  decrypt: (data) => [...data.toString()].reverse().join(''),
};
const unavailable: Protector = { ...reversed, available: false };

describe('secrets', () => {
  it('are random and long enough', () => {
    const a = generateSecrets();
    const b = generateSecrets();
    expect(a.ownerPassword).not.toBe(b.ownerPassword);
    expect(a.appPassword.length).toBeGreaterThanOrEqual(40);
    expect(new Set([a.ownerPassword, a.appPassword, a.rememberMeKey]).size).toBe(3);
  });

  it('are stored encrypted where the system can, readable only by the user', () => {
    const file = join(folder(), 'secrets');
    const secrets = generateSecrets();
    writeSecrets(file, secrets, reversed);
    expect(readFileSync(file, 'utf8')).toMatch(/^enc:/);
    expect(readFileSync(file, 'utf8')).not.toContain(secrets.appPassword);
    if (process.platform !== 'win32') {
      expect(statSync(file).mode & 0o777).toBe(0o600);
    }
    expect(readSecrets(file, reversed)).toEqual(secrets);
  });

  it('are stored as they are without encryption of the system', () => {
    const file = join(folder(), 'secrets');
    const secrets = generateSecrets();
    writeSecrets(file, secrets, unavailable);
    expect(JSON.parse(readFileSync(file, 'utf8'))).toEqual(secrets);
    expect(readSecrets(file, unavailable)).toEqual(secrets);
  });

  it('get the keys an earlier version did not have, and keep the others', () => {
    const { signingKey, secretKey, ...old } = generateSecrets();
    expect(secretKey?.length).toBeGreaterThanOrEqual(40);
    const complete = completeSecrets({ ...old, signingKey });
    expect(complete).toMatchObject({ ...old, signingKey });
    expect(complete.secretKey?.length).toBeGreaterThanOrEqual(40);
    expect(completeSecrets(complete)).toBe(complete);
  });

  it('are missing or refused when damaged', () => {
    const dir = folder();
    expect(readSecrets(join(dir, 'none'), reversed)).toBeUndefined();
    writeFileSync(join(dir, 'damaged'), '{"ownerPassword":"x"}');
    expect(() => readSecrets(join(dir, 'damaged'), reversed)).toThrow();
  });
});

describe('local installation', () => {
  it('knows whether the package brings the local parts', () => {
    const dir = folder();
    expect(hasLocalResources(dir)).toBe(false);
    for (const name of ['postgres.tgz', 'postgres.version', 'app.jar']) {
      writeFileSync(join(dir, name), '');
    }
    mkdirSync(join(dir, 'frontend'));
    expect(hasLocalResources(dir)).toBe(true);
  });

  it('refuses a database of another PostgreSQL major version before touching it (requirement 102)', async () => {
    const resources = folder();
    writeFileSync(join(resources, 'postgres.version'), '19.0.0\n');
    expect(bundledMajor(resources)).toBe(19);
    const data = folder();
    mkdirSync(join(data, 'database'));
    writeFileSync(join(data, 'database', 'PG_VERSION'), '18\n');
    const installation = new LocalInstallation(data, resources, folder(), reversed);
    const steps: string[] = [];

    const start = installation.start((step) => steps.push(step));

    await expect(start).rejects.toBeInstanceOf(DatabaseVersionError);
    await expect(start).rejects.toMatchObject({ clusterMajor: 18, bundledMajor: 19 });
    expect(steps).toEqual([]);
    expect(readFileSync(join(data, 'database', 'PG_VERSION'), 'utf8')).toBe('18\n');
  });

  // A shell script stands in for pg_ctl; the real damaged cluster is covered by e2e/local.spec.ts.
  it.skipIf(process.platform === 'win32')(
    'names the log file of the database when it does not start (requirement 223)',
    async () => {
      const resources = folder();
      writeFileSync(join(resources, 'postgres.version'), '19.0.0\n');
      const runtimes = folder();
      const bin = join(runtimes, 'postgres-19.0.0', 'bin');
      mkdirSync(bin, { recursive: true });
      writeFileSync(
        join(bin, 'pg_ctl'),
        '#!/bin/sh\necho "PANIC: incorrect checksum in control file" >&2\nexit 1\n',
      );
      chmodSync(join(bin, 'pg_ctl'), 0o755);
      const data = folder();
      mkdirSync(join(data, 'database', 'global'), { recursive: true });
      writeFileSync(join(data, 'database', 'PG_VERSION'), '19\n');
      writeFileSync(join(data, 'database', 'global', 'pg_control'), 'damaged');
      writeSecrets(join(data, 'secrets'), generateSecrets(), reversed);
      const installation = new LocalInstallation(data, resources, runtimes, reversed);

      const start = installation.start(() => undefined);

      await expect(start).rejects.toBeInstanceOf(DatabaseStartError);
      await expect(start).rejects.toMatchObject({
        logFile: join(data, 'logs', 'postgres.log'),
      });
    },
  );

  it('keeps the current data when a restore fails at the end (requirement 207)', async () => {
    const data = folder();
    const write = (text: string) => {
      for (const part of ['database', 'documents']) {
        mkdirSync(join(data, part), { recursive: true });
        writeFileSync(join(data, part, 'content'), text);
      }
    };
    write('in the backup');
    const file = await writeBackup(data, folder(), generateSecrets(), backupKey('long password'));
    write('today');
    const full = {
      ...reversed,
      encrypt: () => {
        throw new Error('disk full');
      },
    };

    await expect(
      new LocalInstallation(data, folder(), folder(), full).restore(file, 'long password'),
    ).rejects.toThrow('disk full');

    expect(readFileSync(join(data, 'database', 'content'), 'utf8')).toBe('today');
    expect(readFileSync(join(data, 'documents', 'content'), 'utf8')).toBe('today');
    expect(existsSync(join(data, '.restore'))).toBe(false);
  });

  it('passes the folder of the automatic export to the backend (requirement 206)', () => {
    expect(exportEnvironment(undefined)).toEqual({});
    expect(exportEnvironment('/Users/anna/Cloud')).toEqual({
      APP_EXPORT_DIRECTORY: '/Users/anna/Cloud',
    });
  });

  it('passes the SMTP account of the user to the backend (decision 293)', () => {
    expect(mailEnvironment(undefined)).toEqual({});
    expect(
      mailEnvironment({
        host: 'smtp.example.com',
        port: 587,
        username: 'anna',
        password: 'secret',
        from: 'anna@example.com',
        security: 'starttls',
      }),
    ).toEqual({
      SMTP_HOST: 'smtp.example.com',
      SMTP_PORT: '587',
      SMTP_USERNAME: 'anna',
      SMTP_PASSWORD: 'secret',
      SMTP_AUTH: 'true',
      SMTP_STARTTLS: 'true',
      SMTP_SSL: 'false',
      SMTP_FROM: 'anna@example.com',
    });
  });
});

describe('ports', () => {
  it('finds a free port on 127.0.0.1', async () => {
    const port = await freePort();
    expect(port).toBeGreaterThan(1024);
  });

  it('waits for a condition or gives up', async () => {
    let calls = 0;
    await waitFor(async () => ++calls >= 3, 2000, 10);
    expect(calls).toBe(3);
    await expect(waitFor(async () => false, 50, 10)).rejects.toThrow('Timed out');
  });
});
