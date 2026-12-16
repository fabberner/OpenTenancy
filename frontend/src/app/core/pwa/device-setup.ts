/** The page of the installation that sets up phones and tablets in TLS mode lan (requirement 119). */
export const DEVICE_SETUP_PATH = '/device-setup';

/**
 * Whether this installation offers the page: only Caddy in mode lan serves the root certificate there. Other modes
 * answer 404, and without Caddy (development) the address falls back to the application's HTML.
 */
export async function deviceSetupAvailable(
  fetchFn: typeof fetch = (input, init) => fetch(input, init),
): Promise<boolean> {
  try {
    const response = await fetchFn(`${DEVICE_SETUP_PATH}/opentenancy-root.crt`, {
      method: 'HEAD',
      cache: 'no-store',
    });
    return response.ok && (response.headers.get('Content-Type') ?? '').includes('x509');
  } catch {
    return false;
  }
}
