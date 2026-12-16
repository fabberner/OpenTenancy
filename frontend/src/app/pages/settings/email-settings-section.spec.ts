import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';

import {
  Api,
  getEmailSettings,
  listMailboxes,
  sendTestEmail,
  setSystemSenderMailbox,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { EmailSettingsSection } from './email-settings-section';

describe('EmailSettingsSection (requirement 218)', () => {
  const shared = {
    id: 4,
    address: 'info@hausverwaltung.example',
    displayName: 'Info',
    shared: true,
  };
  const personal = { id: 5, address: 'me@hausverwaltung.example', shared: false };

  async function render(systemMailbox?: { id: number; address: string }) {
    let current = systemMailbox;
    const api = {
      invoke: vi.fn((fn: unknown, params?: { body: { mailboxId?: number } }) => {
        if (fn === getEmailSettings) {
          return Promise.resolve({
            from: 'noreply@example.com',
            host: 'smtp.example.com',
            port: 587,
            configured: true,
            systemMailbox: current,
          });
        }
        if (fn === listMailboxes) {
          return Promise.resolve([shared, personal]);
        }
        if (fn === setSystemSenderMailbox) {
          current = params?.body.mailboxId ? shared : undefined;
          return Promise.resolve(undefined);
        }
        if (fn === sendTestEmail) {
          return Promise.resolve({
            sent: false,
            to: 'alice@example.com',
            problem: 'AUTHENTICATION',
          });
        }
        return Promise.reject(new Error('unexpected call'));
      }),
    };
    const feedback = { saved: vi.fn(), failed: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [EmailSettingsSection, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(EmailSettingsSection);
    await fixture.whenStable();
    await fixture.whenStable();
    const byTestId = (id: string) =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const option = (id: string) => document.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, option, api, feedback };
  }

  it('offers the installation server and the shared mailboxes and saves the choice at once', async () => {
    const { fixture, byTestId, option, api, feedback } = await render();
    expect(byTestId('email-from')?.textContent).toContain('noreply@example.com');

    byTestId('email-route')?.click();
    await fixture.whenStable();
    expect(option('email-route-installation')).not.toBeNull();
    expect(option('email-route-5')).toBeNull();
    option('email-route-4')?.click();
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenCalledWith(setSystemSenderMailbox, { body: { mailboxId: 4 } }),
    );
    await vi.waitFor(() => expect(feedback.saved).toHaveBeenCalled());
    await fixture.whenStable();
    expect(byTestId('email-from')?.textContent).toContain('info@hausverwaltung.example');
    expect(byTestId('email-settings')?.textContent).toContain(
      'Shared mailbox info@hausverwaltung.example',
    );
  });

  it('names the mailbox when the test email through it fails', async () => {
    const { fixture, byTestId } = await render({ id: 4, address: 'info@hausverwaltung.example' });

    byTestId('email-test')?.click();
    await fixture.whenStable();
    expect(byTestId('email-test-result')?.textContent).toContain(
      'The shared mailbox rejected the sign-in.',
    );
  });

  it('goes back to the mail server of the installation', async () => {
    const { fixture, byTestId, option, api } = await render({
      id: 4,
      address: 'info@hausverwaltung.example',
    });

    byTestId('email-route')?.click();
    await fixture.whenStable();
    option('email-route-installation')?.click();
    await vi.waitFor(() =>
      expect(api.invoke).toHaveBeenCalledWith(setSystemSenderMailbox, { body: {} }),
    );
  });
});
