import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';

import { Api, listCorrespondenceRecipients, listMailboxes, sendMailboxEmail } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import {
  SendEmailDialog,
  SendEmailDialogData,
  addresses,
  documentEmail,
} from './send-email-dialog';

describe('SendEmailDialog', () => {
  const mailboxes = [
    { id: 1, address: 'info@hv.example', shared: true },
    { id: 2, address: 'me@hv.example', shared: false },
  ];

  async function render(data: SendEmailDialogData, list: unknown[] = mailboxes, failure?: unknown) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listMailboxes
          ? Promise.resolve(list)
          : fn === listCorrespondenceRecipients
            ? Promise.resolve([
                { contactId: 4, name: 'Schulz, Jonas', address: 'jonas@example.com' },
              ])
            : fn === sendMailboxEmail && failure
              ? Promise.reject(failure)
              : Promise.resolve({ noteId: 3 }),
      ),
    };
    const ref = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [SendEmailDialog, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: ref },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SendEmailDialog);
    await fixture.whenStable();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api, ref };
  }

  const letter = documentEmail({
    id: 30,
    fileName: 'Mieterhöhung.pdf',
    leaseId: 12,
    propertyId: 7,
  });

  it('proposes the tenants, sends from the own mailbox and keeps the email at the lease', async () => {
    const { fixture, byTestId, api, ref } = await render(letter);

    expect(byTestId('send-attachments')?.textContent).toContain('Mieterhöhung.pdf');
    expect((byTestId('send-subject') as HTMLInputElement).value).toBe('Mieterhöhung');
    (byTestId('send-proposals')?.querySelector('mat-chip') as HTMLElement).click();
    fixture.detectChanges();
    expect((byTestId('send-to') as HTMLInputElement).value).toBe('jonas@example.com');

    byTestId('send-submit')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(listCorrespondenceRecipients, { leaseId: 12 });
    expect(api.invoke).toHaveBeenCalledWith(sendMailboxEmail, {
      id: 2,
      body: expect.objectContaining({
        to: ['jonas@example.com'],
        subject: 'Mieterhöhung',
        documentIds: [30],
        places: [{ leaseId: 12 }],
      }),
    });
    expect(ref.close).toHaveBeenCalledWith(true);
  });

  it('explains how to connect a mailbox when there is none', async () => {
    const { byTestId } = await render(letter, []);

    expect(byTestId('send-no-mailbox')).not.toBeNull();
    expect(byTestId('send-submit')).toBeNull();
  });

  it('names attachments that are too large', async () => {
    const failure = new HttpErrorResponse({
      status: 400,
      error: {
        code: 'VALIDATION_FAILED',
        errors: [{ field: 'documentIds', code: 'AttachmentsTooLarge' }],
      },
    });
    const { fixture, byTestId } = await render(
      { ...letter, to: ['jonas@example.com'] },
      mailboxes,
      failure,
    );

    byTestId('send-submit')?.click();
    await fixture.whenStable();
    expect(byTestId('send-problem')?.textContent).toContain('20 MB');
  });

  it('forwards an email with the attachments that were not removed (requirement 218)', async () => {
    const { fixture, byTestId, api } = await render({
      mailboxId: 1,
      to: ['hausmeister@example.com'],
      subject: 'Fwd: Heizung kalt',
      text: 'Bitte ansehen.',
      forward: {
        folder: 'INBOX',
        uid: 17,
        attachments: [
          { index: 0, fileName: 'foto.jpg' },
          { index: 1, fileName: 'rechnung.pdf' },
        ],
      },
    });

    expect(fixture.nativeElement.querySelector('h2')?.textContent).toContain('Forward');
    expect(byTestId('send-forward-attachments')?.textContent).toContain('rechnung.pdf');
    byTestId('send-forward-attachment-0')?.querySelector<HTMLElement>('[matChipRemove]')?.click();
    await fixture.whenStable();
    expect(byTestId('send-forward-attachment-0')).toBeNull();

    byTestId('send-submit')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(sendMailboxEmail, {
      id: 1,
      body: expect.objectContaining({
        to: ['hausmeister@example.com'],
        subject: 'Fwd: Heizung kalt',
        forward: { folder: 'INBOX', uid: 17, attachments: [1] },
      }),
    });
    const body = (
      api.invoke.mock.calls.find((call) => call[0] === sendMailboxEmail) as unknown[]
    )[1] as {
      body: Record<string, unknown>;
    };
    expect(body.body['inReplyTo']).toBeUndefined();
  });

  it('names an email to forward that is gone', async () => {
    const failure = new HttpErrorResponse({ status: 404, error: { code: 'MAIL_MESSAGE_GONE' } });
    const { fixture, byTestId } = await render(
      {
        mailboxId: 1,
        to: ['hausmeister@example.com'],
        subject: 'Fwd: Heizung kalt',
        forward: { folder: 'INBOX', uid: 17, attachments: [] },
      },
      mailboxes,
      failure,
    );

    byTestId('send-submit')?.click();
    await fixture.whenStable();
    expect(byTestId('send-problem')?.textContent).toContain('no longer in its folder');
  });

  it('reads several addresses', () => {
    expect(addresses('a@example.com, b@example.com;c@example.com ')).toEqual([
      'a@example.com',
      'b@example.com',
      'c@example.com',
    ]);
  });
});
