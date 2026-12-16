import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, createBankAccount, updateBankAccount } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BankAccountDialog, BankAccountFormData } from './bank-account-dialog';

describe('BankAccountDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: BankAccountFormData) {
    api = { invoke: vi.fn().mockResolvedValue({ id: 1 }) };
    await TestBed.configureTestingModule({
      imports: [BankAccountDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(BankAccountDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const submit = async () => {
      byTestId('bank-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, submit };
  }

  it('sends the IBAN without spaces and the BIC in upper case', async () => {
    const { type, submit } = await render({ contactId: 5 });

    type('bank-iban', 'de89 3704 0044 0532 0130 00');
    type('bank-bic', 'cobadeffxxx');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createBankAccount, {
      id: 5,
      body: { iban: 'DE89370400440532013000', bic: 'COBADEFFXXX' },
    });
  });

  it('rejects an IBAN with a wrong checksum', async () => {
    const { fixture, byTestId, type, submit } = await render({ contactId: 5 });

    type('bank-iban', 'DE89 3704 0044 0532 0130 01');
    await submit();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalled();
    expect(byTestId('bank-iban-error')?.textContent).toContain('Invalid IBAN');
  });

  it('shows the stored IBAN in groups and updates with the version', async () => {
    const { byTestId, submit } = await render({
      contactId: 5,
      account: { id: 7, iban: 'DE89370400440532013000', version: 2 },
    });

    expect((byTestId('bank-iban') as HTMLInputElement).value).toBe('DE89 3704 0044 0532 0130 00');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateBankAccount, {
      id: 5,
      accountId: 7,
      body: { iban: 'DE89370400440532013000', version: 2 },
    });
  });
});
