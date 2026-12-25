import { InjectionToken } from '@angular/core';

/** Settings that differ per environment, loaded from /config.json before the app starts. */
export interface RuntimeConfig {
  /** OIDC issuer (Keycloak realm URL, or the backend itself in the desktop app) as seen by the browser. */
  readonly oidcAuthority: string;
  /**
   * "desktop": the app on one computer (requirement 100) with local users instead of invitations and Keycloak, and
   * without portal; "server" otherwise.
   */
  readonly mode: 'server' | 'desktop';
}

/** Whether the application runs as the desktop app on one computer (requirement 100). */
export const DESKTOP = new InjectionToken<boolean>('ot.desktop', {
  providedIn: 'root',
  factory: () => false,
});

/** The OIDC issuer of the runtime configuration (the Keycloak realm in installations). */
export const OIDC_AUTHORITY = new InjectionToken<string>('ot.oidcAuthority', {
  providedIn: 'root',
  factory: () => '',
});

/**
 * The page of the Keycloak account where the login sets up two-factor sign-in with an authenticator app (requirement
 * 188, decision 551); none in the desktop app, which has no Keycloak.
 */
export function accountSecurityUrl(authority: string, desktop: boolean): string | null {
  return desktop || !authority
    ? null
    : `${authority.replace(/(?<!\/)\/+$/, '')}/account/account-security/signing-in`;
}

export const RUNTIME_CONFIG_URL = 'config.json';

/**
 * The installation cannot be reached: no network, or a server error of a proxy in front of it. The installed web
 * app (requirement 117) then shows the page "No connection" instead of an empty page.
 */
export class InstallationUnreachable extends Error {
  constructor(message: string, options?: { cause?: unknown }) {
    super(message, options);
    this.name = 'InstallationUnreachable';
  }
}

/** Loads and validates the runtime configuration; fails with a clear message if it is unusable. */
export async function loadRuntimeConfig(
  fetchFn: typeof fetch = (input, init) => fetch(input, init),
): Promise<RuntimeConfig> {
  let response: Response;
  try {
    response = await fetchFn(RUNTIME_CONFIG_URL, { cache: 'no-store' });
  } catch (error) {
    throw new InstallationUnreachable('Runtime configuration not reachable', { cause: error });
  }
  if (response.status >= 500) {
    throw new InstallationUnreachable(
      `Runtime configuration not available (HTTP ${response.status})`,
    );
  }
  if (!response.ok) {
    throw new Error(`Runtime configuration not available (HTTP ${response.status})`);
  }
  return parseRuntimeConfig(await response.json());
}

export function parseRuntimeConfig(value: unknown): RuntimeConfig {
  const authority = (value as Partial<RuntimeConfig> | null)?.oidcAuthority;
  if (typeof authority !== 'string' || !/^https?:\/\/\S+$/.test(authority)) {
    throw new Error('Runtime configuration: "oidcAuthority" must be an http(s) URL');
  }
  const mode = (value as { mode?: unknown }).mode === 'desktop' ? 'desktop' : 'server';
  return { oidcAuthority: authority, mode };
}
