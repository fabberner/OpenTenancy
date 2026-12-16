import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideRouter } from '@angular/router';

import {
  Api,
  ConfirmationLinkResponse,
  PublicConfirmationResponse,
  confirmPublicConfirmation,
  declinePublicConfirmation,
  getPublicConfirmation,
  getPublicConfirmationDocument,
  listConfirmations,
  listContactDocuments,
  listLeaseDocuments,
  listLeaseMandates,
  listPortalConfirmations,
  resendConfirmation,
  sendForConfirmation,
  withdrawConfirmation,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PortalConfirmationsPage } from '../portal/portal-confirmations-page';
import { ConfirmationDialog, ConfirmationDialogData } from './confirmation-dialog';
import { ConfirmationSection } from './confirmation-section';
import { PublicConfirmationPage } from './public-confirmation-page';
import { sendableKinds } from './send-for-confirmation';

const view: PublicConfirmationResponse = {
  kind: 'HANDOVER',
  title: 'Übergabeprotokoll Einzug',
  statement: 'Ich bestätige, dass das Übergabeprotokoll die Übergabe richtig wiedergibt.',
  message: 'Danke für die Übergabe.',
  recipientName: 'Schulz, Jonas',
  management: 'Demo Hausverwaltung',
  managementEmail: 'info@verwaltung.example',
  status: 'OPENED',
  validUntil: '2026-12-21T10:00:00Z',
  actionsAllowed: true,
};

const user = (permissions: { master?: boolean; letters?: boolean; accounting?: boolean }) => ({
  canEditMasterData: signal(!!permissions.master).asReadonly(),
  canWriteLetters: signal(!!permissions.letters).asReadonly(),
  canEditAccounting: signal(!!permissions.accounting).asReadonly(),
});

describe('sendableKinds', () => {
  it('offers the kinds by permission: protocols, letters and documents, mandates', () => {
    const all = [
      'HANDOVER',
      'KEY_RECEIPT',
      'HOUSE_RULES',
      'RENT_INCREASE',
      'SEPA_MANDATE',
      'DOCUMENT',
    ] as const;
    expect(sendableKinds(user({ master: true }), all)).toEqual([
      'HANDOVER',
      'KEY_RECEIPT',
      'HOUSE_RULES',
    ]);
    expect(sendableKinds(user({ letters: true }), all)).toEqual(['RENT_INCREASE', 'DOCUMENT']);
    expect(sendableKinds(user({ accounting: true }), all)).toEqual(['SEPA_MANDATE']);
  });
});

describe('PublicConfirmationPage (requirement 185)', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(confirmation: PublicConfirmationResponse | Error) {
    URL.createObjectURL = vi.fn(() => 'blob:pdf');
    URL.revokeObjectURL = vi.fn();
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getPublicConfirmation
          ? confirmation instanceof Error
            ? Promise.reject(confirmation)
            : Promise.resolve(confirmation)
          : fn === getPublicConfirmationDocument
            ? Promise.resolve(new Blob(['%PDF']))
            : Promise.resolve(undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PublicConfirmationPage, translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(PublicConfirmationPage);
    fixture.componentRef.setInput('token', 'tok');
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows the document and the text and confirms with name and signature', async () => {
    const { fixture, byTestId } = await render(view);
    expect(byTestId('public-confirmation-title')?.textContent).toContain(
      'Übergabeprotokoll Einzug',
    );
    expect(byTestId('public-confirmation-statement')?.textContent).toContain('richtig wiedergibt');
    expect(byTestId('public-confirmation-note')?.textContent).toContain('Danke');
    expect(byTestId('public-confirmation-holder')).toBeNull();
    expect(api.invoke).toHaveBeenCalledWith(getPublicConfirmationDocument, { token: 'tok' });
    expect((byTestId('public-confirmation-confirm') as HTMLButtonElement).disabled).toBe(true);

    const page = fixture.componentInstance as unknown as {
      typedName: string;
      accepted: boolean;
      signature: string;
      confirm: () => Promise<void>;
    };
    page.typedName = ' Jonas Schulz ';
    page.accepted = true;
    page.signature = 'data:image/png;base64,AAAA';
    await page.confirm();
    expect(api.invoke).toHaveBeenCalledWith(confirmPublicConfirmation, {
      token: 'tok',
      body: {
        typedName: 'Jonas Schulz',
        accepted: true,
        signature: 'data:image/png;base64,AAAA',
        accountHolder: undefined,
        iban: undefined,
      },
    });
  });

  it('asks account holder and IBAN for a SEPA mandate and declines with a reason', async () => {
    const { fixture, byTestId } = await render({
      ...view,
      kind: 'SEPA_MANDATE',
      mandate: { reference: 'M-000001-01', creditor: 'Demo Hausverwaltung', debtorName: 'Jonas' },
    });
    expect(byTestId('public-confirmation-holder')).not.toBeNull();
    expect(byTestId('public-confirmation-iban')).not.toBeNull();
    const page = fixture.componentInstance as unknown as {
      typedName: string;
      accepted: boolean;
      accountHolder: string;
      iban: string;
      reason: string;
      confirm: () => Promise<void>;
      decline: () => Promise<void>;
    };
    page.typedName = 'Jonas Schulz';
    page.accepted = true;
    page.accountHolder = 'Jonas Schulz ';
    page.iban = 'DE02 1203 0000 0000 2020 51';
    await page.confirm();
    expect(api.invoke).toHaveBeenCalledWith(confirmPublicConfirmation, {
      token: 'tok',
      body: expect.objectContaining({
        accountHolder: 'Jonas Schulz',
        iban: 'DE02 1203 0000 0000 2020 51',
      }),
    });
    page.reason = ' Falsches Konto ';
    await page.decline();
    expect(api.invoke).toHaveBeenCalledWith(declinePublicConfirmation, {
      token: 'tok',
      body: { reason: 'Falsches Konto' },
    });
  });

  it('names an answered, expired or unknown link', async () => {
    const answered = await render({
      ...view,
      status: 'CONFIRMED',
      actionsAllowed: false,
      closed: 'ANSWERED',
      answeredAt: '2026-12-08T09:00:00Z',
    });
    expect(answered.byTestId('public-confirmation-closed')?.textContent).toContain('you confirmed');
    expect(answered.byTestId('public-confirmation-form')).toBeNull();
    TestBed.resetTestingModule();
    const expired = await render({ ...view, actionsAllowed: false, closed: 'EXPIRED' });
    expect(expired.byTestId('public-confirmation-closed')?.textContent).toContain('expired');
    TestBed.resetTestingModule();
    const gone = await render(new Error('404'));
    expect(gone.byTestId('public-confirmation-gone')).not.toBeNull();
  });
});

describe('ConfirmationDialog', () => {
  const leaseDocuments = [
    { id: 7, fileName: 'Protokoll.pdf', mimeType: 'application/pdf', category: 'PROTOCOL' },
    { id: 8, fileName: 'Foto.jpg', mimeType: 'image/jpeg', category: 'PICTURE' },
  ];

  async function render(
    data: ConfirmationDialogData,
    result: unknown = {},
    documents: readonly object[] = leaseDocuments,
  ) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listLeaseDocuments || fn === listContactDocuments
            ? { items: documents }
            : fn === listLeaseMandates
              ? [
                  { id: 3, status: 'PENDING', reference: 'M-1-01', debtorName: 'Jonas' },
                  { id: 4, status: 'ACTIVE', reference: 'M-1-00', debtorName: 'Jonas' },
                ]
              : result,
        ),
      ),
    };
    const close = vi.fn();
    await TestBed.configureTestingModule({
      imports: [ConfirmationDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ConfirmationDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    return {
      fixture,
      api,
      close,
      component: fixture.componentInstance as unknown as {
        send: () => Promise<void>;
        toggle: (id: number, checked: boolean) => void;
        form: {
          controls: {
            subjectId: { setValue: (v: number) => void };
            documentId: { setErrors: (e: object) => void; markAsTouched: () => void };
          };
        };
        documents: { value: () => { options: { id: number }[]; leaseContractsLeftOut: boolean } };
      },
    };
  }

  const parties = [
    { id: 1, contactId: 11, contactName: 'Schulz, Jonas', role: 'TENANT' as const, version: 0 },
    { id: 2, contactId: 12, contactName: 'Schulz, Pia', role: 'TENANT' as const, version: 0 },
    { id: 3, contactId: 13, contactName: 'Bürge, Otto', role: 'GUARANTOR' as const, version: 0 },
  ];

  it('sends a handover protocol to the current tenants', async () => {
    const { fixture, api, close, component } = await render(
      {
        leaseId: 5,
        propertyId: 2,
        parties,
        kinds: ['HANDOVER', 'DOCUMENT'],
        kind: 'HANDOVER',
        documentId: 7,
      },
      { id: 1, recipients: [] },
    );
    // Only PDFs are offered.
    expect(component.documents.value().options.map((d) => d.id)).toEqual([7]);
    expect(
      fixture.nativeElement.querySelector('[data-testid="confirmation-lease-contract-hint"]'),
    ).toBeNull();
    await component.send();
    expect(api.invoke).toHaveBeenCalledWith(sendForConfirmation, {
      body: {
        kind: 'HANDOVER',
        documentId: 7,
        leaseId: 5,
        contactId: undefined,
        subjectId: undefined,
        recipientContactIds: [11, 12],
        message: undefined,
      },
    });
    expect(close).toHaveBeenCalledWith({ id: 1, recipients: [] });
  });

  it('offers no lease contract, with a hint on the written form (requirement 185, decision 628)', async () => {
    const { fixture, component } = await render(
      { leaseId: 5, parties, kinds: ['DOCUMENT'], kind: 'DOCUMENT' },
      {},
      [
        ...leaseDocuments,
        { id: 9, fileName: 'Mietvertrag.pdf', mimeType: 'application/pdf', category: 'CONTRACT' },
      ],
    );
    expect(component.documents.value().options.map((d) => d.id)).toEqual([7]);
    const element = fixture.nativeElement as HTMLElement;
    expect(
      element.querySelector('[data-testid="confirmation-lease-contract-hint"]')?.textContent,
    ).toContain('Lease contracts are not offered: they need the written form (§ 550 BGB).');

    // A signed scan of another category: only the server recognises it.
    component.form.controls.documentId.setErrors({ server: 'LeaseContract' });
    component.form.controls.documentId.markAsTouched();
    fixture.detectChanges();
    expect(element.querySelector('mat-error')?.textContent).toContain(
      'A lease contract needs the written form (§ 550 BGB) and cannot be confirmed by link.',
    );
  });

  it('offers the contracts of a contact', async () => {
    const { component } = await render(
      { contactId: 11, kinds: ['DOCUMENT'], kind: 'DOCUMENT' },
      {},
      [{ id: 4, fileName: 'Vereinbarung.pdf', mimeType: 'application/pdf', category: 'CONTRACT' }],
    );
    expect(component.documents.value()).toEqual({
      options: [{ id: 4, label: 'Vereinbarung.pdf' }],
      leaseContractsLeftOut: false,
    });
  });

  it('sends a pending mandate to one account holder', async () => {
    const { fixture, api, component } = await render({
      leaseId: 5,
      parties,
      kinds: ['SEPA_MANDATE'],
      kind: 'SEPA_MANDATE',
      subjectId: 3,
    });
    component.toggle(12, true);
    await fixture.whenStable();
    await component.send();
    expect(api.invoke).toHaveBeenCalledWith(sendForConfirmation, {
      body: expect.objectContaining({
        kind: 'SEPA_MANDATE',
        documentId: undefined,
        subjectId: 3,
        recipientContactIds: [12],
      }),
    });
  });
});

describe('ConfirmationSection', () => {
  const request: ConfirmationLinkResponse = {
    id: 4,
    kind: 'HANDOVER',
    documentId: 7,
    title: 'Übergabeprotokoll Einzug',
    leaseId: 5,
    createdAt: '2026-12-07T09:00:00Z',
    recipients: [
      {
        id: 21,
        contactId: 11,
        contactName: 'Schulz, Jonas',
        status: 'CONFIRMED',
        sentAt: '2026-12-07T09:00:00Z',
        emailed: true,
        answeredAt: '2026-12-07T10:00:00Z',
        typedName: 'Jonas Schulz',
        resultDocumentId: 30,
      },
      {
        id: 22,
        contactId: 12,
        contactName: 'Schulz, Pia',
        status: 'OPENED',
        sentAt: '2026-12-07T09:00:00Z',
        emailed: false,
        link: 'https://app.example/confirm/tok',
      },
    ],
  };

  it('shows the status per recipient and resends and withdraws', async () => {
    const api = {
      invoke: vi.fn((...args: unknown[]) =>
        Promise.resolve(args[0] === listConfirmations ? [request] : undefined),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [ConfirmationSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatSnackBar, useValue: { open: vi.fn() } },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        {
          provide: CurrentUserService,
          useValue: user({ master: true, letters: true, accounting: true }),
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ConfirmationSection);
    fixture.componentRef.setInput('leaseId', 5);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    expect(api.invoke).toHaveBeenCalledWith(listConfirmations, {
      leaseId: 5,
      contactId: undefined,
    });
    expect(byTestId('confirmation-recipient-21')?.textContent).toContain('Confirmed');
    expect(byTestId('confirmation-recipient-21')?.textContent).toContain('Jonas Schulz');
    expect(byTestId('confirmation-result-21')).not.toBeNull();
    // The confirmed recipient gets no new link; the open one can be copied and resent.
    expect(byTestId('confirmation-resend-21')).toBeNull();
    expect(byTestId('confirmation-copy-22')).not.toBeNull();

    byTestId('confirmation-resend-22')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(resendConfirmation, { id: 22 });

    const section = fixture.componentInstance as unknown as {
      run: (work: () => Promise<unknown>) => Promise<void>;
    };
    await section.run(() => api.invoke(withdrawConfirmation, { id: 4 }));
    expect(api.invoke).toHaveBeenCalledWith(withdrawConfirmation, { id: 4 });
  });
});

describe('PortalConfirmationsPage', () => {
  it('lists the open confirmations with the page of their link', async () => {
    const api = {
      invoke: vi.fn(() =>
        Promise.resolve([
          {
            id: 21,
            kind: 'HOUSE_RULES',
            title: 'Hausordnung 2026',
            sentAt: '2026-12-07T09:00:00Z',
            validUntil: '2026-12-21T09:00:00Z',
            path: '/confirm/tok',
          },
        ]),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [PortalConfirmationsPage, translocoTesting()],
      providers: [provideRouter([]), { provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(PortalConfirmationsPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(api.invoke).toHaveBeenCalledWith(listPortalConfirmations);
    expect(element.textContent).toContain('Hausordnung 2026');
    expect(
      element.querySelector('[data-testid="portal-confirmation-open"]')?.getAttribute('href'),
    ).toBe('/confirm/tok');
  });
});
