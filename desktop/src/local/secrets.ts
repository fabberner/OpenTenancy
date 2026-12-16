import { generateKeyPairSync, randomBytes } from 'node:crypto';
import { existsSync, readFileSync, renameSync, writeFileSync } from 'node:fs';

/** Generated secrets of a local installation; never shown and never sent anywhere. */
export interface LocalSecrets {
  /** Password of the database owner (migrations). */
  readonly ownerPassword: string;
  /** Password of the application role ot_app (row-level security, ADR-002). */
  readonly appPassword: string;
  /** Key of the "stay logged in" cookie (decision 292). */
  readonly rememberMeKey: string;
  /**
   * RSA key (PKCS#8, base64) the backend signs its tokens with, so a login stays valid when the app restarts the
   * backend (backup, email settings); missing in installations of an earlier version, then created at start.
   */
  readonly signingKey?: string;
  /**
   * Encrypts the passwords the application keeps (APP_SECRET_KEY): mailboxes, Paperless-ngx, the automatic export
   * (requirement 206); missing in installations of an earlier version, then created at start. Part of every backup.
   */
  readonly secretKey?: string;
}

/** Encryption of the operating system (Electron safeStorage: Keychain, DPAPI, libsecret), if available. */
export interface Protector {
  readonly available: boolean;
  encrypt(text: string): Buffer;
  decrypt(data: Buffer): string;
}

export function generateSecrets(): LocalSecrets {
  const secret = () => randomBytes(32).toString('base64url');
  return {
    ownerPassword: secret(),
    appPassword: secret(),
    rememberMeKey: secret(),
    signingKey: generateSigningKey(),
    secretKey: secret(),
  };
}

/** The secrets with the keys that installations of an earlier version do not have yet. */
export function completeSecrets(secrets: LocalSecrets): LocalSecrets {
  const { signingKey, secretKey } = secrets;
  return signingKey && secretKey
    ? secrets
    : {
        ...secrets,
        signingKey: signingKey ?? generateSigningKey(),
        secretKey: secretKey ?? randomBytes(32).toString('base64url'),
      };
}

export function generateSigningKey(): string {
  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  return privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64');
}

/**
 * The secrets in a file of the data folder, readable only by the user and encrypted by the operating system where it
 * can (the file starts with "enc:" then).
 */
export function writeSecrets(file: string, secrets: LocalSecrets, protector: Protector): void {
  const json = JSON.stringify(secrets);
  const content = protector.available ? 'enc:' + protector.encrypt(json).toString('base64') : json;
  const temporary = `${file}.tmp`;
  writeFileSync(temporary, content, { mode: 0o600 });
  renameSync(temporary, file);
}

export function readSecrets(file: string, protector: Protector): LocalSecrets | undefined {
  if (!existsSync(file)) {
    return undefined;
  }
  const content = readFileSync(file, 'utf8');
  const json = content.startsWith('enc:')
    ? protector.decrypt(Buffer.from(content.slice(4), 'base64'))
    : content;
  const value = JSON.parse(json) as Partial<LocalSecrets>;
  if (!value.ownerPassword || !value.appPassword || !value.rememberMeKey) {
    throw new Error('Damaged secrets file');
  }
  return value as LocalSecrets;
}
