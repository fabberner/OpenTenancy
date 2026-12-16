import { describe, expect, it, vi } from 'vitest';

import { probe } from '../src/probe';

describe('address check (requirement 120)', () => {
  it('reads the version and the origin of the login', async () => {
    const get = vi.fn(async (url: string) =>
      url.endsWith('/version')
        ? { status: 200, data: { version: '2026.12.0' } }
        : {
            status: 200,
            data: '{"oidcAuthority":"https://login.example/realms/opentenancy"}',
          },
    );
    expect(await probe('https://a.example', get)).toEqual({
      ok: true,
      version: '2026.12.0',
      authority: 'https://login.example',
    });
    expect(get).toHaveBeenCalledWith('https://a.example/api/v1/system/version');
  });

  it('tells a server that is not OpenTenancy from one that cannot be reached', async () => {
    expect(
      await probe('https://a.example', async () => ({ status: 404, data: 'Not found' })),
    ).toEqual({
      ok: false,
      reason: 'not-opentenancy',
    });
    expect(
      await probe('https://a.example', async () => {
        throw new Error('certificate not trusted');
      }),
    ).toEqual({ ok: false, reason: 'unreachable' });
  });

  it('works without config.json (login on the same origin)', async () => {
    const get = vi.fn(async (url: string) => {
      if (url.endsWith('/version')) {
        return { status: 200, data: { version: '1' } };
      }
      throw new Error('gone');
    });
    expect(await probe('https://a.example', get)).toEqual({ ok: true, version: '1' });
  });
});
