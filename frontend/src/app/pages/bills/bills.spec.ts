import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  BillResponse,
  attachBillDocument,
  CostTypeResponse,
  createBill,
  getBill,
  getProperty,
  linkBillPayment,
  listBillPaymentSuggestions,
  listBills,
  listCostTypes,
  listProperties,
  listUnits,
  updateBill,
  voidBill,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notify } from '../../core/notify';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BillDialog, BillDialogData } from './bill-dialog';
import { BillPaymentDialog } from './bill-payment-dialog';
import { BillsPage } from './bills-page';
import { PaperlessStatus } from '../paperless/paperless-status';

/** A connection to Paperless-ngx at paperless.example, or none. */
function paperlessStatus(connected: boolean) {
  return {
    provide: PaperlessStatus,
    useValue: {
      connected: () => connected,
      documentLink: (id: number) =>
        connected ? `https://paperless.example/documents/${id}/details` : null,
    },
  };
}

const costType = (overrides: Partial<CostTypeResponse>): CostTypeResponse => ({
  id: 13,
  code: 'BETRKV_13_INSURANCE',
  name: 'Versicherung',
  apportionableByDefault: true,
  defaultAllocationKey: 'AREA',
  active: true,
  expenseGroup: 'OPERATING',
  taxCategory: 'OPERATING_COSTS',
  apportionableGroup: true,
  version: 0,
  ...overrides,
});
const costTypes = [
  costType({}),
  costType({
    id: 19,
    code: 'SMOKE_DETECTOR_RENTAL',
    name: 'Rauchmeldermiete',
    apportionableByDefault: false,
  }),
  costType({
    id: 30,
    code: 'MAINTENANCE',
    name: 'Instandhaltung',
    apportionableByDefault: false,
    expenseGroup: 'MAINTENANCE',
    taxCategory: 'MAINTENANCE',
    apportionableGroup: false,
  }),
];
const bill: BillResponse = {
  id: 5,
  propertyId: 7,
  propertyName: 'Lindenhof',
  vendorContactId: 3,
  vendorName: 'Musterhaus Versicherung AG',
  costTypeId: 13,
  costTypeName: 'Versicherung',
  invoiceNumber: 'V-778',
  invoiceDate: '2026-06-15',
  servicePeriodFrom: '2026-07-01',
  servicePeriodTo: '2027-06-30',
  grossAmount: 1460,
  apportionableAmount: 1460,
  status: 'RECORDED',
  possibleDuplicate: true,
  documentId: 31,
  version: 2,
};

describe('BillsPage', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  const notify = { error: vi.fn() };

  async function render(canEdit = true, url?: string, connected = false) {
    dialog.open.mockReset();
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    notify.error.mockReset();
    api = {
      invoke: vi.fn((fn: unknown, params?: { id?: number }) => {
        if (fn === getBill)
          return params?.id === bill.id ? Promise.resolve(bill) : Promise.reject(new Error('404'));
        if (fn === listBills)
          return Promise.resolve({
            items: [{ ...bill, paperlessDocumentId: 12 }],
            page: 0,
            size: 20,
            totalItems: 1,
          });
        if (fn === listProperties)
          return Promise.resolve({
            items: [{ id: 7, name: 'Lindenhof' }],
            page: 0,
            size: 100,
            totalItems: 1,
          });
        if (fn === listCostTypes) return Promise.resolve(costTypes);
        return Promise.resolve(bill);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [BillsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
        { provide: Notify, useValue: notify },
        paperlessStatus(connected),
        {
          provide: CurrentUserService,
          useValue: {
            userId: () => 1,
            canEditAccounting: () => canEdit,
            canExportReports: () => canEdit,
            canReadFinances: () => false,
            canEditMasterData: () => false,
            canExportDatev: () => false,
          },
        },
      ],
    }).compileComponents();
    if (url) {
      await TestBed.inject(Router).navigateByUrl(url);
    }
    const fixture = TestBed.createComponent(BillsPage);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 350));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists recorded bills with service period and marks possible duplicates', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listBills, {
      page: 0,
      size: 20,
      sort: 'invoiceDate,desc',
      status: 'RECORDED',
    });
    const row = byTestId('bill-5')?.textContent;
    expect(row).toContain('Musterhaus Versicherung AG');
    expect(row).toContain('V-778');
    expect(row).toContain('€1,460.00');
    expect(byTestId('bill-duplicate-5')).not.toBeNull();
    // Requirement 189: the service period is the second line of the cost type, not a column of its own.
    expect(byTestId('bill-period-5')).not.toBeNull();
    expect(byTestId('bills')?.querySelector('thead')?.textContent).not.toContain('Service period');
  });

  it('opens the dialog with properties and cost types', async () => {
    const { fixture, byTestId } = await render();
    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });

    byTestId('bill-add')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(BillDialog, {
      data: { properties: [{ id: 7, name: 'Lindenhof' }], costTypes, bill: undefined },
    });
  });

  it('voids a bill after confirmation', async () => {
    const { fixture, byTestId } = await render();
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });

    byTestId('bill-actions-5')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="bill-void"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(voidBill, { id: 5, body: { version: 2 } });
  });

  it('opens the bill of a document link once and removes the parameter (requirement 170)', async () => {
    await render(true, '/?bill=5');

    expect(api.invoke).toHaveBeenCalledWith(getBill, { id: 5 });
    expect(dialog.open).toHaveBeenCalledWith(BillDialog, {
      data: { properties: [{ id: 7, name: 'Lindenhof' }], costTypes, bill },
    });
    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('names a bill of a link that cannot be loaded', async () => {
    await render(true, '/?bill=99');

    expect(notify.error).toHaveBeenCalledWith('The data could not be loaded.');
    expect(dialog.open).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('opens no bill of a link for users who may not change bills', async () => {
    await render(false, '/?bill=5');

    expect(api.invoke).not.toHaveBeenCalledWith(getBill, expect.anything());
    expect(dialog.open).not.toHaveBeenCalled();
    expect(TestBed.inject(Router).url).toBe('/');
  });

  it('offers no changes to readers', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('bill-add')).toBeNull();
    expect(byTestId('bill-actions-5')).toBeNull();
    expect(byTestId('bill-document-5')).not.toBeNull();
  });

  it('opens a bill filed from Paperless-ngx there, also for readers (requirement 218)', async () => {
    const { fixture, byTestId } = await render(false, undefined, true);

    byTestId('bill-actions-5')!.click();
    await fixture.whenStable();
    expect(document.querySelector('[data-testid="bill-paperless-5"]')?.getAttribute('href')).toBe(
      'https://paperless.example/documents/12/details',
    );
    expect(document.querySelector('[data-testid="bill-edit"]')).toBeNull();
  });
});

describe('BillDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: BillDialogData, connected = false) {
    dialogRef.close.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getProperty)
          return Promise.resolve({ id: 7, buildings: [{ id: 1, name: 'Haus A' }] });
        if (fn === listUnits) return Promise.resolve([{ id: 21, name: 'WE 01' }]);
        if (fn === attachBillDocument) return Promise.resolve({ id: 5, documentId: 44 });
        return Promise.resolve({ id: 5 });
      }),
    };
    await TestBed.configureTestingModule({
      imports: [BillDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
        provideRouter([]),
        paperlessStatus(connected),
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BillDialog);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const element = fixture.nativeElement as HTMLElement;
    const submit = async () => {
      element.querySelector<HTMLElement>('[data-testid="bill-save"]')!.click();
      await fixture.whenStable();
    };
    return { fixture, form, submit };
  }

  const properties = [{ id: 7, name: 'Lindenhof' }];

  it('records a bill with unit scope; the apportionable amount follows the gross amount', async () => {
    const { form, submit } = await render({ properties, costTypes });

    form.patchValue({
      scope: 'u21',
      vendor: { id: 3, displayName: 'Musterhaus' },
      costTypeId: 13,
      invoiceNumber: ' V-1 ',
      invoiceDate: '2026-06-15',
      servicePeriodFrom: '2026-07-01',
      servicePeriodTo: '2027-06-30',
      grossAmount: 1460,
    });
    expect(form.value.apportionableAmount).toBe(1460);
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createBill, {
      body: {
        propertyId: 7,
        unitId: 21,
        vendorContactId: 3,
        costTypeId: 13,
        invoiceNumber: 'V-1',
        invoiceDate: '2026-06-15',
        servicePeriodFrom: '2026-07-01',
        servicePeriodTo: '2027-06-30',
        grossAmount: 1460,
        apportionableAmount: 1460,
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 5 });
  });

  it('takes the values of a Paperless invoice and names where they come from', async () => {
    // Requirement 165: the hand example of the stand-in invoice.
    const { fixture, form } = await render({
      properties,
      costTypes,
      propertyId: 7,
      prefill: {
        invoiceNumber: 'HS-2026-117',
        invoiceDate: '2026-11-28',
        grossAmount: 357,
        vendor: { id: 3, displayName: 'Hausmeisterservice Schmidt GmbH' },
        costTypeId: 13,
        amountNotTaken: undefined,
        sources: { invoiceNumber: 'paperless', grossAmount: 'paperless', vendor: 'suggested' },
      },
    });
    fixture.detectChanges();
    expect(form.getRawValue()).toEqual(
      expect.objectContaining({
        propertyId: 7,
        invoiceNumber: 'HS-2026-117',
        invoiceDate: '2026-11-28',
        grossAmount: 357,
        apportionableAmount: 357,
        costTypeId: 13,
        vendor: { id: 3, displayName: 'Hausmeisterservice Schmidt GmbH' },
      }),
    );
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="bill-prefill-hint"]')).not.toBeNull();
    expect(element.textContent).toContain('From Paperless-ngx');
    expect(element.textContent).toContain('Suggested');
  });

  it('names an amount of Paperless that was not taken over', async () => {
    const { fixture } = await render({
      properties,
      costTypes,
      prefill: { amountNotTaken: 'USD120.00', sources: {} },
    });
    fixture.detectChanges();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[data-testid="bill-prefill-amount"]')
        ?.textContent,
    ).toContain('USD120.00');
  });

  it('names the custom fields to set up in Paperless-ngx (requirement 218)', async () => {
    const { fixture } = await render({
      properties,
      costTypes,
      prefill: { invoiceNumber: 'HS-2026-117', missingFields: ['Betrag'], sources: {} },
    });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(
      element.querySelector('[data-testid="bill-paperless-missing-fields"]')?.textContent,
    ).toContain('Set up the custom field “Betrag” in Paperless-ngx');
    TestBed.resetTestingModule();

    const both = await render({
      properties,
      costTypes,
      prefill: { missingFields: ['Rechnungsnummer', 'Betrag'], sources: {} },
    });
    both.fixture.detectChanges();
    expect(
      (both.fixture.nativeElement as HTMLElement).querySelector(
        '[data-testid="bill-paperless-missing-fields"]',
      )?.textContent,
    ).toContain('custom fields “Rechnungsnummer” and “Betrag”');
    TestBed.resetTestingModule();

    const none = await render({
      properties,
      costTypes,
      prefill: { missingFields: [], sources: {} },
    });
    expect(
      (none.fixture.nativeElement as HTMLElement).querySelector(
        '[data-testid="bill-paperless-missing-fields"]',
      ),
    ).toBeNull();
  });

  it('links a bill filed from Paperless-ngx only while a connection exists (requirement 218)', async () => {
    const filed = { ...bill, paperlessDocumentId: 12 };
    const { fixture } = await render({ properties, costTypes, bill: filed }, true);
    expect(
      (fixture.nativeElement as HTMLElement)
        .querySelector('[data-testid="bill-open-paperless"]')
        ?.getAttribute('href'),
    ).toBe('https://paperless.example/documents/12/details');
    TestBed.resetTestingModule();

    const offline = await render({ properties, costTypes, bill: filed }, false);
    expect(
      (offline.fixture.nativeElement as HTMLElement).querySelector(
        '[data-testid="bill-open-paperless"]',
      ),
    ).toBeNull();
  });

  it('suggests 0 as apportionable amount for cost types that are not apportionable', async () => {
    const { form } = await render({ properties, costTypes });

    form.patchValue({ grossAmount: 120, costTypeId: 19 });

    expect(form.value.apportionableAmount).toBe(0);
  });

  it('locks the apportionable amount at 0 for landlord expenses', async () => {
    // Requirement 067: maintenance is never passed on to tenants.
    const { form } = await render({ properties, costTypes });

    form.patchValue({ grossAmount: 1200, costTypeId: 30 });
    expect(form.controls['apportionableAmount'].disabled).toBe(true);
    expect(form.getRawValue().apportionableAmount).toBe(0);

    form.patchValue({ costTypeId: 13 });
    expect(form.controls['apportionableAmount'].enabled).toBe(true);
  });

  it('rejects amounts out of order and a half service period', async () => {
    const { form, submit } = await render({ properties, costTypes });

    form.patchValue({
      costTypeId: 13,
      invoiceDate: '2026-06-15',
      grossAmount: 100,
      apportionableAmount: 120,
      servicePeriodFrom: '2026-01-01',
    });
    await submit();

    expect(api.invoke).not.toHaveBeenCalledWith(createBill, expect.anything());
    expect(form.get('apportionableAmount')?.hasError('atMostGross')).toBe(true);
    expect(form.get('servicePeriodTo')?.hasError('required')).toBe(true);
  });

  it('attaches the chosen document after saving and keeps the version', async () => {
    const { fixture, submit } = await render({ properties, costTypes, bill });
    const file = new File(['%PDF'], 'rechnung.pdf', { type: 'application/pdf' });
    (fixture.componentInstance as unknown as { file: { set(f: File): void } }).file.set(file);
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateBill, {
      id: 5,
      body: expect.objectContaining({ documentId: 31, version: 2, vendorContactId: 3 }),
    });
    expect(api.invoke).toHaveBeenCalledWith(attachBillDocument, { id: 5, body: { file } });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 5, documentId: 44 });
  });
});

describe('BillPaymentDialog', () => {
  it('links the chosen suggestion', async () => {
    const dialogRef = { close: vi.fn() };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listBillPaymentSuggestions
          ? Promise.resolve([
              {
                paymentId: 9,
                bookingDate: '2026-07-02',
                amount: 1460,
                counterpartyName: 'Versicherung',
                amountMatches: true,
                ibanMatches: true,
              },
            ])
          : Promise.resolve({ id: 5 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [BillPaymentDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: bill },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BillPaymentDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.textContent).toContain('IBAN of the vendor');
    element.querySelector<HTMLElement>('[data-testid="bill-payment-9"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(linkBillPayment, {
      id: 5,
      body: { paymentId: 9, version: 2 },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 5 });
  });
});
