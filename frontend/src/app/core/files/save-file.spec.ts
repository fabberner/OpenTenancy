import { openFile, saveFile } from './save-file';

describe('saveFile and openFile', () => {
  const app = globalThis as { opentenancyFiles?: unknown };

  beforeEach(() => {
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/1');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
  });

  afterEach(() => {
    delete app.opentenancyFiles;
    vi.restoreAllMocks();
  });

  it('downloads with a link and opens a tab in the browser', () => {
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    const open = vi.spyOn(window, 'open').mockReturnValue(null);

    saveFile(new Blob(['x']), 'leases.csv');
    openFile(new Blob(['x'], { type: 'application/pdf' }), 'contract.pdf');

    expect(click).toHaveBeenCalledOnce();
    expect(open).toHaveBeenCalledWith('blob:http://localhost/1', '_blank', 'noopener');
  });

  it('hands both to the app, without a link or a tab', async () => {
    const postMessage = vi.fn();
    app.opentenancyFiles = { postMessage };
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click');
    const open = vi.spyOn(window, 'open');

    saveFile(new Blob(['a;b'], { type: 'text/csv' }), 'leases.csv');
    openFile(new Blob(['%PDF'], { type: 'application/pdf' }), 'contract.pdf');

    await vi.waitFor(() => expect(postMessage).toHaveBeenCalledTimes(2));
    expect(postMessage.mock.calls.map(([m]) => (JSON.parse(m) as { name: string }).name)).toEqual([
      'leases.csv',
      'contract.pdf',
    ]);
    expect(click).not.toHaveBeenCalled();
    expect(open).not.toHaveBeenCalled();
  });
});
