import { offlineTexts, showOfflinePage } from './offline-page';

describe('offline page (requirement 117)', () => {
  it('reads its texts from the translations', () => {
    expect(offlineTexts({ offline: { title: 'A', text: 'B', retry: 'C' } })).toEqual({
      title: 'A',
      text: 'B',
      retry: 'C',
    });
    expect(offlineTexts({ offline: { title: 'A' } })).toBeNull();
    expect(offlineTexts(null)).toBeNull();
  });

  it('replaces the page and loads it again on "Try again"', async () => {
    const doc = document.implementation.createHTMLDocument();
    doc.body.innerHTML = '<ot-root></ot-root>';
    const fetchFn = vi
      .fn()
      .mockResolvedValue(
        Response.json({ offline: { title: 'No connection', text: 'Check it.', retry: 'Retry' } }),
      );
    const reload = vi.fn();

    await showOfflinePage(doc, fetchFn, reload);

    expect(doc.querySelector('ot-root')).toBeNull();
    expect(doc.querySelector('h1')?.textContent).toBe('No connection');
    doc.querySelector<HTMLButtonElement>('[data-testid="offline-retry"]')?.click();
    expect(reload).toHaveBeenCalled();
  });

  it('still explains itself when the translations cannot be loaded', async () => {
    const doc = document.implementation.createHTMLDocument();
    await showOfflinePage(doc, vi.fn().mockRejectedValue(new TypeError('offline')), vi.fn());

    expect(doc.querySelector('h1')?.textContent).toBe('No connection to your installation');
  });
});
