import { randomUUID } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

import type { BackupSettings } from './backup-status';

/** An installation the app can open (requirement 099, decision 290). */
export interface Installation {
  readonly id: string;
  /** Origin of the installation, e.g. https://192.168.1.20:8443. */
  readonly url: string;
  /** Shown in the list; the host if the user gave none. */
  readonly name: string;
  /** Origin of the login (Keycloak), read from the installation's config.json. */
  readonly authority?: string;
  /** SHA-256 fingerprints of self-signed certificates the user trusted, by host (decision 288). */
  readonly trusted?: Readonly<Record<string, string>>;
  /** The data folder of an installation on this computer (requirement 100); `url` is the folder then. */
  readonly local?: string;
  /** Backups of a local installation (decision 294). */
  readonly backup?: BackupSettings;
  /** The folder of the automatic export of a local installation (requirement 206). */
  readonly exportFolder?: string;
  /** The SMTP account of a local installation (decision 293); the password encrypted. */
  readonly mail?: {
    readonly host: string;
    readonly port: number;
    readonly security: 'starttls' | 'ssl' | 'none';
    readonly username?: string;
    readonly password?: string;
    readonly from: string;
  };
}

export interface Settings {
  readonly installations: readonly Installation[];
  readonly lastId?: string;
  /** Skip the start page and open the last installation at start (requirement 116); off by default. */
  readonly openDirectly?: boolean;
  readonly window?: { width: number; height: number; x?: number; y?: number; maximized?: boolean };
}

const EMPTY: Settings = { installations: [] };

/**
 * The installation to open at start without the start page (requirement 116, decision 341): the last one, only if
 * the user chose to open it directly; otherwise the start page lets the user choose every time.
 */
export function startInstallation(settings: Settings): Installation | undefined {
  return settings.openDirectly
    ? settings.installations.find((i) => i.id === settings.lastId)
    : undefined;
}

/** The installations for the start page, the last one used first. */
export function startList(settings: Settings): Installation[] {
  const last = settings.installations.filter((i) => i.id === settings.lastId);
  return [...last, ...settings.installations.filter((i) => i.id !== settings.lastId)];
}

/**
 * The address as the app stores it: http or https, origin only (no path, query or user info). Throws for
 * everything else, so that the window never opens arbitrary pages.
 */
export function normalizeUrl(input: string): string {
  const text = input.trim();
  const url = new URL(/^[a-z]+:\/\//i.test(text) ? text : `https://${text}`);
  if (url.protocol !== 'https:' && url.protocol !== 'http:') {
    throw new Error('Only http and https addresses');
  }
  if (url.username || url.password) {
    throw new Error('No user name in the address');
  }
  return url.origin;
}

/** The settings in a JSON file of the user's application data folder; a damaged file starts empty. */
export class SettingsStore {
  constructor(private readonly file: string) {}

  read(): Settings {
    if (!existsSync(this.file)) {
      return EMPTY;
    }
    try {
      const parsed = JSON.parse(readFileSync(this.file, 'utf8')) as Settings;
      return Array.isArray(parsed.installations) ? parsed : EMPTY;
    } catch {
      return EMPTY;
    }
  }

  write(settings: Settings): void {
    mkdirSync(dirname(this.file), { recursive: true });
    // Written to a temporary file first, so a crash never leaves half a file.
    const temporary = `${this.file}.tmp`;
    writeFileSync(temporary, JSON.stringify(settings, null, 2), { mode: 0o600 });
    renameSync(temporary, this.file);
  }

  add(url: string, name?: string, authority?: string): Installation {
    const settings = this.read();
    const origin = normalizeUrl(url);
    const existing = settings.installations.find((i) => i.url === origin);
    if (existing) {
      return existing;
    }
    const installation: Installation = {
      id: randomUUID(),
      url: origin,
      name: name?.trim() || new URL(origin).host,
      ...(authority ? { authority } : {}),
    };
    this.write({ ...settings, installations: [...settings.installations, installation] });
    return installation;
  }

  /** An installation on this computer, identified by its data folder. */
  addLocal(folder: string, name: string): Installation {
    const settings = this.read();
    const existing = settings.installations.find((i) => i.local === folder);
    if (existing) {
      return existing;
    }
    const installation: Installation = {
      id: randomUUID(),
      url: folder,
      name: name.trim() || folder,
      local: folder,
    };
    this.write({ ...settings, installations: [...settings.installations, installation] });
    return installation;
  }

  update(
    id: string,
    change: (installation: Installation) => Installation,
  ): Installation | undefined {
    const settings = this.read();
    let updated: Installation | undefined;
    const installations = settings.installations.map((i) => {
      if (i.id !== id) {
        return i;
      }
      updated = change(i);
      return updated;
    });
    this.write({ ...settings, installations });
    return updated;
  }

  remove(id: string): void {
    const settings = this.read();
    this.write({
      ...settings,
      installations: settings.installations.filter((i) => i.id !== id),
      ...(settings.lastId === id ? { lastId: undefined } : {}),
    });
  }

  setLast(id: string): void {
    this.write({ ...this.read(), lastId: id });
  }

  setOpenDirectly(openDirectly: boolean): void {
    this.write({ ...this.read(), openDirectly });
  }

  setWindow(window: Settings['window']): void {
    this.write({ ...this.read(), window });
  }
}
