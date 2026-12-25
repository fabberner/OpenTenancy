import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import {
  Api,
  ClientResponse,
  PreviewResponse,
  createDatevClient,
  createDatevExport,
  listDatevAccounts,
  listDatevClients,
  listDatevExports,
  listProperties,
  previewDatevExport,
  saveDatevAccounts,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DatevClientDialog } from './datev-client-dialog';
import { DatevPage, slotLabel } from './datev-page';

const client: ClientResponse = {
  id: 3,
  name: 'Lindenhof',
  consultantNumber: 1001,
  clientNumber: 4711,
  chartOfAccounts: 'SKR04',
  accountLength: 4,
  fiscalYearStartMonth: 1,
  debtorRangeStart: 10000,
  creditorRangeStart: 70000,
  propertyIds: [],
  version: 0,
};
const preview: PreviewResponse = {
  counts: { CHARGE: 2, LEASE_PAYMENT: 1 },
  postingCount: 3,
  totalAmount: 2000,
  missing: [{ kind: 'RENT_COMPONENT', key: 'BASE_RENT' }],
  warnings: [{ code: 'COMMERCIAL_LEASES', params: { count: '1' } }],
  newDebtors: 1,
  newCreditors: 0,
};

describe('DATEV export', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };

  it('labels mapping slots by kind and key or name', () => {
    const t = (key: string) =>
      (
        ({
          'datev.kinds.RENT_COMPONENT': 'Revenue',
          'datev.keys.BASE_RENT': 'Base rent',
          'datev.kinds.COST_TYPE': 'Expense',
          'datev.kinds.CASH': 'Cash',
        }) as Record<string, string>
      )[key] ?? key;
    expect(slotLabel({ kind: 'RENT_COMPONENT', key: 'BASE_RENT' }, t)).toBe('Revenue: Base rent');
    expect(slotLabel({ kind: 'COST_TYPE', key: '7', label: 'Hauswart' }, t)).toBe(
      'Expense: Hauswart',
    );
    expect(slotLabel({ kind: 'CASH', key: '' }, t)).toBe('Cash');
  });

  async function renderPage(current: PreviewResponse, exports: readonly unknown[] = []) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listDatevClients
            ? [client]
            : fn === listProperties
              ? { items: [] }
              : fn === listDatevExports
                ? exports
                : fn === listDatevAccounts
                  ? [{ kind: 'RENT_COMPONENT', key: 'BASE_RENT', accountNumber: 4105 }]
                  : fn === previewDatevExport
                    ? current
                    : fn === createDatevExport
                      ? new Blob(['zip'])
                      : [],
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [DatevPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DatevPage);
    await fixture.whenStable();
    const page = fixture.componentInstance as unknown as {
      fromMonth: { set(v: string): void };
      toMonth: { set(v: string): void };
      loadPreview(): Promise<void>;
      export(): Promise<void>;
      saveAccounts(): Promise<void>;
    };
    const element = fixture.nativeElement as HTMLElement;
    return { fixture, api, page, element };
  }

  it('previews a period, shows missing accounts and blocks the export', async () => {
    const { fixture, api, page, element } = await renderPage(preview);
    page.fromMonth.set('2027-03');
    page.toMonth.set('2027-03');
    await page.loadPreview();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(previewDatevExport, {
      id: 3,
      from: '2027-03-01',
      to: '2027-03-31',
    });
    expect(element.querySelector('[data-testid="datev-posting-count"]')?.textContent).toContain(
      '3 postings',
    );
    expect(element.querySelector('[data-testid="datev-missing"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="datev-warning-COMMERCIAL_LEASES"]')).not.toBeNull();
    expect(
      (element.querySelector('[data-testid="datev-export"]') as HTMLButtonElement).disabled,
    ).toBe(true);
  });

  it('shows the exports so far as a table on the card surface', async () => {
    const { element } = await renderPage(preview, [
      {
        id: 9,
        periodFrom: '2027-03-01',
        periodTo: '2027-03-31',
        postingCount: 3,
        totalAmount: 2000,
        exportedAt: '2027-04-02T08:00:00Z',
        exportedBy: 'Anna Accountant',
      },
    ]);
    const table = element.querySelector('[data-testid="datev-history"]')!;
    expect(table.classList).toContain('ot-table');
    expect(table.querySelectorAll('tbody tr')).toHaveLength(1);
    expect(table.textContent).toContain('Anna Accountant');
  });

  it('exports the ZIP and saves the account mapping', async () => {
    // Only the object URL functions are replaced; the router still needs the URL class.
    const createObjectURL = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:datev');
    const revokeObjectURL = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const click = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    const { api, page } = await renderPage({ ...preview, missing: [] });
    page.fromMonth.set('2027-01');
    page.toMonth.set('2027-03');

    await page.export();
    expect(api.invoke).toHaveBeenCalledWith(createDatevExport, {
      id: 3,
      body: { from: '2027-01-01', to: '2027-03-31' },
    });
    expect(createObjectURL).toHaveBeenCalledWith(expect.any(Blob));
    expect((click.mock.contexts[0] as HTMLAnchorElement).download).toBe(
      'DATEV_1001_4711_2027-01-01_2027-03-31.zip',
    );
    createObjectURL.mockRestore();
    revokeObjectURL.mockRestore();

    await page.saveAccounts();
    expect(api.invoke).toHaveBeenCalledWith(saveDatevAccounts, {
      id: 3,
      body: [{ kind: 'RENT_COMPONENT', key: 'BASE_RENT', accountNumber: 4105 }],
    });
  });

  it('creates a client from the dialog', async () => {
    const ref = { close: vi.fn() };
    const api = { invoke: vi.fn().mockResolvedValue(client) };
    await TestBed.configureTestingModule({
      imports: [DatevClientDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useValue: { properties: [{ id: 7, name: 'Lindenhof' }] } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DatevClientDialog);
    await fixture.whenStable();
    const dialog = fixture.componentInstance as unknown as {
      form: { patchValue(v: unknown): void };
      save(): Promise<void>;
    };
    dialog.form.patchValue({ name: ' Lindenhof ', consultantNumber: 1001, clientNumber: 4711 });
    await dialog.save();

    expect(api.invoke).toHaveBeenCalledWith(createDatevClient, {
      body: expect.objectContaining({
        name: 'Lindenhof',
        consultantNumber: 1001,
        clientNumber: 4711,
        chartOfAccounts: 'SKR04',
        propertyIds: [],
      }),
    });
    expect(ref.close).toHaveBeenCalledWith(true);
  });
});
