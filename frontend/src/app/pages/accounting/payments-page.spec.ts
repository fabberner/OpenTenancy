import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  PaymentResponse,
  ignorePayment,
  listManagedBankAccounts,
  listPayments,
  undoPaymentSplit,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BankStatementImportDialog } from './bank-statement-import-dialog';
import { PaymentAllocationDialog } from './payment-allocation-dialog';
import { PaymentsPage } from './payments-page';

describe('PaymentsPage', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const canEditAccounting = signal(true);
  const open: PaymentResponse = {
    id: 5,
    bookingDate: '2026-11-17',
    amount: 49.99,
    direction: 'IN',
    counterpartyName: 'Unbekannter Absender',
    purpose: 'Gutschrift',
    source: 'BANK_IMPORT',
    status: 'OPEN',
    allocated: 0,
    credit: 0,
    version: 0,
  };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    canEditAccounting.set(true);
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === listManagedBankAccounts) {
          return Promise.resolve([
            {
              id: 3,
              name: 'Mietkonto',
              iban: 'DE02120300000000202051',
              propertyIds: [],
              version: 0,
            },
          ]);
        }
        if (fn === listPayments) {
          return Promise.resolve({ items: [open], page: 0, size: 20, totalItems: 1 });
        }
        return Promise.resolve(open);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [PaymentsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
        {
          provide: CurrentUserService,
          useValue: {
            canEditAccounting,
            canEditAccountingSettings: canEditAccounting,
            canExportReports: canEditAccounting,
            canReadFinances: canEditAccounting,
            canEditMasterData: () => false,
            canExportDatev: canEditAccounting,
          },
        },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(PaymentsPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('lists the incoming payments to be checked', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listPayments, {
      page: 0,
      size: 20,
      sort: 'bookingDate,desc',
      status: 'OPEN',
      direction: 'IN',
    });
    expect(byTestId('open-payment-5')?.textContent).toContain('Unbekannter Absender');
    expect(byTestId('open-payment-5')?.textContent).toContain('€49.99');
  });

  it('opens the import with the accounts and the chosen property', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('import-open')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(BankStatementImportDialog, {
      data: {
        accounts: [expect.objectContaining({ id: 3 })],
        propertyId: undefined,
        // The property names, to group the accounts by property (requirement 115).
        properties: expect.any(Array),
      },
    });
  });

  it('offers the import only once the accounts are loaded', async () => {
    let answer!: (accounts: unknown[]) => void;
    const others = api.invoke.getMockImplementation() as (fn: unknown) => unknown;
    api.invoke.mockImplementation((fn: unknown) =>
      fn === listManagedBankAccounts ? new Promise((resolve) => (answer = resolve)) : others(fn),
    );
    const fixture = TestBed.createComponent(PaymentsPage);
    const button = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        '[data-testid="import-open"]',
      )!;
    fixture.detectChanges();
    await vi.waitFor(() => expect(answer).toBeDefined());
    expect(button().disabled).toBe(true);

    answer([]);
    await fixture.whenStable();
    expect(button().disabled).toBe(false);
  });

  it('assigns and ignores open payments', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(open) });
    const { fixture, byTestId } = await render();

    byTestId('payment-allocate-5')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(PaymentAllocationDialog, { data: open });

    byTestId('payment-ignore-5')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(ignorePayment, { id: 5, body: { version: 0 } });
  });

  it('shows a split payment with its parts and undoes the split (requirement 214)', async () => {
    const split: PaymentResponse = {
      ...open,
      id: 7,
      amount: 1010,
      status: 'SPLIT',
      version: 1,
      parts: [
        { paymentId: 8, leaseId: 1, reference: 'M-000101', names: ['Schulz, Jonas'], amount: 950 },
        { paymentId: 9, leaseId: 2, reference: 'M-000102', names: ['Schulz, Jonas'], amount: 60 },
      ],
    };
    api.invoke.mockImplementation((fn: unknown) =>
      fn === listPayments
        ? Promise.resolve({ items: [split], page: 0, size: 20, totalItems: 1 })
        : Promise.resolve(fn === listManagedBankAccounts ? [] : split),
    );
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, element, byTestId } = await render();
    element.querySelectorAll<HTMLElement>('mat-tab-group [role="tab"]')[1].click();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 600));
    await fixture.whenStable();

    expect(byTestId('payment-7')?.textContent).toContain('Split');
    expect(byTestId('payment-parts-7')?.textContent).toContain('M-000101');
    expect(byTestId('payment-parts-7')?.textContent).toContain('€950.00');
    expect(byTestId('payment-parts-7')?.textContent).toContain('€60.00');

    byTestId('payment-7')!.querySelector<HTMLElement>('.mat-mdc-menu-trigger')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="payment-undo-split-7"]')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(undoPaymentSplit, { id: 7, version: 1 });
  });

  it('is read-only for readers', async () => {
    canEditAccounting.set(false);
    const { byTestId } = await render();

    expect(byTestId('import-open')).toBeNull();
    expect(byTestId('payment-allocate-5')).toBeNull();
  });
});
