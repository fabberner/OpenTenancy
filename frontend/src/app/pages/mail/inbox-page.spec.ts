import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import {
  Api,
  downloadMailboxAttachment,
  downloadMailboxMessage,
  getMailboxMessage,
  listCostTypes,
  listProperties,
  readEInvoice,
  markMailboxMessageTakenOver,
  listMailboxFolders,
  listMailboxMessages,
  listMailboxes,
  moveMailboxMessage,
  setMailboxMessageSeen,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { InboxPage, forwardSubject } from './inbox-page';
import { dialogSize } from '../../core/dialog/dialog-size';

const MAILBOX = {
  id: 4,
  address: 'info@hausverwaltung.example',
  displayName: 'Hausverwaltung',
  shared: true,
  manageable: true,
  authKind: 'PASSWORD',
  imapHost: 'imap.example',
  imapPort: 993,
  imapSecurity: 'SSL',
  smtpHost: 'smtp.example',
  smtpPort: 587,
  smtpSecurity: 'STARTTLS',
  username: 'info',
  signInStored: true,
  version: 0,
};

describe('InboxPage', () => {
  async function render(
    mailboxes: unknown[],
    dialogResult: unknown = undefined,
    query: Record<string, string> = {},
  ) {
    const snackBar = { open: vi.fn() };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listMailboxes
            ? mailboxes
            : fn === listMailboxFolders
              ? ['INBOX', 'Sent']
              : fn === listMailboxMessages
                ? {
                    items: [
                      {
                        uid: 17,
                        subject: 'Heizung kalt',
                        from: 'Jonas Schulz',
                        fromAddress: 'jonas@example.com',
                        date: '2026-12-04T08:00:00Z',
                        seen: false,
                        attachments: true,
                      },
                      {
                        uid: 18,
                        subject: 'Zählerstand',
                        from: 'Mia Berg',
                        fromAddress: 'mia@example.com',
                        date: '2026-12-03T08:00:00Z',
                        seen: true,
                        attachments: false,
                      },
                    ],
                    totalItems: 2,
                  }
                : fn === getMailboxMessage
                  ? {
                      uid: 17,
                      subject: 'Heizung kalt',
                      from: 'Jonas Schulz',
                      fromAddress: 'jonas@example.com',
                      to: ['info@hausverwaltung.example'],
                      cc: [],
                      date: '2026-12-04T08:00:00Z',
                      text: 'Die Heizung im 2. OG ist kalt.',
                      attachments: [
                        { index: 0, fileName: 'foto.jpg', eInvoice: false },
                        { index: 1, fileName: 'rechnung.xml', eInvoice: true },
                      ],
                      messageId: '<abc@example.com>',
                    }
                  : fn === downloadMailboxMessage || fn === downloadMailboxAttachment
                    ? new Blob(['raw'])
                    : fn === readEInvoice
                      ? {
                          typeCode: '380',
                          creditNote: false,
                          propertyId: 7,
                          seller: { ibans: [] },
                          lines: [],
                          warnings: [],
                        }
                      : fn === listProperties
                        ? { items: [{ id: 7, name: 'Lindenhof' }] }
                        : fn === listCostTypes
                          ? []
                          : undefined,
        ),
      ),
    };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(dialogResult) })) };
    await TestBed.configureTestingModule({
      imports: [InboxPage, translocoTesting()],
      providers: [
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap(query) } },
        },
        { provide: MatSnackBar, useValue: snackBar },
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: MatDialog, useValue: dialog },
        {
          provide: CurrentUserService,
          useValue: {
            isAdmin: () => true,
            canWriteLetters: () => true,
            canSeePersonalData: () => true,
            canEditAccounting: () => true,
          },
        },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(InboxPage);
    await fixture.whenStable();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api, dialog, snackBar };
  }

  it('invites to connect a mailbox while there is none', async () => {
    const { fixture, byTestId, dialog } = await render([]);

    expect(byTestId('inbox-empty')).not.toBeNull();
    byTestId('mailbox-connect')?.click();
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(expect.anything(), {
      data: { mayShare: true },
      ...dialogSize('m'),
    });
  });

  it('lists the messages of the first mailbox and opens one with its attachments', async () => {
    const { fixture, byTestId, api } = await render([MAILBOX]);

    expect(api.invoke).toHaveBeenCalledWith(listMailboxMessages, {
      id: 4,
      folder: 'INBOX',
      page: 0,
      size: 25,
    });
    const message = byTestId('inbox-message-17');
    expect(message?.textContent).toContain('Heizung kalt');
    expect(message?.classList).toContain('unread');

    message?.click();
    await fixture.whenStable();
    expect(byTestId('inbox-text')?.textContent).toContain('Heizung im 2. OG');
    expect(byTestId('inbox-attachment-0')?.textContent).toContain('foto.jpg');

    byTestId('inbox-unread')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setMailboxMessageSeen, {
      id: 4,
      uid: 17,
      folder: 'INBOX',
      body: { seen: false },
    });
  });

  it('records an e-invoice attachment as bill (requirement 182)', async () => {
    const { fixture, byTestId, api, dialog } = await render([MAILBOX], { id: 5 });
    byTestId('inbox-message-17')?.click();
    await fixture.whenStable();
    expect(byTestId('inbox-e-invoice-0')).toBeNull();
    expect(byTestId('inbox-e-invoice-1')?.textContent).toContain('E-invoice');

    byTestId('inbox-record-bill-1')?.click();
    await vi.waitFor(() => expect(dialog.open).toHaveBeenCalled());
    expect(api.invoke).toHaveBeenCalledWith(downloadMailboxAttachment, {
      id: 4,
      uid: 17,
      index: 1,
      folder: 'INBOX',
    });
    expect(api.invoke).toHaveBeenCalledWith(readEInvoice, { body: { file: expect.any(File) } });
    expect(dialog.open).toHaveBeenCalledWith(expect.anything(), {
      ...dialogSize('l'),
      data: expect.objectContaining({
        propertyId: 7,
        file: expect.any(File),
        eInvoice: expect.objectContaining({ typeCode: '380' }),
      }),
    });
  });

  it('takes an email into the correspondence and marks it in the mailbox', async () => {
    const { fixture, byTestId, api, dialog } = await render([MAILBOX], {
      note: { id: 3 },
      unsupported: [],
    });
    byTestId('inbox-message-17')?.click();
    await fixture.whenStable();

    expect(byTestId('inbox-take-over')).not.toBeNull();
    byTestId('inbox-take-over')?.click();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(downloadMailboxMessage, {
      id: 4,
      uid: 17,
      folder: 'INBOX',
    });
    const data = (dialog.open.mock.calls.at(-1) as unknown[])[1] as { data: { eml: File } };
    expect(data.data.eml.name).toBe('email.eml');
    expect(api.invoke).toHaveBeenCalledWith(markMailboxMessageTakenOver, {
      id: 4,
      uid: 17,
      folder: 'INBOX',
    });
  });

  it('answers an email from the same mailbox with the quoted text', async () => {
    const { fixture, byTestId, dialog } = await render([MAILBOX]);
    byTestId('inbox-message-17')?.click();
    await fixture.whenStable();

    byTestId('inbox-reply')?.click();
    await fixture.whenStable();
    const data = (dialog.open.mock.calls.at(-1) as unknown[])[1] as {
      data: { to: string[]; subject: string; text: string; inReplyTo: string; mailboxId: number };
    };
    expect(data.data).toEqual(
      expect.objectContaining({
        mailboxId: 4,
        to: ['jonas@example.com'],
        subject: 'Re: Heizung kalt',
        inReplyTo: '<abc@example.com>',
      }),
    );
    expect(data.data.text).toContain('> Die Heizung im 2. OG ist kalt.');
  });

  it('takes over several emails one after the other, with skip and cancel (requirement 218)', async () => {
    const { fixture, byTestId, api, dialog, snackBar } = await render([MAILBOX]);
    expect(byTestId('inbox-take-over-selected')).toBeNull();
    byTestId('inbox-select-18')?.querySelector('input')?.click();
    byTestId('inbox-select-17')?.querySelector('input')?.click();
    await fixture.whenStable();
    expect(byTestId('inbox-take-over-selected')?.textContent).toContain('Take over (2)');

    dialog.open
      .mockReturnValueOnce({ afterClosed: () => of({ note: { id: 3 }, unsupported: [] }) })
      .mockReturnValueOnce({ afterClosed: () => of('skip') });
    byTestId('inbox-take-over-selected')?.click();
    await vi.waitFor(() =>
      expect(snackBar.open).toHaveBeenCalledWith(
        'Emails taken over: 1, skipped: 1.',
        undefined,
        expect.anything(),
      ),
    );
    // In the order of the list, each from its own email.
    const sequences = dialog.open.mock.calls.map(
      (call) => ((call as unknown[])[1] as { data: { sequence: unknown } }).data.sequence,
    );
    expect(sequences).toEqual([
      { index: 1, count: 2 },
      { index: 2, count: 2 },
    ]);
    expect(api.invoke).toHaveBeenCalledWith(downloadMailboxMessage, {
      id: 4,
      uid: 18,
      folder: 'INBOX',
    });
    const marked = api.invoke.mock.calls.filter((call) => call[0] === markMailboxMessageTakenOver);
    expect(marked).toEqual([[markMailboxMessageTakenOver, { id: 4, uid: 17, folder: 'INBOX' }]]);
    await fixture.whenStable();
    expect(byTestId('inbox-selection')).toBeNull();

    // Cancel stops the rest.
    dialog.open.mockClear();
    byTestId('inbox-select-17')?.querySelector('input')?.click();
    byTestId('inbox-select-18')?.querySelector('input')?.click();
    await fixture.whenStable();
    dialog.open.mockReturnValueOnce({ afterClosed: () => of(undefined) });
    byTestId('inbox-take-over-selected')?.click();
    await vi.waitFor(() => expect(byTestId('inbox-selection')).toBeNull());
    expect(dialog.open).toHaveBeenCalledTimes(1);
  });

  it('moves the open email to another folder (requirement 218)', async () => {
    const { fixture, byTestId, api, snackBar } = await render([MAILBOX]);
    byTestId('inbox-message-17')?.click();
    await fixture.whenStable();

    byTestId('inbox-move')?.click();
    await fixture.whenStable();
    const target = document.querySelector<HTMLElement>('[data-testid="inbox-move-Sent"]');
    expect(document.querySelector('[data-testid="inbox-move-INBOX"]')).toBeNull();
    target?.click();
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenCalledWith(moveMailboxMessage, {
        id: 4,
        uid: 17,
        folder: 'INBOX',
        body: { target: 'Sent' },
      }),
    );
    await vi.waitFor(() =>
      expect(snackBar.open).toHaveBeenCalledWith(
        'The email was moved to Sent.',
        undefined,
        expect.anything(),
      ),
    );
    await fixture.whenStable();
    expect(byTestId('inbox-subject')).toBeNull();
  });

  it('forwards an email with its attachments and no recipient (requirement 218)', async () => {
    const { fixture, byTestId, dialog } = await render([MAILBOX]);
    byTestId('inbox-message-17')?.click();
    await fixture.whenStable();

    byTestId('inbox-forward')?.click();
    await fixture.whenStable();
    const data = (
      (dialog.open.mock.calls.at(-1) as unknown[])[1] as { data: Record<string, unknown> }
    ).data;
    expect(data).toEqual(
      expect.objectContaining({
        mailboxId: 4,
        subject: 'Fwd: Heizung kalt',
        forward: {
          folder: 'INBOX',
          uid: 17,
          attachments: [
            { index: 0, fileName: 'foto.jpg' },
            { index: 1, fileName: 'rechnung.xml' },
          ],
        },
      }),
    );
    expect(data['to']).toBeUndefined();
    expect(data['inReplyTo']).toBeUndefined();
    expect(data['text']).toContain('---------- Forwarded message ----------');
    expect(data['text']).toContain('From: Jonas Schulz <jonas@example.com>');
    expect(data['text']).toContain('Die Heizung im 2. OG ist kalt.');
  });

  it('puts no second prefix before a forwarded subject', () => {
    expect(forwardSubject('Heizung', 'Fwd: ')).toBe('Fwd: Heizung');
    expect(forwardSubject('WG: Heizung', 'Fwd: ')).toBe('WG: Heizung');
    expect(forwardSubject('fw: Heizung', 'Fwd: ')).toBe('fw: Heizung');
    expect(forwardSubject('FWD: Heizung', 'WG: ')).toBe('FWD: Heizung');
  });

  it('opens the mailbox signed in with Google after the provider sent the browser back', async () => {
    const google = { ...MAILBOX, id: 9, authKind: 'OAUTH_GOOGLE', address: 'v@gmail.example' };
    const { api, snackBar } = await render([MAILBOX, google], undefined, {
      oauth: 'connected',
      mailbox: '9',
    });

    expect(api.invoke).toHaveBeenCalledWith(listMailboxFolders, { id: 9 });
    expect(snackBar.open).toHaveBeenCalledWith('The mailbox is connected.', undefined, {
      duration: 8000,
    });
  });
});
