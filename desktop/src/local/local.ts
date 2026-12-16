import {
  cpSync,
  existsSync,
  mkdirSync,
  readFileSync,
  renameSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { createServer } from 'node:net';
import { join } from 'node:path';

import { Backend } from './backend';
import { prune, readBackup, writeBackup } from './backup';
import { freePort } from './ports';
import { Postgres, clusterMajor, unpackPostgres } from './postgres';
import {
  type LocalSecrets,
  type Protector,
  generateSecrets,
  completeSecrets,
  readSecrets,
  writeSecrets,
} from './secrets';

/** The first administrator and organization, entered on the first start (requirement 100). */
export interface LocalSetup {
  readonly organization: string;
  readonly name: string;
  readonly email: string;
  readonly password: string;
  readonly language: 'de' | 'en';
}

/** Optional SMTP account of the user (decision 293); the password is stored encrypted by the app. */
export interface MailSettings {
  readonly host: string;
  readonly port: number;
  readonly username?: string;
  readonly password?: string;
  readonly from: string;
  readonly security: 'starttls' | 'ssl' | 'none';
}

export type Step = 'unpack' | 'database' | 'backend';

/** The update failed; the data from before the update are back (requirement 100). */
export class UpdateFailedError extends Error {
  constructor(readonly previousVersion: string) {
    super(`The update from ${previousVersion} failed`);
  }
}

/**
 * The database did not start (requirement 100, requirement 223): a damaged cluster, for example. The details are in
 * `logFile`; a backup can help (decision 644).
 */
export class DatabaseStartError extends Error {
  constructor(
    readonly logFile: string,
    options?: ErrorOptions,
  ) {
    super('The database did not start', options);
  }
}

/** The backend did not start after the database did; the details are in `logFile` (decision 644: no restore). */
export class BackendStartError extends Error {
  constructor(
    readonly logFile: string,
    options?: ErrorOptions,
  ) {
    super('The backend did not start', options);
  }
}

/**
 * The data folder holds a cluster of another PostgreSQL major version than the app brings (requirement 102): the app
 * cannot upgrade it yet, so it does not start it (PostgreSQL would refuse anyway).
 */
export class DatabaseVersionError extends Error {
  constructor(
    readonly clusterMajor: number,
    readonly bundledMajor: number,
  ) {
    super(
      `The data folder has a PostgreSQL ${clusterMajor} database; the app brings ${bundledMajor}`,
    );
  }
}

/** The major version of the bundled PostgreSQL (postgres.version, e.g. "19.0.0"). */
export function bundledMajor(resources: string): number {
  return Number(readFileSync(join(resources, 'postgres.version'), 'utf8').trim().split('.')[0]);
}

/** Where the bundled parts are: postgres.tgz and postgres.version, runtime/ (Java), app.jar, frontend/. */
export function localResources(resourcesPath: string): string {
  return process.env.OT_DESKTOP_LOCAL_RESOURCES ?? join(resourcesPath, 'local');
}

export function hasLocalResources(dir: string): boolean {
  return ['postgres.tgz', 'postgres.version', 'app.jar', 'frontend'].every((name) =>
    existsSync(join(dir, name)),
  );
}

/**
 * A local installation in a data folder (requirement 100, ADR-041): the database cluster, the documents, the logs
 * and the generated secrets. The app starts PostgreSQL and the backend for it and stops both on quit.
 */
export class LocalInstallation {
  private postgres?: Postgres;
  private backend?: Backend;

  constructor(
    readonly dataDir: string,
    private readonly resources: string,
    private readonly runtimes: string,
    private readonly protector: Protector,
    /** The version of the app; a new one runs the migrations of its backend after a copy of the database. */
    private readonly version = '0.0.0-dev',
  ) {}

  private get versionFile(): string {
    return join(this.dataDir, 'app-version');
  }

  /** The copy of the database taken before the first start of a new version. */
  private get beforeUpdateDir(): string {
    return join(this.dataDir, 'before-update');
  }

  private get secretsFile(): string {
    return join(this.dataDir, 'secrets');
  }

  private get portFile(): string {
    return join(this.dataDir, 'port');
  }

  get databaseDir(): string {
    return join(this.dataDir, 'database');
  }

  get documentsDir(): string {
    return join(this.dataDir, 'documents');
  }

  get logsDir(): string {
    return join(this.dataDir, 'logs');
  }

  /** Whether the first start has run in this folder. */
  isSetUp(): boolean {
    return existsSync(this.secretsFile) && existsSync(join(this.databaseDir, 'PG_VERSION'));
  }

  /**
   * Starts database and backend and returns the address of the backend. With `setup` (the first start) the
   * cluster is created and the backend creates the organization and its administrator.
   */
  async start(
    progress: (step: Step) => void,
    setup?: LocalSetup,
    mail?: MailSettings,
    exportFolder?: string,
  ): Promise<string> {
    mkdirSync(this.dataDir, { recursive: true, mode: 0o700 });
    mkdirSync(this.logsDir, { recursive: true });
    mkdirSync(this.documentsDir, { recursive: true });
    const existing = clusterMajor(this.databaseDir);
    const major = bundledMajor(this.resources);
    if (existing !== undefined && existing !== major) {
      throw new DatabaseVersionError(existing, major);
    }
    progress('unpack');
    const home = await unpackPostgres(this.resources, this.runtimes);
    const postgresLog = join(this.logsDir, 'postgres.log');
    this.postgres = new Postgres(home, this.databaseDir, postgresLog);

    let secrets = readSecrets(this.secretsFile, this.protector);
    progress('database');
    if (!this.postgres.initialized()) {
      if (!setup) {
        throw new Error('The data folder has no database');
      }
      secrets = secrets ?? generateSecrets();
      writeSecrets(this.secretsFile, secrets, this.protector);
      await this.postgres
        .init(secrets.ownerPassword, secrets.appPassword)
        .catch((error: unknown) => {
          throw new DatabaseStartError(postgresLog, { cause: error });
        });
    }
    if (!secrets) {
      throw new Error('The data folder has no secrets');
    }
    const complete = completeSecrets(secrets);
    if (complete !== secrets) {
      secrets = complete;
      writeSecrets(this.secretsFile, secrets, this.protector);
    }
    const previous = existsSync(this.versionFile)
      ? readFileSync(this.versionFile, 'utf8').trim()
      : undefined;
    const updated = previous !== undefined && previous !== this.version;
    if (updated) {
      // Before the migrations of a new version: a copy of the stopped database (requirement 100).
      rmSync(this.beforeUpdateDir, { recursive: true, force: true });
      cpSync(this.databaseDir, this.beforeUpdateDir, { recursive: true });
    }
    const databasePort = await freePort();
    await this.postgres.start(databasePort).catch((error: unknown) => {
      throw new DatabaseStartError(postgresLog, { cause: error });
    });

    progress('backend');
    const port = await this.stablePort();
    const backendLog = join(this.logsDir, 'backend.log');
    this.backend = new Backend({
      java: join(
        this.resources,
        'runtime',
        'bin',
        process.platform === 'win32' ? 'java.exe' : 'java',
      ),
      jar: join(this.resources, 'app.jar'),
      port,
      log: backendLog,
      env: {
        ...this.environment(databasePort, port, secrets),
        ...this.setupEnvironment(setup),
        ...mailEnvironment(mail),
        ...exportEnvironment(exportFolder),
      },
    });
    try {
      await this.backend.start();
    } catch (error) {
      await this.postgres.stop().catch(() => undefined);
      if (updated && previous) {
        rmSync(this.databaseDir, { recursive: true, force: true });
        renameSync(this.beforeUpdateDir, this.databaseDir);
        throw new UpdateFailedError(previous);
      }
      throw new BackendStartError(backendLog, { cause: error });
    }
    writeFileSync(this.versionFile, this.version);
    return this.backend.url;
  }

  /** A backup into `folder` (requirement 100, decision 294); database and backend must be stopped. */
  async backup(folder: string, key: { key: Buffer; salt: Buffer }): Promise<string> {
    const secrets = readSecrets(this.secretsFile, this.protector);
    if (!secrets) {
      throw new Error('The data folder has no secrets');
    }
    const file = await writeBackup(this.dataDir, folder, secrets, key);
    try {
      prune(folder);
    } catch {
      // The backup itself worked; old ones that could not be deleted are tried again with the next one.
    }
    return file;
  }

  /**
   * Replaces database and documents with those of a backup; the current ones are kept in "before-restore" until the
   * next restore. Database and backend must be stopped. If it fails, the current ones are back in their place.
   */
  async restore(file: string, password: string): Promise<void> {
    const unpacked = join(this.dataDir, '.restore');
    rmSync(unpacked, { recursive: true, force: true });
    let secrets: LocalSecrets;
    try {
      secrets = await readBackup(file, password, unpacked);
    } catch (error) {
      rmSync(unpacked, { recursive: true, force: true });
      throw error;
    }
    const before = join(this.dataDir, 'before-restore');
    rmSync(before, { recursive: true, force: true });
    mkdirSync(before);
    const parts = ['database', 'documents'];
    try {
      for (const part of parts) {
        if (existsSync(join(this.dataDir, part))) {
          renameSync(join(this.dataDir, part), join(before, part));
        }
        if (existsSync(join(unpacked, part))) {
          renameSync(join(unpacked, part), join(this.dataDir, part));
        }
      }
      writeSecrets(this.secretsFile, secrets, this.protector);
    } catch (error) {
      for (const part of parts.filter((name) => existsSync(join(before, name)))) {
        rmSync(join(this.dataDir, part), { recursive: true, force: true });
        renameSync(join(before, part), join(this.dataDir, part));
      }
      throw error;
    } finally {
      rmSync(unpacked, { recursive: true, force: true });
    }
  }

  /** Stops the backend, then the database. */
  async stop(): Promise<void> {
    await this.backend?.stop();
    this.backend = undefined;
    await this.postgres?.stop();
  }

  private environment(
    databasePort: number,
    port: number,
    secrets: LocalSecrets,
  ): Record<string, string> {
    return {
      DB_URL: `jdbc:postgresql://127.0.0.1:${databasePort}/opentenancy`,
      DB_APP_USERNAME: 'ot_app',
      DB_APP_PASSWORD: secrets.appPassword,
      DB_MIGRATION_USERNAME: 'ot',
      DB_MIGRATION_PASSWORD: secrets.ownerPassword,
      APP_PUBLIC_URL: `http://127.0.0.1:${port}`,
      APP_DESKTOP_FRONTEND_DIR: join(this.resources, 'frontend'),
      APP_DESKTOP_REMEMBER_ME_KEY: secrets.rememberMeKey,
      APP_DESKTOP_SIGNING_KEY: secrets.signingKey ?? '',
      APP_SECRET_KEY: secrets.secretKey ?? '',
      APP_DOCUMENTS_DIR: this.documentsDir,
    };
  }

  /** The first administrator for the backend; the password goes through a file that the backend deletes. */
  private setupEnvironment(setup: LocalSetup | undefined): Record<string, string> {
    if (!setup) {
      return {};
    }
    const passwordFile = join(this.dataDir, '.first-password');
    rmSync(passwordFile, { force: true });
    writeFileSync(passwordFile, setup.password, { mode: 0o600 });
    return {
      APP_SETUP_ORGANIZATION_NAME: setup.organization,
      APP_SETUP_ADMIN_NAME: setup.name,
      APP_SETUP_ADMIN_EMAIL: setup.email,
      APP_SETUP_ADMIN_LANGUAGE: setup.language,
      APP_SETUP_ADMIN_PASSWORD_FILE: passwordFile,
    };
  }

  /**
   * The port of the last start if it is free, so the address stays the same (the browser keeps language and other
   * settings per address); otherwise a new one.
   */
  private async stablePort(): Promise<number> {
    const last = existsSync(this.portFile)
      ? Number(readFileSync(this.portFile, 'utf8'))
      : Number.NaN;
    const port =
      Number.isInteger(last) && last > 1024 && (await isFree(last)) ? last : await freePort();
    writeFileSync(this.portFile, String(port));
    return port;
  }
}

function isFree(port: number): Promise<boolean> {
  return new Promise((resolve) => {
    const server = createServer();
    server.once('error', () => resolve(false));
    server.listen(port, '127.0.0.1', () => server.close(() => resolve(true)));
  });
}

/** The folder of the automatic export for the backend (requirement 206); without one there is none. */
export function exportEnvironment(folder: string | undefined): Record<string, string> {
  return folder ? { APP_EXPORT_DIRECTORY: folder } : {};
}

/** SMTP settings for Spring Boot (application.yml); without them emails wait in the outbox. */
export function mailEnvironment(mail: MailSettings | undefined): Record<string, string> {
  if (!mail) {
    return {};
  }
  return {
    SMTP_HOST: mail.host,
    SMTP_PORT: String(mail.port),
    SMTP_USERNAME: mail.username ?? '',
    SMTP_PASSWORD: mail.password ?? '',
    SMTP_AUTH: String(!!mail.username),
    SMTP_STARTTLS: String(mail.security === 'starttls'),
    SMTP_SSL: String(mail.security === 'ssl'),
    SMTP_FROM: mail.from,
  };
}
