import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';

import { Api, ContactResponse, createContact, listSelectionLists, updateContact } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactFormData, ContactFormDialog } from './contact-form-dialog';

describe('ContactFormDialog', () => {
  const dialogRef = { close: vi.fn() };
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(data: ContactFormData) {
    dialogRef.close.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listSelectionLists
            ? {
                lists: [
                  { list: 'ACADEMIC_TITLE', entries: ['Dr. med.', 'Prof.'], version: 1 },
                  { list: 'COUNTRY', entries: ['FR'], version: 0 },
                ],
                countryCodes: ['DE', 'FR', 'TR'],
              }
            : { id: 5 },
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [ContactFormDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialogRef, useValue: dialogRef },
        { provide: MAT_DIALOG_DATA, useValue: data },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ContactFormDialog);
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
      byTestId('contact-save')!.click();
      await fixture.whenStable();
    };
    return { fixture, byTestId, type, submit };
  }

  it('creates a person with only the entered values', async () => {
    const { type, submit } = await render({});

    type('contact-first-name', ' Erika ');
    type('contact-last-name', 'Musterfrau');
    type('contact-email', 'erika@example.com');
    type('contact-id-card', 'L01X00T47');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createContact, {
      body: {
        kind: 'PERSON',
        salutation: 'NONE',
        firstName: 'Erika',
        lastName: 'Musterfrau',
        email: 'erika@example.com',
        personalDetails: { idCardNumber: 'L01X00T47' },
      },
    });
  });

  it('requires the last name and a valid email', async () => {
    const { fixture, byTestId, type, submit } = await render({});

    type('contact-email', 'no-mail');
    await submit();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(createContact, expect.anything());
    expect(byTestId('contact-last-name-error')?.textContent).toContain('required');
    expect(byTestId('contact-email-error')).not.toBeNull();
  });

  it('checks phone numbers and shows valid ones in the international format', async () => {
    const { fixture, byTestId, type, submit } = await render({});

    type('contact-last-name', 'Musterfrau');
    type('contact-mobile', '0171 7654321');
    type('contact-landline', 'see note');
    await submit();
    await fixture.whenStable();

    expect((byTestId('contact-mobile') as HTMLInputElement).value).toBe('+49 171 7654321');
    expect(byTestId('contact-landline-error')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(createContact, expect.anything());

    type('contact-landline', '030 1234567');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createContact, {
      body: expect.objectContaining({
        phoneLandline: '+49 30 1234567',
        phoneMobile: '+49 171 7654321',
      }),
    });
  });

  it('rejects names with digits', async () => {
    const { fixture, byTestId, type, submit } = await render({});

    type('contact-last-name', 'Muster1');
    await submit();
    await fixture.whenStable();

    expect(api.invoke).not.toHaveBeenCalledWith(createContact, expect.anything());
    expect(byTestId('contact-last-name-error')).not.toBeNull();
  });

  it('creates a company without person fields and personal details', async () => {
    const { fixture, byTestId, type, submit } = await render({});

    type('contact-last-name', 'Not sent');
    byTestId('contact-kind-company')!.querySelector('button')!.click();
    await fixture.whenStable();
    expect(byTestId('contact-id-card')).toBeNull();
    type('contact-company-name', 'Elektro Weber KG');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(createContact, {
      body: { kind: 'COMPANY', companyName: 'Elektro Weber KG' },
    });
  });

  it('takes a prefilled service provider with its VAT ID (requirement 182)', async () => {
    const { byTestId, type, submit } = await render({
      prefill: {
        kind: 'COMPANY',
        companyName: 'Glanz GmbH',
        serviceProvider: true,
        vatId: 'DE 123456789',
      },
    });
    expect((byTestId('contact-vat-id') as HTMLInputElement).value).toBe('DE 123456789');
    type('contact-vat-id', '123');
    await submit();
    expect(api.invoke).not.toHaveBeenCalledWith(createContact, expect.anything());

    type('contact-vat-id', 'DE 123456789');
    await submit();
    expect(api.invoke).toHaveBeenCalledWith(createContact, {
      body: {
        kind: 'COMPANY',
        companyName: 'Glanz GmbH',
        serviceProvider: true,
        trades: [],
        vatId: 'DE 123456789',
      },
    });
  });

  it('updates with the version and keeps the personal details', async () => {
    const contact: ContactResponse = {
      id: 5,
      kind: 'PERSON',
      displayName: 'Musterfrau, Erika',
      lastName: 'Musterfrau',
      salutation: 'MS',
      personalDetails: { dateOfBirth: '1980-05-17' },
      version: 3,
      serviceProvider: false,
      trades: [],
      addresses: [],
      bankAccounts: [],
    };
    const { submit } = await render({ contact });

    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateContact, {
      id: 5,
      body: {
        kind: 'PERSON',
        salutation: 'MS',
        lastName: 'Musterfrau',
        personalDetails: { dateOfBirth: '1980-05-17' },
        version: 3,
      },
    });
  });

  it('offers the titles and countries of the settings and keeps stored values outside them', async () => {
    const contact: ContactResponse = {
      id: 5,
      kind: 'PERSON',
      displayName: 'Musterfrau, Erika',
      lastName: 'Musterfrau',
      academicTitle: 'Dipl.-Kfm.',
      personalDetails: { nationality: 'TR' },
      version: 3,
      serviceProvider: false,
      trades: [],
      addresses: [],
      bankAccounts: [],
    };
    const { fixture, byTestId } = await render({ contact });
    const options = async (testId: string) => {
      const select = byTestId(testId)!;
      select.click();
      fixture.detectChanges();
      await fixture.whenStable();
      const panel = document.getElementById(select.getAttribute('aria-controls')!)!;
      return Array.from(panel.querySelectorAll('mat-option')).map((o) => o.textContent!.trim());
    };

    expect(await options('contact-academic-title')).toEqual([
      'No title',
      'Dr. med.',
      'Prof.',
      'Dipl.-Kfm.',
    ]);
    // Frequent country first, then the others by name; the stored nationality is offered.
    expect(await options('contact-nationality')).toEqual([
      'Not specified',
      'France',
      'Germany',
      'Türkiye',
    ]);
  });
});
