import { APP_FILE_LIMIT_BYTES, appFileChannel, handToApp } from './app-files';

describe('files in the apps (decision 353)', () => {
  it('finds no channel in a browser', () => {
    expect(appFileChannel({})).toBeNull();
    expect(appFileChannel({ webkit: { messageHandlers: {} } })).toBeNull();
    expect(appFileChannel({ opentenancyFiles: {} })).toBeNull();
    expect(appFileChannel(undefined)).toBeNull();
  });

  it('finds the channel of the Android and the iOS app', () => {
    const android = { postMessage: vi.fn() };
    const ios = { postMessage: vi.fn() };
    expect(appFileChannel({ opentenancyFiles: android })).toBe(android);
    expect(appFileChannel({ webkit: { messageHandlers: { opentenancyFiles: ios } } })).toBe(ios);
  });

  it('sends name, type and the content in Base64', async () => {
    const channel = { postMessage: vi.fn() };
    await handToApp(channel, new Blob(['Hallo, Welt'], { type: 'text/csv' }), 'leases.csv');
    expect(JSON.parse(channel.postMessage.mock.calls[0][0])).toEqual({
      name: 'leases.csv',
      type: 'text/csv',
      data: btoa('Hallo, Welt'),
    });
  });

  it('encodes binary content larger than one chunk', async () => {
    const channel = { postMessage: vi.fn() };
    const bytes = Uint8Array.from({ length: 70_000 }, (_, i) => i % 256);
    await handToApp(channel, new Blob([bytes], { type: 'application/pdf' }), 'a.pdf');
    const { data } = JSON.parse(channel.postMessage.mock.calls[0][0]) as { data: string };
    expect(Uint8Array.from(atob(data), (c) => c.charCodeAt(0))).toEqual(bytes);
  });

  it('sends only the name of a file above the limit', async () => {
    const channel = { postMessage: vi.fn() };
    const large = { size: APP_FILE_LIMIT_BYTES + 1, type: 'application/zip' } as Blob;
    await handToApp(channel, large, 'datev.zip');
    expect(JSON.parse(channel.postMessage.mock.calls[0][0])).toEqual({
      name: 'datev.zip',
      tooLarge: true,
    });
  });
});
