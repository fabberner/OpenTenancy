import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  EmailResponse,
  LetterTemplateResponse,
  createLetterTemplate,
  downloadDocument,
  downloadLetters,
  getProperty,
  listCorrespondenceEmails,
  listEmails,
  listLeases,
  listLetterPlaceholders,
  listLetterTemplates,
  listLetters,
  previewLetter,
  retryEmail,
  writeLetter,
  writeSerialLetters,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notify } from '../../core/notify';
import { preloadTemplateEditor } from '../../../testing/template-editor';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LetterActions } from './letter-actions.service';
import { LetterDialog } from './letter-dialog';
import { EmailFeedback, categoriesFor } from './letters';
import { emailError } from './email-errors';
import { LettersPage, correspondenceFilters } from './letters-page';
import { SerialLetterDialog } from './serial-letter-dialog';
import { TemplateDialog } from './template-dialog';

const appointment: LetterTemplateResponse = {
  id: 3,
  code: 'APPOINTMENT',
  name: 'Terminankündigung',
  category: 'TENANT',
  subject: 'Termin für {{unit.names}}',
  body: '{{recipient.salutation}}\n\nTermin am Montag.',
  active: true,
  shipped: true,
  language: 'de',
  version: 0,
};
const order: LetterTemplateResponse = {
  ...appointment,
  id: 4,
  code: 'CONTRACTOR_ORDER',
  name: 'Handwerkerauftrag',
  category: 'CONTRACTOR',
};
const inactive: LetterTemplateResponse = { ...appointment, id: 5, code: undefined, active: false };
const failed: EmailResponse = {
  id: 8,
  source: 'LETTER',
  sourceId: 2,
  leaseId: 1,
  leaseReference: 'M-000001',
  recipients: ['mia@example.org'],
  subject: 'Termin',
  status: 'FAILED',
  attempts: 3,
  lastError: 'ConnectException',
  createdAt: '2026-11-19T08:00:00Z',
  version: 3,
};
const feedback = { saved: vi.fn(), failed: vi.fn() };

async function setup<T>(component: Type<T>, providers: unknown[]) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: SaveFeedback, useValue: feedback },
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ...(providers as never[]),
    ],
  }).compileComponents();
  return TestBed.createComponent(component);
}

function click(element: HTMLElement, testId: string): void {
  element.querySelector<HTMLElement>(`[data-testid="${testId}"]`)!.click();
}

describe('letter targets', () => {
  it('offer the template categories that fit the recipient', () => {
    expect(categoriesFor({ leaseId: 1 })).toEqual(['TENANT', 'GENERAL']);
    expect(categoriesFor({ contactId: 1 })).toEqual(['CONTACT', 'GENERAL']);
    expect(categoriesFor({ ticketId: 1 })).toEqual(['CONTRACTOR']);
    expect(categoriesFor({ rentIncreaseId: 1 })).toEqual(['RENT_INCREASE']);
  });
});

describe('LetterDialog', () => {
  it('fills in the preselected template, previews and emails the letter', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listLetterTemplates:
            return Promise.resolve([appointment, order, inactive]);
          case previewLetter:
            return Promise.resolve({
              recipient: ['Frau Mia Schulz', 'Lindenstraße 12', '10969 Berlin'],
              subject: 'Termin für WE 01',
              paragraphs: [
                { spans: [{ text: 'Sehr geehrte Frau Schulz,', bold: false }] },
                { spans: [{ text: 'Montag', bold: true }] },
              ],
              missing: ['lease.endDate'],
              emails: ['mia@example.org'],
              withoutEmail: ['Jonas Schulz'],
            });
          default:
            return Promise.resolve({ letter: { id: 9, channel: 'EMAIL' }, withoutEmail: [] });
        }
      }),
    };
    const dialogRef = { close: vi.fn() };
    const fixture = await setup(LetterDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      {
        provide: MAT_DIALOG_DATA,
        useValue: { target: { leaseId: 1 }, templateCode: 'APPOINTMENT' },
      },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    // Only active templates for tenants are offered; the preselected one is filled in.
    expect(form.getRawValue()).toEqual({ subject: appointment.subject, body: appointment.body });
    form.patchValue({ body: '{{recipient.salutation}}\n\nTermin am **Montag**.' });
    fixture.detectChanges();

    click(element, 'letter-preview');
    await fixture.whenStable();
    const preview = element.querySelector('[data-testid="letter-preview-content"]')!;
    expect(preview.textContent).toContain('Lindenstraße 12');
    expect(preview.querySelector('strong')?.textContent).toBe('Montag');
    expect(element.querySelector('[data-testid="letter-missing"]')?.textContent).toContain(
      'lease.endDate',
    );
    expect(element.querySelector('[data-testid="letter-recipients"]')?.textContent).toContain(
      'mia@example.org',
    );

    click(element, 'letter-email');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(writeLetter, {
      body: {
        draft: {
          templateId: 3,
          subject: appointment.subject,
          body: '{{recipient.salutation}}\n\nTermin am **Montag**.',
          language: 'de',
          leaseId: 1,
        },
        channel: 'EMAIL',
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({
      letter: { id: 9, channel: 'EMAIL' },
      withoutEmail: [],
    });
  });

  it('does not offer email when nobody has an address', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listLetterTemplates
            ? [order]
            : {
                recipient: [],
                subject: 'x',
                paragraphs: [],
                missing: [],
                emails: [],
                withoutEmail: [],
              },
        ),
      ),
    };
    const fixture = await setup(LetterDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { target: { ticketId: 2 } } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    // The only fitting template is chosen right away.
    click(element, 'letter-preview');
    await fixture.whenStable();
    expect(element.querySelector<HTMLButtonElement>('[data-testid="letter-email"]')!.disabled).toBe(
      true,
    );
    expect(element.querySelector('[data-testid="letter-recipients"]')?.textContent).toContain(
      'No recipient has an email address',
    );
  });
});

describe('TemplateDialog', () => {
  preloadTemplateEditor();

  it('inserts placeholders of the category and creates the template', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listLetterPlaceholders
            ? [
                { category: 'TENANT', keys: ['tenant.names', 'lease.reference'] },
                { category: 'CONTACT', keys: ['contact.name'] },
              ]
            : { id: 11 },
        ),
      ),
    };
    const dialogRef = { close: vi.fn() };
    const fixture = await setup(TemplateDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: undefined },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    expect(element.querySelector('[data-testid="template-placeholders"]')?.textContent).toContain(
      '{{tenant.names}}',
    );
    form.patchValue({ name: 'Hausordnung', subject: 'Hausordnung', body: 'Hallo ' });
    click(element, 'placeholder-tenant.names');
    click(element, 'template-save');
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createLetterTemplate, {
      body: {
        name: 'Hausordnung',
        category: 'TENANT',
        subject: 'Hausordnung',
        body: 'Hallo {{tenant.names}}',
        active: true,
        language: 'de',
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 11 });
  });

  it('keeps the category of shipped templates', async () => {
    const fixture = await setup(TemplateDialog, [
      { provide: Api, useValue: { invoke: vi.fn().mockResolvedValue([]) } },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: appointment },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    expect(form.controls['category'].disabled).toBe(true);
  });
});

describe('LettersPage', () => {
  it('lists letters and emails and sends failed emails again', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listLetters:
            return Promise.resolve({
              items: [
                {
                  id: 2,
                  leaseId: 1,
                  leaseReference: 'M-000001',
                  subject: 'Termin für WE 01',
                  channel: 'EMAIL',
                  emailStatus: 'FAILED',
                  documentId: 30,
                  createdAt: '2026-11-19T08:00:00Z',
                },
              ],
              page: 0,
              size: 20,
              totalItems: 1,
            });
          case listEmails:
            return Promise.resolve({ items: [failed], page: 0, size: 20, totalItems: 1 });
          case listLetterTemplates:
            return Promise.resolve([appointment]);
          default:
            return Promise.resolve({});
        }
      }),
    };
    const fixture = await setup(LettersPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      {
        provide: CurrentUserService,
        useValue: {
          canWriteLetters: () => true,
          canEditTemplates: () => true,
          canSeePersonalData: () => true,
        },
      },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="letter-2"]')?.textContent).toContain('M-000001');
    expect(element.querySelector('[data-testid="letter-2"]')?.textContent).toContain('Failed');
    // Requirement 160: a letter with its PDF can be sent from a mailbox.
    expect(element.querySelector('[data-testid="letter-send-2"]')).not.toBeNull();
    // Requirement 159: the emails kept in the correspondence have their own tab.
    expect(api.invoke).toHaveBeenCalledWith(
      listCorrespondenceEmails,
      expect.objectContaining({ page: 0 }),
    );

    (fixture.componentInstance as unknown as { retry: (e: EmailResponse) => Promise<void> })
      .retry(failed)
      .then(() => undefined);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(retryEmail, { id: 8, body: { version: 3 } });

    // Requirement 209: a notification opens the outbox, which names the reason in plain words.
    await TestBed.inject(Router).navigateByUrl('/?tab=emails');
    await fixture.whenStable();
    expect(element.querySelector('[data-testid="emails"]')?.textContent).toContain(
      'mail server not reachable after 3 attempts',
    );
    expect(emailError('SomethingElse')).toEqual({
      key: 'letters.errors.other',
      params: { name: 'SomethingElse' },
    });
  });
});

describe('LettersPage filters (requirement 221)', () => {
  it('filters sent letters by delivery status, kept in the URL, next to the period of requirement 218', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listLetterTemplates ? [] : { items: [], page: 0, size: 20, totalItems: 0 },
        ),
      ),
    };
    const fixture = await setup(LettersPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      {
        provide: CurrentUserService,
        useValue: {
          canWriteLetters: () => true,
          canEditTemplates: () => true,
          canSeePersonalData: () => true,
        },
      },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="letter-status-filter"]')).not.toBeNull();

    const letters = (
      fixture.componentInstance as unknown as {
        letters: { setFilter(name: string, values: string[]): void };
      }
    ).letters;
    letters.setFilter('from', ['2026-11-01']);
    letters.setFilter('emailStatus', ['FAILED']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listLetters,
      expect.objectContaining({ from: '2026-11-01', emailStatus: 'FAILED' }),
    );
    const url = TestBed.inject(Router).url;
    expect(url).toContain('from=2026-11-01');
    expect(url).toContain('emailStatus=FAILED');
  });
});

describe('correspondence filters (requirement 218)', () => {
  it('turn property, contact and period of the URL into parameters of the API', () => {
    expect(
      correspondenceFilters({
        propertyId: ['7'],
        contactId: ['12'],
        from: ['2026-01-01'],
        to: ['2026-03-31'],
      }),
    ).toEqual({ propertyId: 7, contactId: 12, from: '2026-01-01', to: '2026-03-31' });
    expect(correspondenceFilters({ propertyId: ['x'], contactId: ['-1'] })).toEqual({});
    expect(correspondenceFilters(undefined)).toEqual({});
  });

  it('are passed to the letters and the emails of the correspondence', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listLetterTemplates
          ? Promise.resolve([])
          : Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 }),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [LettersPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: SaveFeedback, useValue: feedback },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: {
            canWriteLetters: () => true,
            canEditTemplates: () => true,
            canSeePersonalData: () => true,
          },
        },
      ],
    }).compileComponents();
    await TestBed.inject(Router).navigateByUrl('/?propertyId=7&from=2026-01-01&to=2026-03-31');
    const fixture = TestBed.createComponent(LettersPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(api.invoke).toHaveBeenCalledWith(
      listLetters,
      expect.objectContaining({ propertyId: 7, from: '2026-01-01', to: '2026-03-31' }),
    );
    expect(element.querySelector('[data-testid="letter-property-filter"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="letter-contact-filter"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="letter-period"]')).not.toBeNull();
  });
});

describe('SerialLetterDialog', () => {
  it('writes to all current leases until the selection changes', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listLetterTemplates:
            return Promise.resolve([appointment, order]);
          case listLeases:
            return Promise.resolve({
              items: [
                {
                  id: 1,
                  reference: 'M-1',
                  status: 'ACTIVE',
                  unitNames: ['WE 01'],
                  tenantNames: [],
                },
                { id: 2, reference: 'M-2', status: 'TERMINATED', unitNames: [], tenantNames: [] },
                { id: 3, reference: 'M-3', status: 'ENDED', unitNames: [], tenantNames: [] },
              ],
            });
          case getProperty:
            return Promise.resolve({ id: 7, jurisdiction: 'DE' });
          default:
            return Promise.resolve({ letterIds: [5, 6], emailed: 1, postLetterIds: [6] });
        }
      }),
    };
    const dialogRef = { close: vi.fn() };
    const fixture = await setup(SerialLetterDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: { propertyId: 7 } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const component = fixture.componentInstance as unknown as {
      choose(id: number): void;
      toggle(id: number): void;
    };

    expect(element.querySelector('[data-testid="serial-lease-3"]')).toBeNull();
    component.choose(3);
    component.toggle(2);
    fixture.detectChanges();
    click(element, 'serial-email');
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(writeSerialLetters, {
      propertyId: 7,
      body: {
        templateId: 3,
        subject: appointment.subject,
        body: appointment.body,
        channel: 'EMAIL',
        leaseIds: [1],
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({
      letterIds: [5, 6],
      emailed: 1,
      postLetterIds: [6],
    });
  });

  it('warns about German law in a text for a property outside Germany (requirement 217)', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listLetterTemplates:
            return Promise.resolve([appointment]);
          case listLeases:
            return Promise.resolve({ items: [] });
          case getProperty:
            return Promise.resolve({ id: 7, jurisdiction: 'AT' });
          default:
            return Promise.resolve({});
        }
      }),
    };
    const fixture = await setup(SerialLetterDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { propertyId: 7 } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const body = element.querySelector<HTMLTextAreaElement>('[data-testid="serial-body"]')!;
    const warning = () => element.querySelector('[data-testid="serial-jurisdiction-warning"]');

    body.value = 'Nach § 556 BGB rechnen wir ab.';
    body.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(warning()?.textContent).toContain('refers to German law');

    body.value = 'Wir rechnen ab.';
    body.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(warning()).toBeNull();
  });
});

describe('LetterActions', () => {
  function configure(result: unknown) {
    const api = { invoke: vi.fn().mockResolvedValue(new Blob(['%PDF'])) };
    const emails = { queued: vi.fn() };
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: EmailFeedback, useValue: emails },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(result) }) } },
      ],
    });
    globalThis.URL.createObjectURL = vi.fn(() => 'blob:x');
    globalThis.URL.revokeObjectURL = vi.fn();
    return { api, emails, actions: TestBed.inject(LetterActions) };
  }

  it('downloads a letter by post and confirms an email', async () => {
    const { api, emails, actions } = configure({
      letter: { id: 9, channel: 'POST', documentId: 30 },
      withoutEmail: [],
    });
    expect(await actions.write({ leaseId: 1 })).toBe(true);
    expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 30 });
    expect(emails.queued).not.toHaveBeenCalled();
  });

  it('prints the serial letters that go by post', async () => {
    const { api, actions } = configure({
      letterIds: [5, 6],
      emailed: 1,
      postLetterIds: [6],
      german: 1,
      english: 1,
    });
    const error = vi.spyOn(TestBed.inject(Notify), 'error');
    expect(await actions.serial(7)).toBe(true);
    expect(api.invoke).toHaveBeenCalledWith(downloadLetters, { ids: [6] });
    // Requirement 217: the letters per language, with the email message.
    expect(error).toHaveBeenCalledWith(
      '2 letters written: 1 in German, 1 in English. 1 emails will be sent; 1 letters by post.',
    );
  });

  it('confirms serial letters by post with their languages', async () => {
    const { actions } = configure({
      letterIds: [5, 6, 7],
      emailed: 0,
      postLetterIds: [5, 6, 7],
      german: 3,
      english: 0,
    });
    const confirm = vi.spyOn(TestBed.inject(Notify), 'confirm');
    expect(await actions.serial(7)).toBe(true);
    expect(confirm).toHaveBeenCalledWith('3 letters written: 3 in German, 0 in English.');
  });
});
