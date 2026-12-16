import { deviceSetupAvailable } from './device-setup';

describe('deviceSetupAvailable (requirement 119)', () => {
  it('is true only when Caddy serves the root certificate (mode lan)', async () => {
    const lan = vi
      .fn()
      .mockResolvedValue(
        new Response(null, { headers: { 'Content-Type': 'application/x-x509-ca-cert' } }),
      );
    const other = vi.fn().mockResolvedValue(new Response(null, { status: 404 }));
    const development = vi
      .fn()
      .mockResolvedValue(
        new Response('<html></html>', { headers: { 'Content-Type': 'text/html' } }),
      );

    expect(await deviceSetupAvailable(lan)).toBe(true);
    expect(lan).toHaveBeenCalledWith('/device-setup/opentenancy-root.crt', {
      method: 'HEAD',
      cache: 'no-store',
    });
    expect(await deviceSetupAvailable(other)).toBe(false);
    expect(await deviceSetupAvailable(development)).toBe(false);
    expect(await deviceSetupAvailable(vi.fn().mockRejectedValue(new TypeError('offline')))).toBe(
      false,
    );
  });
});
