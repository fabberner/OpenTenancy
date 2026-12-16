import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import {
  Api,
  OrganizationResponse,
  getEmailSettings,
  getOrganization,
  sendTestEmail,
  updateOrganization,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SessionService } from '../../core/auth/session.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { NAME_MAX_LENGTH, OrganizationSettingsPage } from './organization-settings-page';

describe('OrganizationSettingsPage', () => {
  const isAdmin = signal(true);
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let stored: OrganizationResponse;
  let updateError: unknown;
  let api: { invoke: ReturnType<typeof vi.fn> };

  beforeEach(async () => {
    isAdmin.set(true);
    feedback.saved.mockReset();
    feedback.failed.mockReset();
    stored = {
      id: 1,
      name: 'Demo Property Management A',
      language: 'de',
      ownerPortalCharts: true,
      sessionTimeoutMinutes: 30,
      colourScheme: 'BLUE',
      showLettersInPortal: true,
      version: 3,
    };
    updateError = undefined;
    api = {
      invoke: vi.fn(
        (
          fn: unknown,
          params?: {
            body: {
              name: string;
              accountingStartDate?: string;
              colourScheme?: OrganizationResponse['colourScheme'];
              version: number;
            };
          },
        ) => {
          if (fn === getOrganization) {
            return Promise.resolve(stored);
          }
          if (fn === getEmailSettings) {
            return Promise.resolve({
              from: 'noreply@example.com',
              host: '',
              port: 587,
              configured: false,
            });
          }
          if (fn === sendTestEmail) {
            return Promise.resolve({
              sent: false,
              to: 'alice@example.com',
              problem: 'AUTHENTICATION',
            });
          }
          if (fn === updateOrganization && params) {
            if (updateError) {
              return Promise.reject(updateError);
            }
            stored = {
              ...stored,
              name: params.body.name,
              accountingStartDate: params.body.accountingStartDate,
              colourScheme: params.body.colourScheme ?? stored.colourScheme,
              version: stored.version + 1,
            };
            return Promise.resolve(stored);
          }
          return Promise.reject(new Error('unexpected call'));
        },
      ),
    };

    await TestBed.configureTestingModule({
      imports: [OrganizationSettingsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        {
          provide: CurrentUserService,
          useValue: {
            isAdmin,
            canAdministerUsers: isAdmin,
            canSeeInstallationStatus: isAdmin,
            canExportDatev: isAdmin,
            canReadAuditLog: isAdmin,
          },
        },
        { provide: SaveFeedback, useValue: feedback },
      ],
    }).compileComponents();
  });

  async function render() {
    const fixture = TestBed.createComponent(OrganizationSettingsPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const input = () =>
      element.querySelector<HTMLInputElement>('[data-testid="organization-name"]');
    const save = () => element.querySelector<HTMLButtonElement>('[data-testid="save"]');
    return {
      fixture,
      element,
      input,
      save,
      async type(value: string) {
        const field = input()!;
        field.value = value;
        field.dispatchEvent(new Event('input'));
        field.dispatchEvent(new Event('blur'));
        await fixture.whenStable();
      },
      async submit() {
        save()!.click();
        await fixture.whenStable();
      },
    };
  }

  it('shows the name of the organization', async () => {
    const { input } = await render();

    expect(input()?.value).toBe('Demo Property Management A');
    expect(input()?.disabled).toBe(false);
  });

  it('enables saving only after a change', async () => {
    const { save, type } = await render();

    expect(save()?.disabled).toBe(true);
    await type('Hausverwaltung Müller GmbH');
    expect(save()?.disabled).toBe(false);
  });

  it('saves the trimmed name with the loaded version and confirms it', async () => {
    const { input, save, type, submit } = await render();

    await type('  Hausverwaltung Müller GmbH  ');
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateOrganization, {
      body: {
        name: 'Hausverwaltung Müller GmbH',
        language: 'de',
        ownerPortalCharts: true,
        sessionTimeoutMinutes: 30,
        colourScheme: 'BLUE',
        showLettersInPortal: true,
        version: 3,
      },
    });
    expect(input()?.value).toBe('Hausverwaltung Müller GmbH');
    expect(save()?.disabled).toBe(true);
    expect(feedback.saved).toHaveBeenCalledOnce();
  });

  it('saves the time of the automatic logout and rejects times outside 5 to 480 minutes', async () => {
    const { save, submit, fixture } = await render();
    const element = fixture.nativeElement as HTMLElement;
    const minutes = element.querySelector<HTMLInputElement>('[data-testid="session-timeout"]')!;
    expect(minutes.value).toBe('30');

    minutes.value = '481';
    minutes.dispatchEvent(new Event('input'));
    minutes.dispatchEvent(new Event('blur'));
    await fixture.whenStable();
    expect(save()?.disabled).toBe(true);
    expect(element.querySelector('[data-testid="session-timeout-error"]')).not.toBeNull();

    minutes.value = '60';
    minutes.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await submit();
    expect(api.invoke).toHaveBeenCalledWith(
      updateOrganization,
      expect.objectContaining({ body: expect.objectContaining({ sessionTimeoutMinutes: 60 }) }),
    );
  });

  it('saves the accounting start as the first day of the month', async () => {
    const { submit, fixture } = await render();
    const month = (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      '[data-testid="accounting-start"]',
    )!;

    month.value = '2026-10';
    month.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(updateOrganization, {
      body: {
        name: 'Demo Property Management A',
        accountingStartDate: '2026-10-01',
        language: 'de',
        ownerPortalCharts: true,
        sessionTimeoutMinutes: 30,
        colourScheme: 'BLUE',
        showLettersInPortal: true,
        version: 3,
      },
    });
  });

  it('sends the new version with the next save', async () => {
    const { type, submit } = await render();

    await type('First');
    await submit();
    await type('Second');
    await submit();

    expect(api.invoke).toHaveBeenLastCalledWith(updateOrganization, {
      body: {
        name: 'Second',
        language: 'de',
        ownerPortalCharts: true,
        sessionTimeoutMinutes: 30,
        colourScheme: 'BLUE',
        showLettersInPortal: true,
        version: 4,
      },
    });
  });

  it('rejects a blank name with a message at the field', async () => {
    const { element, save, type } = await render();

    await type('   ');

    expect(save()?.disabled).toBe(true);
    expect(element.querySelector('[data-testid="name-error"]')?.textContent).toContain(
      'This field is required.',
    );
  });

  it('limits the name to the backend length', async () => {
    const { input } = await render();

    expect(input()?.maxLength).toBe(NAME_MAX_LENGTH);
  });

  it('hands a failed save to the feedback, which can reload the organization', async () => {
    updateError = new HttpErrorResponse({ status: 409 });
    const { fixture, input, type, submit } = await render();

    await type('Changed');
    await submit();

    expect(input()?.value).toBe('Changed');
    expect(feedback.failed).toHaveBeenCalledOnce();
    const [error, , reload] = feedback.failed.mock.calls[0] as [unknown, unknown, () => void];
    expect(error).toBe(updateError);

    stored = { ...stored, name: 'Changed by someone else', version: 4 };
    reload();
    await fixture.whenStable();
    expect(input()?.value).toBe('Changed by someone else');
  });

  it('is read-only for users who are not administrators', async () => {
    isAdmin.set(false);
    const { element, input, save } = await render();

    expect(input()?.disabled).toBe(true);
    expect(save()).toBeNull();
    expect(element.querySelector('[data-testid="read-only-hint"]')?.textContent).toContain(
      'Only administrators can change these settings.',
    );
  });

  it('shows an error if the organization cannot be loaded', async () => {
    api.invoke.mockImplementation(() => Promise.reject(new Error('500')));
    const { element, input } = await render();

    expect(input()).toBeNull();
    expect(element.querySelector('[data-testid="load-error"]')?.textContent).toContain(
      'The organization could not be loaded.',
    );
  });
  it('saves the colour scheme and applies it at once (requirement 126)', async () => {
    const { fixture, submit, save } = await render();
    const setColourScheme = vi.spyOn(TestBed.inject(SessionService), 'setColourScheme');
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelectorAll('[data-testid^="colour-scheme-"]')).toHaveLength(6);

    element.querySelector<HTMLInputElement>('[data-testid="colour-scheme-TEAL"] input')!.click();
    await fixture.whenStable();
    expect(save()?.disabled).toBe(false);
    await submit();

    expect(api.invoke).toHaveBeenCalledWith(
      updateOrganization,
      expect.objectContaining({ body: expect.objectContaining({ colourScheme: 'TEAL' }) }),
    );
    expect(setColourScheme).toHaveBeenCalledWith('TEAL');
  });

  it('warns without SMTP server and names why the test email failed (requirement 146)', async () => {
    const fixture = TestBed.createComponent(OrganizationSettingsPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="email-not-configured"]')).not.toBeNull();

    element.querySelector<HTMLElement>('[data-testid="email-test"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(sendTestEmail);
    expect(element.querySelector('[data-testid="email-test-result"]')?.textContent).toContain(
      'refused the user name or password',
    );
  });
});
