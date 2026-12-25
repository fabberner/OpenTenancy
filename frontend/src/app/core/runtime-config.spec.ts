import {
  InstallationUnreachable,
  accountSecurityUrl,
  loadRuntimeConfig,
  parseRuntimeConfig,
} from './runtime-config';

describe('runtime config', () => {
  const authority = 'http://localhost:8180/realms/opentenancy';

  it('loads the configuration without caching', async () => {
    const fetchFn = vi.fn().mockResolvedValue(Response.json({ oidcAuthority: authority }));

    await expect(loadRuntimeConfig(fetchFn)).resolves.toEqual({
      oidcAuthority: authority,
      mode: 'server',
    });
    expect(fetchFn).toHaveBeenCalledWith('config.json', { cache: 'no-store' });
  });

  it('reads the mode of the desktop app (requirement 100)', () => {
    expect(parseRuntimeConfig({ oidcAuthority: 'http://127.0.0.1:5123', mode: 'desktop' })).toEqual(
      {
        oidcAuthority: 'http://127.0.0.1:5123',
        mode: 'desktop',
      },
    );
    expect(parseRuntimeConfig({ oidcAuthority: authority, mode: 'other' }).mode).toBe('server');
  });

  it('fails if the configuration cannot be loaded', async () => {
    const fetchFn = vi.fn().mockResolvedValue(new Response('', { status: 404 }));

    await expect(loadRuntimeConfig(fetchFn)).rejects.toThrow('HTTP 404');
  });

  it('reports an unreachable installation separately (requirement 117)', async () => {
    const offline = vi.fn().mockRejectedValue(new TypeError('Failed to fetch'));
    const proxyError = vi.fn().mockResolvedValue(new Response('', { status: 502 }));
    const notFound = vi.fn().mockResolvedValue(new Response('', { status: 404 }));

    await expect(loadRuntimeConfig(offline)).rejects.toBeInstanceOf(InstallationUnreachable);
    await expect(loadRuntimeConfig(proxyError)).rejects.toBeInstanceOf(InstallationUnreachable);
    await expect(loadRuntimeConfig(notFound)).rejects.not.toBeInstanceOf(InstallationUnreachable);
  });

  it.each([
    null,
    {},
    { oidcAuthority: '' },
    { oidcAuthority: 'localhost:8180' },
    { oidcAuthority: 42 },
  ])('rejects an invalid configuration: %j', (value) => {
    expect(() => parseRuntimeConfig(value)).toThrow('oidcAuthority');
  });
});

describe('accountSecurityUrl (requirement 188, decision 551)', () => {
  it('points to the signing-in page of the Keycloak account, not in the desktop app', () => {
    expect(accountSecurityUrl('https://ot.example/auth/realms/opentenancy/', false)).toBe(
      'https://ot.example/auth/realms/opentenancy/account/account-security/signing-in',
    );
    expect(accountSecurityUrl('https://ot.example//auth///', false)).toBe(
      'https://ot.example//auth/account/account-security/signing-in',
    );
    expect(accountSecurityUrl('http://127.0.0.1:4567', true)).toBeNull();
    expect(accountSecurityUrl('', false)).toBeNull();
  });
});
