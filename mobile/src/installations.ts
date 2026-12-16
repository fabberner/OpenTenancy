/** An installation the app opens (requirement 120): the origin, a name and the origin of its login. */
export interface Installation {
  readonly id: string;
  /** Origin of the installation, e.g. https://192.168.1.20:8443. */
  readonly url: string;
  /** Shown in the list; the host if the user gave none. */
  readonly name: string;
  /** Origin of the login (Keycloak), read from the installation's config.json; often the same origin. */
  readonly authority?: string;
}

/** What the app keeps on the device: nothing but the list and the last one used (requirement 120, "Data"). */
export interface Settings {
  readonly installations: readonly Installation[];
  readonly lastId?: string;
}

export const EMPTY: Settings = { installations: [] };

/**
 * The address as the app stores it: http or https, origin only (no path, query or user info). Throws for
 * everything else, so the app never opens arbitrary pages. The same rule as the desktop app.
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

/**
 * The installation in a scanned QR code: the code of the page /device-setup (requirement 119) or any address of the
 * installation. Null if the code holds no web address.
 */
export function installationFromCode(code: string): string | null {
  const text = code.trim();
  if (!/^https?:\/\//i.test(text)) {
    return null;
  }
  try {
    return normalizeUrl(text);
  } catch {
    return null;
  }
}

/** The settings read from storage; anything damaged starts empty. */
export function parseSettings(value: string | null): Settings {
  if (!value) {
    return EMPTY;
  }
  try {
    const parsed = JSON.parse(value) as Settings;
    if (!Array.isArray(parsed.installations)) {
      return EMPTY;
    }
    const installations = parsed.installations.filter(
      (i) => typeof i?.id === 'string' && typeof i.url === 'string' && typeof i.name === 'string',
    );
    return {
      installations,
      ...(typeof parsed.lastId === 'string' ? { lastId: parsed.lastId } : {}),
    };
  } catch {
    return EMPTY;
  }
}

/** Adds an installation; an address already in the list keeps its entry. */
export function addInstallation(
  settings: Settings,
  url: string,
  name: string | undefined,
  authority: string | undefined,
  newId: () => string,
): { settings: Settings; installation: Installation } {
  const origin = normalizeUrl(url);
  const existing = settings.installations.find((i) => i.url === origin);
  if (existing) {
    return { settings, installation: existing };
  }
  const installation: Installation = {
    id: newId(),
    url: origin,
    name: name?.trim() || new URL(origin).host,
    ...(authority ? { authority } : {}),
  };
  return {
    settings: { ...settings, installations: [...settings.installations, installation] },
    installation,
  };
}

export function removeInstallation(settings: Settings, id: string): Settings {
  return {
    installations: settings.installations.filter((i) => i.id !== id),
    ...(settings.lastId && settings.lastId !== id ? { lastId: settings.lastId } : {}),
  };
}

/** The installations for the start page, the last one used first. */
export function startList(settings: Settings): Installation[] {
  const last = settings.installations.filter((i) => i.id === settings.lastId);
  return [...last, ...settings.installations.filter((i) => i.id !== settings.lastId)];
}

/**
 * The origins the app's window may show: every installation and its login. Read by the native part of the app
 * (Android `NavigationRules`), which opens everything else in the system browser.
 */
export function allowedOrigins(settings: Settings): string[] {
  const origins = new Set<string>();
  for (const installation of settings.installations) {
    origins.add(installation.url);
    if (installation.authority) {
      origins.add(installation.authority);
    }
  }
  return [...origins];
}
