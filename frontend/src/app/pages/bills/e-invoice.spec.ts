import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import {
  Api,
  CostTypeResponse,
  createBankAccount,
  createBill,
  createContactAddress,
  EInvoiceProposalResponse,
  getProperty,
  listUnits,
  readEInvoice,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BillDialog, BillDialogData } from './bill-dialog';
import { eInvoicePrefill, maybeEInvoice, readEInvoiceFile, splitStreet } from './e-invoice';

/** The KoSIT test invoice 01.01a as the backend reads it (requirement 182). */
const proposal: EInvoiceProposalResponse = {
  typeCode: '380',
  creditNote: false,
  invoiceNumber: '123456XX',
  invoiceDate: '2016-04-04',
  seller: {
    name: 'Glanz Gebäudereinigung GmbH',
    vatId: 'DE 123456789',
    street: 'Lieferantenstraße 20',
    zip: '80333',
    city: 'München',
    country: 'DE',
    ibans: ['DE79000000001234567890'],
  },
  lines: [
    { name: 'Treppenhausreinigung', netAmount: 288.79, vatPercent: 7, labour: false },
    {
      name: 'Monteurstunde',
      quantity: 1,
      unit: 'HUR',
      netAmount: 26.07,
      vatPercent: 7,
      labour: true,
    },
  ],
  taxBasis: 314.86,
  vatTotal: 22.04,
  grandTotal: 336.9,
  grossAmount: 336.9,
  laborCost: 27.89,
  propertyId: 7,
  propertySource: 'TICKET',
  ticketId: 12,
  ticketReference: 'T-000012',
  costTypeId: 13,
  costTypeSource: 'CONTRACT',
  serviceContractId: 4,
  warnings: [],
};

const costTypes: CostTypeResponse[] = [
  {
    id: 13,
    code: 'BETRKV_09_BUILDING_CLEANING',
    name: 'Gebäudereinigung',
    apportionableByDefault: true,
    defaultAllocationKey: 'AREA',
    active: true,
    expenseGroup: 'OPERATING',
    taxCategory: 'OPERATING_COSTS',
    apportionableGroup: true,
    version: 0,
  },
];

describe('e-invoice helpers', () => {
  it('recognizes candidate files by name or type', () => {
    expect(maybeEInvoice({ name: 'rechnung.XML' })).toBe(true);
    expect(maybeEInvoice({ name: 'scan', type: 'application/pdf' })).toBe(true);
    expect(maybeEInvoice({ name: 'foto.jpg', type: 'image/jpeg' })).toBe(false);
  });

  it('splits street and house number', () => {
    expect(splitStreet('Lieferantenstraße 20')).toEqual({
      street: 'Lieferantenstraße',
      houseNumber: '20',
    });
    expect(splitStreet('Am Markt 3a')).toEqual({ street: 'Am Markt', houseNumber: '3a' });
    expect(splitStreet('Postfach')).toEqual({ street: 'Postfach' });
  });

  it('prefills the bill from the proposal and marks read and suggested values', () => {
    expect(eInvoicePrefill(proposal)).toEqual({
      invoiceNumber: '123456XX',
      invoiceDate: '2016-04-04',
      grossAmount: 336.9,
      laborCost: 27.89,
      costTypeId: 13,
      ticketId: 12,
      serviceContractId: 4,
      sources: {
        invoiceNumber: 'eInvoice',
        invoiceDate: 'eInvoice',
        grossAmount: 'eInvoice',
        propertyId: 'suggested',
        costTypeId: 'suggested',
      },
    });
  });

  it('gives null for files that are no e-invoice and passes other errors on', async () => {
    const notReadable = new HttpErrorResponse({
      status: 400,
      error: { errors: [{ field: 'file', code: 'EInvoice' }] },
    });
    const api = { invoke: vi.fn(() => Promise.reject(notReadable)) } as unknown as Api;
    expect(await readEInvoiceFile(api, new Blob(['x']))).toBeNull();

    const failure = new HttpErrorResponse({ status: 500 });
    const failing = { invoke: vi.fn(() => Promise.reject(failure)) } as unknown as Api;
    await expect(readEInvoiceFile(failing, new Blob(['x']))).rejects.toBe(failure);

    const reading = { invoke: vi.fn(() => Promise.resolve(proposal)) } as unknown as Api;
    expect(await readEInvoiceFile(reading, new Blob(['x']))).toBe(proposal);
    expect(reading.invoke).toHaveBeenCalledWith(readEInvoice, {
      body: { file: expect.any(Blob) },
    });
  });
});

describe('BillDialog with an e-invoice', () => {
  const dialogRef = { close: vi.fn() };
  const contactDialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(eInvoice: EInvoiceProposalResponse, canEditMasterData = true) {
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getProperty) return Promise.resolve({ id: 7, buildings: [{ id: 1 }] });
        if (fn === listUnits) return Promise.resolve([]);
        return Promise.resolve({ id: 5 });
      }),
    };
    const data: BillDialogData = {
      properties: [{ id: 7, name: 'Lindenhof' }],
      costTypes,
      propertyId: 7,
      file: new File(['<xml/>'], 'rechnung.xml'),
      prefill: eInvoicePrefill(eInvoice),
      eInvoice,
    };
    await TestBed.configureTestingModule({
      imports: [BillDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
        {
          provide: CurrentUserService,
          useValue: { canEditMasterData: () => canEditMasterData },
        },
      ],
    })
      .overrideComponent(BillDialog, {
        add: { providers: [{ provide: MatDialog, useValue: contactDialog }] },
      })
      .compileComponents();
    const fixture = TestBed.createComponent(BillDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, form, element, byTestId };
  }

  it('shows the invoice, takes its values and saves the bill with the contract', async () => {
    const { form, element, byTestId, fixture } = await render({
      ...proposal,
      vendorContactId: 3,
      vendorName: 'Glanz',
      vendorSource: 'VAT_ID',
    });

    expect(byTestId('bill-e-invoice-summary')?.textContent).toContain('123456XX');
    expect(byTestId('bill-e-invoice-ticket')?.textContent).toContain('T-000012');
    expect(element.textContent).toContain('From the e-invoice');
    expect(byTestId('bill-prefill-hint')).toBeNull();
    // 336.90 gross is apportionable; labour 27.89 (26.07 × 1.07) fits.
    expect(form.getRawValue()).toEqual(
      expect.objectContaining({
        invoiceNumber: '123456XX',
        grossAmount: 336.9,
        apportionableAmount: 336.9,
        laborCost: 27.89,
        ticketId: 12,
        costTypeId: 13,
        vendor: { id: 3, displayName: 'Glanz' },
      }),
    );

    byTestId('bill-save')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createBill, {
      body: expect.objectContaining({ serviceContractId: 4, ticketId: 12, laborCost: 27.89 }),
    });
  });

  it('names the columns of the invoice lines for screen readers', async () => {
    const { element } = await render(proposal);

    const headers = [...element.querySelectorAll('.e-invoice-lines th[scope="col"]')];
    expect(headers.map((th) => th.textContent?.trim())).toEqual([
      'Item',
      'Quantity',
      'VAT rate',
      'Net amount',
    ]);
  });

  it('shows warnings and a duplicate', async () => {
    const { byTestId } = await render({
      ...proposal,
      duplicateBillId: 9,
      warnings: [
        { code: 'TAX_AMOUNT', fields: [] },
        { code: 'MISSING_FIELDS', fields: ['buyerName', 'sellerTaxNumber'] },
      ],
    });
    expect(byTestId('bill-e-invoice-duplicate')).not.toBeNull();
    expect(byTestId('bill-e-invoice-warning-TAX_AMOUNT')).not.toBeNull();
    expect(byTestId('bill-e-invoice-warning-MISSING_FIELDS')?.textContent).toContain(
      'name of the buyer, VAT ID or tax number of the seller',
    );
  });

  it('creates an unknown seller as service provider with address and IBAN', async () => {
    contactDialog.open.mockReturnValue({
      afterClosed: () => of({ id: 40, displayName: 'Glanz Gebäudereinigung GmbH' }),
    });
    const { form, byTestId, fixture } = await render(proposal);
    expect(byTestId('bill-e-invoice-unknown-vendor')?.textContent).toContain('Glanz');

    byTestId('bill-e-invoice-create-vendor')!.click();
    // The contact dialog is loaded on demand; with coverage in the whole suite that can take more than a second.
    await vi.waitFor(() => expect(form.value.vendor).toEqual(expect.objectContaining({ id: 40 })), {
      timeout: 5000,
    });

    expect(contactDialog.open).toHaveBeenCalledWith(expect.anything(), {
      data: {
        prefill: {
          kind: 'COMPANY',
          companyName: 'Glanz Gebäudereinigung GmbH',
          serviceProvider: true,
          vatId: 'DE 123456789',
        },
      },
    });
    expect(api.invoke).toHaveBeenCalledWith(createContactAddress, {
      id: 40,
      body: {
        type: 'CURRENT',
        address: {
          street: 'Lieferantenstraße',
          houseNumber: '20',
          zipCode: '80333',
          city: 'München',
          countryCode: 'DE',
        },
      },
    });
    expect(api.invoke).toHaveBeenCalledWith(createBankAccount, {
      id: 40,
      body: { iban: 'DE79000000001234567890' },
    });
    expect(form.value.vendor).toEqual({ id: 40, displayName: 'Glanz Gebäudereinigung GmbH' });
    fixture.detectChanges();
    expect(byTestId('bill-e-invoice-unknown-vendor')).toBeNull();
  });

  it('offers no creation without the right to change master data', async () => {
    const { byTestId } = await render(proposal, false);
    expect(byTestId('bill-e-invoice-unknown-vendor')).not.toBeNull();
    expect(byTestId('bill-e-invoice-create-vendor')).toBeNull();
  });
});
