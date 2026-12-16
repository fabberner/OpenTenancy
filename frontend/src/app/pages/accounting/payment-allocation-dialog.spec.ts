import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import {
  Api,
  PaymentResponse,
  allocatePayment,
  listLeases,
  listManagedBankAccounts,
  listPaymentSuggestions,
  splitPayment,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PaymentAllocationDialog } from './payment-allocation-dialog';
import { isDisabled } from '../../../testing/disabled';

describe('PaymentAllocationDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  const payment: PaymentResponse = {
    id: 5,
    bookingDate: '2026-11-04',
    amount: 840,
    direction: 'IN',
    counterpartyName: 'L. Neumann',
    source: 'BANK_IMPORT',
    status: 'OPEN',
    allocated: 0,
    credit: 0,
    version: 2,
  };
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listPaymentSuggestions
          ? Promise.resolve([
              {
                leaseId: 2,
                reference: 'M-000002',
                propertyName: 'Wohnanlage Lindenhof',
                unitNames: ['WE 02'],
                tenantNames: ['Neumann, Lena'],
                openAmount: 340,
                monthlyRent: 840,
                reason: 'NAME_AND_AMOUNT',
              },
            ])
          : Promise.resolve({ ...payment, status: 'ALLOCATED' }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PaymentAllocationDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: payment },
      ],
    }).compileComponents();
  });

  it('assigns the payment to a suggested lease with its version', async () => {
    const fixture = TestBed.createComponent(PaymentAllocationDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.textContent).toContain('Neumann, Lena');
    element.querySelector<HTMLInputElement>('[data-testid="suggestion-2"] input')!.click();
    await fixture.whenStable();
    element.querySelector<HTMLElement>('[data-testid="allocation-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(allocatePayment, {
      id: 5,
      body: { leaseId: 2, version: 2 },
    });
    expect(close).toHaveBeenCalled();
  });

  it('splits the payment into parts that add up to its amount (requirement 214)', async () => {
    const fixture = TestBed.createComponent(PaymentAllocationDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    byTestId('allocation-split')!.click();
    await fixture.whenStable();
    expect(byTestId('split-debtor-0')).not.toBeNull();
    expect(byTestId('split-debtor-1')).not.toBeNull();
    expect(byTestId('split-rest')?.textContent).toContain('€840.00');
    expect(isDisabled(byTestId('split-save'))).toBe(true);

    const parts = fixture.componentInstance['parts'];
    parts.at(0).setValue({ debtor: { leaseId: 2, label: 'Neumann, Lena' }, amount: 500 });
    parts.at(1).setValue({ debtor: { unitAccountId: 9, label: 'W-000009' }, amount: 300 });
    await fixture.whenStable();
    expect(byTestId('split-rest')?.textContent).toContain('€40.00');
    expect(isDisabled(byTestId('split-save'))).toBe(true);

    parts.at(1).controls.amount.setValue(340.0);
    await fixture.whenStable();
    expect(byTestId('split-rest')?.textContent).toContain('€0.00');
    byTestId('split-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(splitPayment, {
      id: 5,
      body: {
        version: 2,
        parts: [
          { leaseId: 2, amount: 500 },
          { unitAccountId: 9, amount: 340 },
        ],
      },
    });
    expect(close).toHaveBeenCalled();
  });

  it('keeps 2 to 10 parts', async () => {
    const fixture = TestBed.createComponent(PaymentAllocationDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);

    byTestId('allocation-split')!.click();
    await fixture.whenStable();
    expect(isDisabled(byTestId('split-remove-0'))).toBe(true);
    for (let i = 0; i < 8; i++) {
      byTestId('split-add')!.click();
      await fixture.whenStable();
    }
    expect(byTestId('split-debtor-9')).not.toBeNull();
    expect(isDisabled(byTestId('split-add'))).toBe(true);
    byTestId('split-remove-9')!.click();
    await fixture.whenStable();
    expect(byTestId('split-debtor-9')).toBeNull();
    // The suggestions are offered as parts before anything is typed.
    expect(fixture.componentInstance['partOptions'](0).map((o) => o.leaseId)).toEqual([2]);
  });

  it('searches only the leases of the properties the account is used for (requirement 115)', async () => {
    api.invoke.mockImplementation((fn: unknown) => {
      if (fn === listManagedBankAccounts) {
        return Promise.resolve([
          {
            id: 3,
            name: 'Mietkonto Lindenhof',
            iban: 'DE02120300000000202051',
            propertyIds: [10, 11],
            version: 0,
          },
        ]);
      }
      if (fn === listLeases) {
        return Promise.resolve({ items: [], page: 0, size: 10, totalItems: 0 });
      }
      return Promise.resolve([]);
    });
    TestBed.overrideProvider(MAT_DIALOG_DATA, { useValue: { ...payment, bankAccountId: 3 } });
    const fixture = TestBed.createComponent(PaymentAllocationDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(
      element.querySelector('[data-testid="allocation-account-properties"]')?.textContent,
    ).toContain('Mietkonto Lindenhof');
    const search = element.querySelector<HTMLInputElement>('[data-testid="allocation-search"]')!;
    search.value = 'Neumann';
    search.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(
      listLeases,
      expect.objectContaining({ q: 'Neumann', propertyId: [10, 11] }),
    );
  });
});
