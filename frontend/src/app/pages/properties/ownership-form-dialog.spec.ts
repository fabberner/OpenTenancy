import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, OwnershipResponse, createOwnership, listContacts, updateOwnership } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { OwnershipFormData, OwnershipFormDialog } from './ownership-form-dialog';

describe('OwnershipFormDialog', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const close = vi.fn();
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: OwnershipFormData) {
    close.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listContacts
          ? Promise.resolve({
              items: [
                { id: 3, kind: 'PERSON', displayName: 'Musterfrau, Erika' },
                { id: 4, kind: 'COMPANY', displayName: 'Grundbesitz Muster GmbH' },
              ],
              page: 0,
              size: 10,
              totalItems: 2,
              totalPages: 1,
            })
          : Promise.resolve({ id: 1 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [OwnershipFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(OwnershipFormDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (testId: string, value: string) => {
      const input = byTestId(testId) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      input.dispatchEvent(new Event('blur'));
    };
    /** Types into the owner field and picks a suggestion from the overlay. */
    const chooseOwner = async (text: string, contactId: number) => {
      const input = byTestId('ownership-owner') as HTMLInputElement;
      input.dispatchEvent(new Event('focusin'));
      type('ownership-owner', text);
      await fixture.whenStable();
      document
        .querySelector<HTMLElement>(`[data-testid="ownership-owner-option-${contactId}"]`)!
        .click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, chooseOwner };
  }

  it('searches contacts and creates an ownership of the whole property', async () => {
    const { fixture, byTestId, type, chooseOwner } = await render({ propertyId: 7, units: [] });

    await chooseOwner('muster', 3);
    type('ownership-share-numerator', '1');
    type('ownership-share-denominator', '2');
    type('ownership-valid-from', '2015-01-01');
    byTestId('ownership-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(listContacts, { q: 'muster', size: 10, sort: 'name' });
    expect(api.invoke).toHaveBeenCalledWith(createOwnership, {
      propertyId: 7,
      body: { ownerContactId: 3, shareNumerator: 1, shareDenominator: 2, validFrom: '2015-01-01' },
    });
    expect(close).toHaveBeenCalledWith({ id: 1 });
  });

  it('requires a contact chosen from the suggestions', async () => {
    const { fixture, byTestId, type } = await render({ propertyId: 7, units: [] });

    type('ownership-owner', 'Somebody');
    byTestId('ownership-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(createOwnership, expect.anything());
    expect(byTestId('ownership-owner-error')?.textContent).toContain('select a contact');
  });

  it('rejects a share greater than 1/1 and parts that are not whole numbers', async () => {
    const { fixture, byTestId, type, chooseOwner } = await render({ propertyId: 7, units: [] });

    await chooseOwner('muster', 3);
    type('ownership-share-numerator', '3');
    type('ownership-share-denominator', '2');
    byTestId('ownership-save')!.click();
    await fixture.whenStable();
    expect(byTestId('ownership-share-numerator-error')?.textContent).toContain('greater than 1/1');

    type('ownership-share-numerator', '1.5');
    await fixture.whenStable();
    expect(byTestId('ownership-share-numerator-error')?.textContent).toContain('whole number');
    expect(api.invoke).not.toHaveBeenCalledWith(createOwnership, expect.anything());
  });

  it('offers the recipient of letters only for a unit and sends it (requirement 215)', async () => {
    const { fixture, byTestId, chooseOwner } = await render({
      propertyId: 7,
      units: [{ id: 21, label: 'WE 01' }],
    });
    expect(byTestId('ownership-letter-recipient')).toBeNull();

    await chooseOwner('muster', 3);
    byTestId('ownership-scope')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="ownership-scope-21"]')!.click();
    await fixture.whenStable();
    expect(byTestId('ownership-letter-recipient')?.textContent).toContain(
      'Recipient of letters for this unit',
    );
    byTestId('ownership-letter-recipient')!.querySelector('input')!.click();
    byTestId('ownership-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createOwnership, {
      propertyId: 7,
      body: {
        ownerContactId: 3,
        unitId: 21,
        shareNumerator: 1,
        shareDenominator: 1,
        letterRecipient: true,
      },
    });
  });

  it('changes the scope of an existing ownership with its version', async () => {
    const ownership: OwnershipResponse = {
      id: 9,
      propertyId: 7,
      propertyName: 'Lindenhof',
      ownerContactId: 4,
      ownerName: 'Grundbesitz Muster GmbH',
      shareNumerator: 1,
      shareDenominator: 1,
      validTo: '2030-12-31',
      status: 'CURRENT',
      letterRecipient: false,
      version: 2,
    };
    const { fixture, byTestId } = await render({
      propertyId: 7,
      units: [{ id: 21, label: 'WE 01' }],
      ownership,
    });

    expect((byTestId('ownership-owner') as HTMLInputElement).value).toBe('Grundbesitz Muster GmbH');
    byTestId('ownership-scope')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="ownership-scope-21"]')!.click();
    byTestId('ownership-save')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateOwnership, {
      propertyId: 7,
      ownershipId: 9,
      body: {
        ownerContactId: 4,
        unitId: 21,
        shareNumerator: 1,
        shareDenominator: 1,
        validTo: '2030-12-31',
        version: 2,
      },
    });
  });
});
