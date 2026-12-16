import { serviceWorkerEnabled } from './service-worker';

const CHROME =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36';
const ELECTRON =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) OpenTenancy/1.0 Chrome/140.0 Electron/39.0 Safari/537.36';

describe('serviceWorkerEnabled (requirement 117)', () => {
  it('registers the worker in production builds in a browser', () => {
    expect(serviceWorkerEnabled({ mode: 'server' }, CHROME, false)).toBe(true);
  });

  it('never in development, in the local desktop app or in the desktop window on a server', () => {
    expect(serviceWorkerEnabled({ mode: 'server' }, CHROME, true)).toBe(false);
    expect(serviceWorkerEnabled({ mode: 'desktop' }, CHROME, false)).toBe(false);
    expect(serviceWorkerEnabled({ mode: 'server' }, ELECTRON, false)).toBe(false);
  });
});
