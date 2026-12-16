import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  ChargeResponse,
  LeaseResponse,
  deleteCharge,
  deletePayment,
  getLeaseAccount,
  listCharges,
  listLeasePayments,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LeaseAccountSection } from './lease-account-section';
import { ManualChargeDialog } from './manual-charge-dialog';
import { findWithMenus } from '../../testing/menu-items';

describe('LeaseAccountSection', () => {
  const dialog = { open: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const lease = { id: 1, version: 2 } as LeaseResponse;
  const charge = (overrides: Partial<ChargeResponse>): ChargeResponse => ({
    id: 1,
    type: 'RENT',
    rentComponentType: 'BASE_RENT',
    origin: 'GENERATED',
    periodFrom: '2026-11-01',
    periodTo: '2026-11-30',
    amount: 820,
    dueDate: '2026-11-04',
    paidAmount: 0,
    openAmount: 820,
    version: 0,
    ...overrides,
  });
  let charges: ChargeResponse[];
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    dialog.open.mockReset();
    charges = [
      charge({ id: 1 }),
      charge({ id: 2, origin: 'CORRECTION', amount: 30, openAmount: 30, dueDate: '2026-11-18' }),
      charge({
        id: 3,
        type: 'OTHER',
        rentComponentType: undefined,
        origin: 'MANUAL',
        amount: 85.5,
        openAmount: 85.5,
        description: 'Schlüsselersatz',
      }),
    ];
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getLeaseAccount) {
          return Promise.resolve({ charged: 935.5, paid: 0, balance: 935.5 });
        }
        if (fn === listCharges) {
          return Promise.resolve({ items: charges, page: 0, size: 20, totalItems: charges.length });
        }
        if (fn === listLeasePayments) {
          return Promise.resolve({
            items: [
              {
                id: 11,
                bookingDate: '2026-11-04',
                amount: 1000,
                direction: 'IN',
                source: 'MANUAL',
                purpose: 'Bar',
                status: 'PARTIALLY_ALLOCATED',
                leaseId: 1,
                allocated: 935.5,
                credit: 64.5,
                version: 1,
              },
              {
                id: 12,
                bookingDate: '2026-11-05',
                amount: 950,
                direction: 'IN',
                source: 'SPLIT',
                purpose: 'Miete Wohnung und Garage',
                status: 'ALLOCATED',
                leaseId: 1,
                allocated: 950,
                credit: 0,
                version: 0,
                splitFromPaymentId: 10,
                splitFromAmount: 1010,
              },
            ],
            page: 0,
            size: 20,
            totalItems: 2,
          });
        }
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [LeaseAccountSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render(canEdit = true) {
    const fixture = TestBed.createComponent(LeaseAccountSection);
    fixture.componentRef.setInput('lease', lease);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => findWithMenus(element, id, () => fixture.detectChanges());
    return { fixture, byTestId };
  }

  it('shows the balance and the charges, newest due date first', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listCharges, {
      page: 0,
      size: 20,
      leaseId: 1,
      sort: 'dueDate,desc',
    });
    expect(byTestId('account-balance-value')?.textContent).toContain('€935.50');
    expect(byTestId('charge-row-1')?.textContent).toContain('Base rent');
    expect(byTestId('charge-row-1')?.textContent).toContain('€820.00');
    expect(byTestId('charge-origin-2')?.textContent).toContain('Correction');
    expect(byTestId('charge-row-3')?.textContent).toContain('Schlüsselersatz');
    expect(byTestId('charge-edit-1')).toBeNull();
    expect(byTestId('charge-edit-3')).not.toBeNull();
  });

  it('marks debits and credits: a hand-checked example (requirement 122)', async () => {
    // Rent 800,00 (debit), payment 800,00 (credit), dunning fee 5,00 (debit): 5,00 € are open.
    charges = [
      charge({ id: 1, amount: 800, paidAmount: 800, openAmount: 0 }),
      charge({
        id: 2,
        type: 'DUNNING_FEE',
        rentComponentType: undefined,
        origin: 'MANUAL',
        amount: 5,
        openAmount: 5,
      }),
    ];
    const base = api.invoke.getMockImplementation() as (fn: unknown, params: unknown) => unknown;
    api.invoke.mockImplementation((fn: unknown, params: unknown) => {
      if (fn === getLeaseAccount) {
        return Promise.resolve({ charged: 805, paid: 800, balance: 5 });
      }
      if (fn === listLeasePayments) {
        return Promise.resolve({
          items: [
            {
              id: 11,
              bookingDate: '2026-11-04',
              amount: 800,
              direction: 'IN',
              source: 'BANK',
              status: 'ALLOCATED',
              leaseId: 1,
              allocated: 800,
              credit: 0,
              version: 1,
            },
          ],
          page: 0,
          size: 20,
          totalItems: 1,
        });
      }
      return base(fn, params);
    });
    const { fixture, byTestId } = await render();
    const amount = (row: HTMLElement | null) =>
      row?.querySelector('ot-money .amount')?.textContent?.trim();

    expect(amount(byTestId('charge-row-1'))).toBe('− €800.00');
    expect(amount(byTestId('charge-row-2'))).toBe('− €5.00');
    const payment = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>(
      'ot-money.income',
    );
    expect(payment?.querySelector('.amount')?.textContent?.trim()).toBe('+ €800.00');
    expect(byTestId('account-balance-value')?.querySelector('ot-money')?.classList).toContain(
      'expense',
    );
    expect(byTestId('account-balance-value')?.textContent).toContain('Expense');
    expect(byTestId('account-balance-value')?.textContent).toContain('− €5.00');
  });

  it('records manual charges and deletes them after confirmation', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    byTestId('charge-add')!.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(ManualChargeDialog, {
      data: { leaseId: 1, charge: undefined },
    });

    byTestId('charge-delete-3')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deleteCharge, { leaseId: 1, chargeId: 3, version: 0 });
  });

  it('lists the payments with credit and deletes manual ones', async () => {
    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    const { fixture, byTestId } = await render();

    expect(byTestId('lease-payment-11')?.textContent).toContain('€1,000.00');
    expect(byTestId('lease-payment-11')?.textContent).toContain('€64.50');
    // Requirement 214: a part of a split payment says so.
    expect(byTestId('lease-payment-part-12')?.textContent).toContain(
      'Part of a payment of €1,010.00',
    );
    expect(byTestId('lease-payment-part-11')).toBeNull();
    byTestId('payment-delete-11')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deletePayment, { id: 11, version: 1 });
  });

  it('offers no changes without permission', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('charge-add')).toBeNull();
    expect(byTestId('payment-add')).toBeNull();
    expect(byTestId('charge-edit-3')).toBeNull();
  });
});
