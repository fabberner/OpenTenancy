import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  BulkRunItemResponse,
  BulkRunResponse,
  getBulkRun,
  listBulkRunItems,
  previewBulkRun,
  retryBulkRunItem,
  startBulkRun,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { bulkCode, bulkDetails, bulkLink } from './bulk';
import { BulkDialog } from './bulk-dialog';
import { BulkRunPage } from './bulk-run-page';

const run: BulkRunResponse = {
  id: 4,
  kind: 'INDEX_INCREASES',
  parameters: {},
  status: 'PREVIEW',
  createdAt: '2026-11-19T09:00:00Z',
  counts: { total: 2, pending: 1, done: 0, skipped: 1, failed: 0 },
  letters: { de: 0, en: 0 },
  version: 0,
};

const items: BulkRunItemResponse[] = [
  {
    id: 11,
    targetType: 'LEASE',
    targetId: 2,
    label: 'M-000002 · Wohnanlage Lindenhof · WE 02',
    status: 'PENDING',
    details: { currentBaseRent: '610.00', newBaseRent: '731.41', effectiveDate: '2027-01-01' },
  },
  {
    id: 12,
    targetType: 'LEASE',
    targetId: 6,
    label: 'M-000006 · Wohnanlage Lindenhof · WE 11',
    status: 'SKIPPED',
    resultCode: 'RENT_INCREASE_OPEN',
    details: {},
  },
];

describe('bulk runs', () => {
  const t = (key: string, params?: Record<string, unknown>) =>
    params ? `${key} ${JSON.stringify(params)}` : key === 'bulk.codes.UNKNOWN' ? key : `«${key}»`;

  it('formats the details, reasons and links of items', () => {
    expect(bulkDetails(items[0], t, 'en')).toBe(
      '€610.00 → €731.41 · bulk.details.effective {"date":"01/01/2027"}',
    );
    // Requirement 217: letters per language and the law of a property outside Germany.
    expect(
      bulkDetails(
        { ...items[0], details: { lettersDe: '2', lettersEn: '1', jurisdiction: 'AT' } },
        t,
        'en',
      ),
    ).toBe('bulk.details.letterLanguages {"german":2,"english":1} · «bulk.details.foreignLaw»');
    expect(bulkCode('RENT_INCREASE_OPEN', t)).toBe('«bulk.codes.RENT_INCREASE_OPEN»');
    expect(bulkCode('UNKNOWN', t)).toBe('bulk.codes.other {"code":"UNKNOWN"}');
    expect(bulkLink(items[0])).toEqual(['/leases', 2]);
    expect(bulkLink({ ...items[0], targetType: 'PROPERTY', resultId: 9 })).toEqual([
      '/accounting/statements',
      9,
    ]);
    expect(bulkLink({ ...items[0], targetType: 'RENT_INCREASE' })).toBeNull();
    expect(
      bulkLink({ ...items[0], targetType: 'RENT_INCREASE', details: { leaseId: '2' } }),
    ).toEqual(['/leases', 2]);
  });

  it('previews with the entered parameters and starts the run', async () => {
    const close = vi.fn();
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === previewBulkRun
            ? run
            : fn === listBulkRunItems
              ? { items, page: 0, size: 100, totalItems: 2 }
              : { ...run, status: 'QUEUED' },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [BulkDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { kind: 'RECORD_INCREASE_RECEIPT', selection: [7] } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BulkDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    const date = byTestId('bulk-receivedDate') as HTMLInputElement;
    date.value = '2026-11-20';
    date.dispatchEvent(new Event('input'));
    byTestId('bulk-preview')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(previewBulkRun, {
      body: {
        kind: 'RECORD_INCREASE_RECEIPT',
        parameters: { receivedDate: '2026-11-20' },
        selection: [7],
      },
    });
    const preview = byTestId('bulk-preview-items')!.textContent!;
    expect(preview).toContain('M-000002');
    expect(preview).toContain('€610.00 → €731.41');
    expect(preview).toContain('Already has an open rent increase');
    expect(byTestId('bulk-preview-summary')!.textContent).toContain(
      '1 will be processed, 1 skipped',
    );

    byTestId('bulk-start')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(startBulkRun, { id: 4, body: { version: 0 } });
    expect(close).toHaveBeenCalledWith(expect.objectContaining({ status: 'QUEUED' }));
  });

  it('warns before letters that refer to German law outside Germany (requirement 217)', async () => {
    const foreign: BulkRunItemResponse = {
      id: 21,
      targetType: 'STATEMENT_RUN',
      targetId: 3,
      label: 'Wien, Mariahilfer Straße 1 · 2025',
      status: 'PENDING',
      details: { statements: '3', jurisdiction: 'AT' },
    };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === previewBulkRun
            ? { ...run, kind: 'STATEMENT_SENDING', counts: { ...run.counts, skipped: 0 } }
            : { items: [foreign], page: 0, size: 100, totalItems: 1 },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [BulkDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: { kind: 'STATEMENT_SENDING', selection: [3] } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        provideRouter([]),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BulkDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    byTestId('bulk-preview')!.click();
    await fixture.whenStable();

    expect(byTestId('bulk-foreign-law')!.textContent).toContain(
      '1 items concern properties outside Germany',
    );
    expect(byTestId('bulk-preview-items')!.textContent).toContain('refers to German law');
    expect((byTestId('bulk-start') as HTMLButtonElement).disabled).toBe(false);
  });

  it('shows the progress and retries a failed item', async () => {
    const failed: BulkRunItemResponse = {
      ...items[0],
      status: 'FAILED',
      resultCode: 'RENT_INCREASE_STATUS',
    };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === getBulkRun
            ? {
                ...run,
                kind: 'INCREASE_LETTERS',
                status: 'DONE',
                startedByName: 'Mia Manager',
                startedAt: '2026-11-19T09:01:00Z',
                counts: { total: 2, pending: 0, done: 1, skipped: 0, failed: 1 },
                letters: { de: 12, en: 2 },
              }
            : fn === listBulkRunItems
              ? { items: [failed], page: 0, size: 20, totalItems: 1 }
              : failed,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [BulkRunPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        { provide: CurrentUserService, useValue: { canRunBulk: () => true } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BulkRunPage);
    fixture.componentRef.setInput('id', '4');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    expect(byTestId('bulk-status')!.textContent).toContain('Done');
    expect(byTestId('bulk-counts')!.textContent).toContain('1 done, 0 skipped, 1 failed');
    expect(byTestId('bulk-letters')!.textContent).toContain('Letters: 12 in German, 2 in English');
    expect(byTestId('bulk-stop')).toBeNull();
    expect(byTestId('bulk-document')).not.toBeNull();
    expect(byTestId('bulk-item-11')!.textContent).toContain('Not possible in the current status');

    byTestId('bulk-retry-11')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(retryBulkRunItem, { id: 4, itemId: 11 });
  });
});
