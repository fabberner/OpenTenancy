/** A GET of the native HTTP layer (CapacitorHttp): no CORS between the app's page and the installation. */
export type HttpGet = (url: string) => Promise<{ status: number; data: unknown }>;

export type ProbeResult =
  | { readonly ok: true; readonly version: string; readonly authority?: string }
  | { readonly ok: false; readonly reason: 'not-opentenancy' | 'unreachable' };

/**
 * Checks an address before it is saved (requirement 120): the version of the installation and the origin of its
 * login from config.json. A connection error (no network, a certificate the device does not trust) is told apart
 * from a server that is not OpenTenancy, so the app can point to the device setup (requirement 119).
 */
export async function probe(url: string, get: HttpGet): Promise<ProbeResult> {
  let version: { status: number; data: unknown };
  try {
    version = await get(`${url}/api/v1/system/version`);
  } catch {
    return { ok: false, reason: 'unreachable' };
  }
  const body = parse(version.data) as { version?: unknown } | null;
  if (version.status !== 200 || typeof body?.version !== 'string') {
    return { ok: false, reason: 'not-opentenancy' };
  }
  let authority: string | undefined;
  try {
    const config = await get(`${url}/config.json`);
    const value = parse(config.data) as { oidcAuthority?: unknown } | null;
    if (config.status === 200 && typeof value?.oidcAuthority === 'string') {
      authority = new URL(value.oidcAuthority).origin;
    }
  } catch {
    // Without config.json the login is expected on the installation's own origin.
  }
  return { ok: true, version: body.version, ...(authority ? { authority } : {}) };
}

function parse(data: unknown): unknown {
  if (typeof data !== 'string') {
    return data;
  }
  try {
    return JSON.parse(data);
  } catch {
    return null;
  }
}
