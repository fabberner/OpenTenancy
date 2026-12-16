import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, listManagedBankAccounts, recordPayment } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ManualPaymentDialog } from './manual-payment-dialog';

describe('ManualPaymentDialog', () => {
  it('preselects the only account of the property and records the payment on it (requirement 115)', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listManagedBankAccounts
          ? Promise.resolve([
              {
                id: 1,
                name: 'Konto A',
                iban: 'DE02120300000000202051',
                propertyIds: [10],
                version: 0,
              },
              {
                id: 2,
                name: 'Konto B',
                iban: 'DE89370400440532013000',
                propertyIds: [20],
                version: 0,
              },
            ])
          : Promise.resolve({ id: 9 }),
      ),
    };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [ManualPaymentDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { leaseId: 4, propertyId: 10 } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ManualPaymentDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    const amount = element.querySelector<HTMLInputElement>('[data-testid="payment-amount"]')!;
    amount.value = '25';
    amount.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(
      recordPayment,
      expect.objectContaining({
        leaseId: 4,
        body: expect.objectContaining({ amount: 25, bankAccountId: 1 }),
      }),
    );
    expect(close).toHaveBeenCalled();
  });
});
