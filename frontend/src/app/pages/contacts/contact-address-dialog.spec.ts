import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, createContactAddress } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactAddressDialog } from './contact-address-dialog';

describe('ContactAddressDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render() {
    api = { invoke: vi.fn().mockResolvedValue({ id: 1 }) };
    await TestBed.configureTestingModule({
      imports: [ContactAddressDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
        { provide: MAT_DIALOG_DATA, useValue: { contactId: 5 } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ContactAddressDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    const fillAddress = () => {
      type('address-street', 'Gartenstraße');
      type('address-house-number', '5');
      type('address-zip-code', '04107');
      type('address-city', 'Leipzig');
    };
    return { fixture, byTestId, type, fillAddress };
  }

  it('creates a current address without period', async () => {
    const { fixture, byTestId, fillAddress } = await render();

    fillAddress();
    byTestId('address-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createContactAddress, {
      id: 5,
      body: {
        type: 'CURRENT',
        address: {
          street: 'Gartenstraße',
          houseNumber: '5',
          zipCode: '04107',
          city: 'Leipzig',
          countryCode: 'DE',
        },
      },
    });
  });

  it('rejects an end before the start', async () => {
    const { fixture, byTestId, type, fillAddress } = await render();

    fillAddress();
    const from = fixture.nativeElement.querySelector('input[formcontrolname="validFrom"]');
    from.value = '2020-01-01';
    from.dispatchEvent(new Event('input'));
    type('address-valid-to', '2019-01-01');
    byTestId('address-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(createContactAddress, expect.anything());
    expect(byTestId('address-valid-to-error')?.textContent).toContain('must not be before');
  });
});
