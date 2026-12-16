import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import {
  Api,
  createMailbox,
  deleteMailbox,
  listMailboxOAuthProviders,
  startMailboxOAuth,
  testMailbox,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { MailboxDialog, MailboxDialogData } from './mailbox-dialog';

describe('MailboxDialog', () => {
  async function render(data: MailboxDialogData, failure?: string, providers: string[] = []) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listMailboxOAuthProviders
          ? Promise.resolve(providers)
          : fn === startMailboxOAuth
            ? Promise.resolve({ url: 'https://login.example/authorize?state=x' })
            : fn === testMailbox && failure
              ? Promise.reject(new HttpErrorResponse({ status: 409, error: { code: failure } }))
              : Promise.resolve(fn === createMailbox ? { id: 9 } : undefined),
      ),
    };
    const ref = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [MailboxDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: ref },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: () => ({ afterClosed: () => of(true) }) } })
      .compileComponents();
    const fixture = TestBed.createComponent(MailboxDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    return { fixture, byTestId, type, api, ref };
  }

  it('takes the address as user name, tests and saves a shared mailbox', async () => {
    const { fixture, byTestId, type, api, ref } = await render({ mayShare: true, shared: true });

    type('mailbox-address', 'info@hausverwaltung.example');
    type('mailbox-imap-host', 'imap.ionos.de');
    type('mailbox-smtp-host', 'smtp.ionos.de');
    type('mailbox-password', 'secret');
    fixture.detectChanges();
    expect((byTestId('mailbox-username') as HTMLInputElement).value).toBe(
      'info@hausverwaltung.example',
    );

    byTestId('mailbox-test')?.click();
    await fixture.whenStable();
    expect(byTestId('mailbox-test-result')?.textContent).toContain('IMAP and SMTP');

    byTestId('mailbox-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createMailbox, {
      body: expect.objectContaining({
        address: 'info@hausverwaltung.example',
        shared: true,
        username: 'info@hausverwaltung.example',
        password: 'secret',
        imapPort: 993,
        smtpSecurity: 'STARTTLS',
      }),
    });
    expect(ref.close).toHaveBeenCalledWith({ id: 9 });
  });

  it('names a rejected password', async () => {
    const { fixture, byTestId, type } = await render({ mayShare: false }, 'MAIL_AUTHENTICATION');

    type('mailbox-address', 'me@example.com');
    type('mailbox-imap-host', 'imap.example.com');
    type('mailbox-smtp-host', 'smtp.example.com');
    type('mailbox-password', 'wrong');
    fixture.detectChanges();
    expect(byTestId('mailbox-shared')).toBeNull();
    byTestId('mailbox-test')?.click();
    await fixture.whenStable();
    expect(byTestId('mailbox-test-result')?.textContent).toContain('app password');
  });

  it('removes an existing mailbox after confirmation', async () => {
    const mailbox = { id: 4, address: 'a@example.com', version: 2, shared: false } as never;
    const { fixture, byTestId, api, ref } = await render({ mailbox, mayShare: false });

    byTestId('mailbox-delete')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deleteMailbox, { id: 4, version: 2 });
    expect(ref.close).toHaveBeenCalledWith('deleted');
  });

  it('offers signing in with the registered providers only (requirement 161)', async () => {
    const { fixture, byTestId, api } = await render({ mayShare: true }, undefined, ['GOOGLE']);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(byTestId('mailbox-oauth-MICROSOFT')).toBeNull();
    const navigate = vi
      .spyOn(
        fixture.componentInstance as unknown as { navigate: (url: string) => void },
        'navigate',
      )
      .mockImplementation(() => undefined);
    byTestId('mailbox-oauth-GOOGLE')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(startMailboxOAuth, {
      body: { provider: 'GOOGLE', shared: false },
    });
    expect(navigate).toHaveBeenCalledWith('https://login.example/authorize?state=x');
  });

  it('shows no sign-in buttons without registered providers', async () => {
    const { fixture, byTestId } = await render({ mayShare: true });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(byTestId('mailbox-oauth')).toBeNull();
  });
});
