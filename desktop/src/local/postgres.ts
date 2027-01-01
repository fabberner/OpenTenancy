import { execFile, spawn } from 'node:child_process';
import {
  existsSync,
  mkdirSync,
  readFileSync,
  renameSync,
  rmSync,
  writeFileSync,
  appendFileSync,
} from 'node:fs';
import { join } from 'node:path';
import { promisify } from 'node:util';

import { tarCommand } from './tar';

const run = promisify(execFile);
const exe = (name: string) => (process.platform === 'win32' ? `${name}.exe` : name);

/**
 * The bundled PostgreSQL of the desktop app (requirement 100, ADR-041): binaries of the server's major version,
 * unpacked once per version into the application data, and one cluster in the data folder that listens only on
 * 127.0.0.1 with a password (SCRAM) and without Unix socket.
 */
export class Postgres {
  constructor(
    /** Folder with bin/, lib/ and share/ of PostgreSQL. */
    private readonly home: string,
    /** The cluster (PGDATA). */
    private readonly data: string,
    private readonly log: string,
  ) {}

  private bin(name: string): string {
    return join(this.home, 'bin', exe(name));
  }

  initialized(): boolean {
    return existsSync(join(this.data, 'PG_VERSION'));
  }

  /**
   * Creates the cluster with the owner "ot", the database and the application role ot_app (as
   * infra/postgres/init/01-app-role.sql does on a server), in single-user mode: no server and no psql are needed.
   */
  async init(ownerPassword: string, appPassword: string): Promise<void> {
    mkdirSync(this.data, { recursive: true, mode: 0o700 });
    const passwordFile = join(this.data, '..', '.ot-initdb-password');
    writeFileSync(passwordFile, ownerPassword, { mode: 0o600 });
    try {
      await run(this.bin('initdb'), [
        '-D',
        this.data,
        '-U',
        'ot',
        '-E',
        'UTF8',
        '--no-locale',
        '--auth=scram-sha-256',
        `--pwfile=${passwordFile}`,
      ]);
    } finally {
      rmSync(passwordFile, { force: true });
    }
    appendFileSync(
      join(this.data, 'postgresql.conf'),
      [
        '',
        '# Desktop app (requirement 100): only this computer, no Unix socket.',
        "listen_addresses = '127.0.0.1'",
        "unix_socket_directories = ''",
        '',
      ].join('\n'),
    );
    const quoted = appPassword.replaceAll("'", "''");
    await this.single('postgres', [
      'CREATE DATABASE opentenancy OWNER ot;',
      'CREATE ROLE app_rw NOLOGIN;',
      `CREATE ROLE ot_app LOGIN PASSWORD '${quoted}' NOSUPERUSER NOBYPASSRLS IN ROLE app_rw;`,
    ]);
  }

  /** Statements in single-user mode, one per line (-j: a statement ends with a semicolon and an empty line). */
  private single(database: string, statements: readonly string[]): Promise<void> {
    return new Promise((resolve, reject) => {
      const child = spawn(this.bin('postgres'), ['--single', '-j', '-D', this.data, database], {
        stdio: ['pipe', 'ignore', 'pipe'],
      });
      let errors = '';
      child.stderr.on('data', (chunk: Buffer) => (errors += chunk.toString()));
      child.on('error', reject);
      child.on('exit', (code) =>
        code === 0 && !/ERROR:/.test(errors)
          ? resolve()
          : reject(new Error(`PostgreSQL single-user mode failed: ${errors.slice(0, 500)}`)),
      );
      child.stdin.end(statements.map((s) => `${s}\n\n`).join(''));
    });
  }

  /** Starts the server on the port and waits until it accepts connections; a crash before is recovered (WAL). */
  async start(port: number): Promise<void> {
    await run(this.bin('pg_ctl'), [
      '-D',
      this.data,
      '-l',
      this.log,
      '-w',
      '-t',
      '120',
      '-o',
      `-p ${port}`,
      'start',
    ]);
  }

  /** Stops the server: open transactions are rolled back, the data are written (fast shutdown). */
  async stop(): Promise<void> {
    if (!existsSync(join(this.data, 'postmaster.pid'))) {
      return;
    }
    await run(this.bin('pg_ctl'), ['-D', this.data, '-m', 'fast', '-w', '-t', '60', 'stop']);
  }
}

/** The major version a cluster was created with (its PG_VERSION), or undefined without cluster. */
export function clusterMajor(data: string): number | undefined {
  const file = join(data, 'PG_VERSION');
  return existsSync(file) ? Number(readFileSync(file, 'utf8').trim()) : undefined;
}

/**
 * Unpacks the bundled binaries (postgres.tgz with bin/, lib/, share/) once per version into `target`, so an update
 * of the app that brings another version unpacks again. Returns the folder.
 */
export async function unpackPostgres(resources: string, runtimes: string): Promise<string> {
  const version = readFileSync(join(resources, 'postgres.version'), 'utf8').trim();
  const home = join(runtimes, `postgres-${version}`);
  if (existsSync(join(home, 'bin', exe('pg_ctl')))) {
    return home;
  }
  const partial = `${home}.partial`;
  rmSync(partial, { recursive: true, force: true });
  mkdirSync(partial, { recursive: true });
  // tar is part of macOS, Linux and Windows 10+ and reads gzip.
  await run(tarCommand(), ['-xzf', join(resources, 'postgres.tgz'), '-C', partial]);
  renameSync(partial, home);
  return home;
}
