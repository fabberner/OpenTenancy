import { TestBed } from '@angular/core/testing';

import {
  Api,
  PaperlessExportResponse,
  getCurrentPaperlessExport,
  retryPaperlessExport,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PaperlessExportProgress } from './paperless-export-progress';

describe('PaperlessExportProgress', () => {
  async function render(current: PaperlessExportResponse | undefined) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(fn === retryPaperlessExport ? { ...current, open: 1, failed: 0 } : current),
      ),
    };
    TestBed.configureTestingModule({
      imports: [PaperlessExportProgress, translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    });
    const fixture = TestBed.createComponent(PaperlessExportProgress);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, byTestId };
  }

  it('shows nothing without an export', async () => {
    const { api, byTestId } = await render(undefined);
    expect(api.invoke).toHaveBeenCalledWith(getCurrentPaperlessExport);
    expect(byTestId('paperless-export-progress')).toBeNull();
  });

  it('shows the progress of a running export', async () => {
    const { byTestId } = await render({
      id: 1,
      bulk: false,
      total: 12,
      open: 9,
      sent: 3,
      failed: 0,
      skipped: 2,
      failures: [],
    });
    expect(byTestId('paperless-export-progress')?.textContent).toContain('3 of 10');
  });

  it('lists the failed documents with "Try again"', async () => {
    const { fixture, api, byTestId } = await render({
      id: 4,
      bulk: false,
      total: 2,
      open: 0,
      sent: 1,
      failed: 1,
      skipped: 0,
      finishedAt: '2026-12-05T22:00:00Z',
      failures: [{ documentId: 9, fileName: 'Scan.pdf', problem: 'NOT_CONSUMED' }],
    });
    expect(byTestId('paperless-export-result')?.textContent).toContain('1 sent, 1 failed');
    expect(byTestId('paperless-export-failures')?.textContent).toContain(
      'Scan.pdf – Paperless-ngx could not read the file',
    );

    byTestId('paperless-export-retry')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(retryPaperlessExport, { id: 4 });
  });
});
