import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { Component, input } from '@angular/core';

import {
  Api,
  completeSetupStep,
  finishSetup,
  getOrganization,
  getSetup,
  listLetterTemplates,
  setShippedLetterTemplateActive,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SessionService } from '../../core/auth/session.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { EmailSettingsSection } from '../settings/email-settings-section';
import { LetterLayoutPage } from '../settings/letter-layout-page';
import { MailboxSettingsSection } from '../settings/mailbox-settings-section';
import { OrganizationSettingsPage } from '../settings/organization-settings-page';
import { UsersPage } from '../settings/users-page';
import { SetupPage } from './setup-page';

@Component({ selector: 'ot-organization-settings-page', template: 'org' })
class FakeOrganization {
  readonly showEmail = input(true);
  readonly showTransfer = input(true);
}
@Component({ selector: 'ot-users-page', template: 'users' })
class FakeUsers {}
@Component({ selector: 'ot-letter-layout-page', template: 'layout' })
class FakeLayout {}
@Component({ selector: 'ot-email-settings-section', template: 'email' })
class FakeEmail {}
@Component({ selector: 'ot-mailbox-settings-section', template: 'shared mailboxes' })
class FakeMailbox {}

const TEMPLATES = [
  {
    id: 1,
    code: 'TENANT_LETTER',
    name: 'Brief an Mieter',
    category: 'TENANT',
    language: 'de',
    active: true,
  },
  {
    id: 2,
    code: 'TENANT_LETTER',
    name: 'Letter to tenant',
    category: 'TENANT',
    language: 'en',
    active: true,
  },
  {
    id: 3,
    code: 'APPOINTMENT',
    name: 'Terminankündigung',
    category: 'GENERAL',
    language: 'de',
    active: false,
  },
  { id: 4, name: 'Eigene Vorlage', category: 'TENANT', language: 'de', active: true },
];

describe('SetupPage', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };
  const session = { setSetupPending: vi.fn(), kind: () => 'staff', portalRole: () => null };

  async function render(steps: string[]) {
    api = {
      invoke: vi.fn((fn: unknown, params?: { step: string }) =>
        Promise.resolve(
          fn === getSetup
            ? { steps, completed: false }
            : fn === completeSetupStep
              ? { steps: [...steps, params!.step], completed: false }
              : fn === listLetterTemplates
                ? TEMPLATES
                : fn === getOrganization
                  ? { language: 'de' }
                  : fn === setShippedLetterTemplateActive
                    ? undefined
                    : { steps, completed: true },
        ),
      ),
    };
    TestBed.configureTestingModule({
      imports: [SetupPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        { provide: Api, useValue: api },
        { provide: SessionService, useValue: session },
        { provide: SaveFeedback, useValue: { failed: vi.fn() } },
        { provide: CurrentUserService, useValue: { canEditTemplates: () => true } },
      ],
    });
    TestBed.overrideComponent(SetupPage, {
      remove: {
        imports: [
          OrganizationSettingsPage,
          UsersPage,
          LetterLayoutPage,
          EmailSettingsSection,
          MailboxSettingsSection,
        ],
      },
      add: { imports: [FakeOrganization, FakeUsers, FakeLayout, FakeEmail, FakeMailbox] },
    });
    const fixture = TestBed.createComponent(SetupPage);
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('continues at the first open step and marks a step done with "Next"', async () => {
    const { fixture, element, byTestId } = await render(['ORGANIZATION']);

    // The second step (users) is open.
    expect((fixture.componentInstance as unknown as { startIndex(): number }).startIndex()).toBe(1);
    expect(element.textContent).toContain('Invite your colleagues');
    byTestId('setup-next-USERS')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(completeSetupStep, { step: 'USERS' });
  });

  it('lists the standard templates in the letter language and switches one off (requirement 222)', async () => {
    const { fixture, byTestId } = await render(['ORGANIZATION', 'USERS']);
    await new Promise((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
    await fixture.whenStable();

    const section = byTestId('setup-templates')!;
    expect(section.textContent).toContain('Standard templates');
    expect(section.textContent).toContain('Switched-off templates are not offered');
    // Shipped templates in German only, by category; own templates are not listed.
    expect(section.textContent).toContain('Brief an Mieter');
    expect(section.textContent).not.toContain('Letter to tenant');
    expect(section.textContent).not.toContain('Eigene Vorlage');
    expect(section.querySelectorAll('mat-slide-toggle')).toHaveLength(2);
    expect(
      byTestId('setup-template-APPOINTMENT')?.querySelector('button')?.getAttribute('aria-checked'),
    ).toBe('false');

    byTestId('setup-template-TENANT_LETTER')!.querySelector('button')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(setShippedLetterTemplateActive, {
      code: 'TENANT_LETTER',
      body: { active: false },
    });
  });

  it('offers a shared mailbox in the email step (requirement 222)', async () => {
    const { byTestId, element } = await render(['ORGANIZATION', 'USERS', 'TEMPLATES']);

    const step = byTestId('setup-step-EMAIL') ?? element;
    expect(byTestId('setup-mailbox-hint')?.textContent).toContain(
      'Optional: connect a shared mailbox',
    );
    expect(step.textContent).toContain('shared mailboxes');
  });

  it('finishes the setup and goes to the overview', async () => {
    const { fixture, byTestId } = await render(['ORGANIZATION', 'USERS', 'TEMPLATES', 'EMAIL']);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    byTestId('setup-finish')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(finishSetup);
    expect(session.setSetupPending).toHaveBeenCalledWith(false);
    expect(navigate).toHaveBeenCalledWith('/');
  });
});
