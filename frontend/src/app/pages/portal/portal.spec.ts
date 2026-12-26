import { HttpErrorResponse } from '@angular/common/http';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { TranslocoService } from '@jsverse/transloco';
import { of } from 'rxjs';

import {
  Api,
  PortalLeaseResponse,
  PortalTicketDetailsResponse,
  addPortalTicketPhoto,
  commentPortalTicket,
  deactivatePortalAccount,
  getContactPortalStatus,
  getMe,
  getPortalLeaseAccount,
  getPortalMe,
  getPortalProfile,
  getPortalTicket,
  listPortalDocuments,
  listPortalLeases,
  listPortalReadingRequests,
  listPortalTickets,
  lookupPortalAccess,
  redeemPortalAccess,
  reportPortalDamage,
  sendPortalRequest,
  updatePortalProfile,
  downloadDocument,
  writePortalAccessLetter,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { sessionGuard } from '../../core/auth/session.guard';
import { SessionService } from '../../core/auth/session.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { AuthService } from '../../core/auth/auth.service';
import { reloadApp } from '../settings/invitation-page';
import { PortalAccessSection } from './portal-access-section';
import { DONATION_URL } from '../../core/donation/donation';
import { PortalHomePage } from './portal-home-page';
import { PortalJoinPage } from './portal-join-page';
import { PortalProfilePage } from './portal-profile-page';
import { PortalReportPage } from './portal-report-page';
import { PortalTicketPage } from './portal-ticket-page';

const lease: PortalLeaseResponse = {
  id: 4,
  reference: 'M-000001',
  propertyName: 'Wohnanlage Lindenhof',
  usage: 'RESIDENTIAL',
  status: 'ACTIVE',
  startDate: '2019-04-01',
  units: [{ unitId: 21, name: 'WE 01', type: 'APARTMENT', buildingId: 11, buildingName: 'Haus A' }],
  rent: [
    { type: 'BASE_RENT', amount: 850 },
    { type: 'UTILITY_PREPAYMENT', amount: 305 },
  ],
  rentTotal: 1155,
  deposit: { type: 'CASH', amount: 2550 },
  buildings: [{ buildingId: 11, name: 'Haus A' }],
};

const details: PortalTicketDetailsResponse = {
  ticket: {
    id: 1,
    reference: 'T-000001',
    propertyName: 'Wohnanlage Lindenhof',
    unitName: 'WE 01',
    title: 'Wasserhahn tropft',
    urgent: false,
    status: 'IN_PROGRESS',
    reportedAt: '2026-11-17',
  },
  events: [
    { id: 1, type: 'CREATED', createdAt: '2026-11-17T08:00:00Z', own: false },
    {
      id: 2,
      type: 'STATUS',
      oldStatus: 'NEW',
      newStatus: 'IN_PROGRESS',
      createdAt: '2026-11-17T09:00:00Z',
      own: false,
    },
    {
      id: 3,
      type: 'COMMENT',
      text: 'Der Handwerker kommt morgen.',
      createdAt: '2026-11-17T10:00:00Z',
      own: false,
    },
  ],
  photos: [],
  photosLeft: true,
};

function problem(code: string, status = 409) {
  return new HttpErrorResponse({ status, error: { status, code } });
}

async function render<T>(component: Type<T>, api: { invoke: unknown }, inputs = {}) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: Api, useValue: api },
      { provide: DONATION_URL, useValue: 'https://www.paypal.com/donate/?hosted_button_id=TEST' },
      { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
      // The name of the login, first name first (toolbar and greeting).
      { provide: AuthService, useValue: { displayName: () => 'Jonas Schulz' } },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component);
  Object.entries(inputs).forEach(([name, value]) => fixture.componentRef.setInput(name, value));
  await fixture.whenStable();
  const element = fixture.nativeElement as HTMLElement;
  const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
  return { fixture, element, byTestId };
}

describe('SessionService and sessionGuard (ADR-019)', () => {
  function setup(invoke: (fn: unknown) => Promise<unknown>) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: Api, useValue: { invoke: vi.fn(invoke) } }],
    });
    return TestBed.inject(SessionService);
  }

  it('recognizes staff, portal users and logins without either', async () => {
    expect(await setup(() => Promise.resolve({})).load()).toBe('staff');
    TestBed.resetTestingModule();
    expect(
      await setup((fn) =>
        fn === getMe ? Promise.reject(problem('X', 403)) : Promise.resolve({}),
      ).load(),
    ).toBe('portal');
    TestBed.resetTestingModule();
    const none = setup(() => Promise.reject(problem('X', 403)));
    expect(await none.load()).toBe('none');
    expect(none.kind()).toBe('none');
  });

  it('keeps portal users in the portal and staff out of it', async () => {
    const guard = (url: string) =>
      TestBed.runInInjectionContext(() => sessionGuard({} as never, { url } as never));
    setup((fn) => (fn === getMe ? Promise.reject(problem('X', 403)) : Promise.resolve({})));
    const router = TestBed.inject(Router);

    expect(router.serializeUrl((await guard('/leases')) as never)).toBe('/portal');
    expect(await guard('/portal/documents')).toBe(true);
    expect(await guard('/portal/join?token=abc')).toBe(true);

    TestBed.resetTestingModule();
    setup(() => Promise.resolve({}));
    const staffRouter = TestBed.inject(Router);
    expect(staffRouter.serializeUrl((await guard('/portal')) as never)).toBe('/');
    expect(await guard('/invitation')).toBe(true);
    expect(await guard('/portal/join')).toBe(true);
  });
});

describe('PortalHomePage', () => {
  it('shows the lease with rent, deposit and the balance, and the open damage reports', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getPortalMe:
            return Promise.resolve({
              displayName: 'Schulz, Jonas',
              organizationName: 'Demo A',
              tenant: true,
              owner: false,
            });
          case listPortalLeases:
            return Promise.resolve([lease]);
          case getPortalLeaseAccount:
            return Promise.resolve({ charged: 1190, paid: 1155, balance: 35, entries: [] });
          case listPortalDocuments:
            return Promise.resolve({ items: [], page: 0, size: 5, totalItems: 0 });
          case listPortalTickets:
            return Promise.resolve([
              details.ticket,
              { ...details.ticket, id: 2, title: 'Alt', status: 'DONE' },
            ]);
          default:
            return Promise.reject(new Error('unexpected'));
        }
      }),
    };
    const { element, byTestId } = await render(PortalHomePage, api);

    expect(byTestId('portal-greeting')?.textContent).toContain('Jonas Schulz');
    expect(byTestId('portal-rent-total')?.textContent).toContain('1,155.00');
    expect(element.textContent).toContain('Base rent');
    expect(byTestId('portal-balance')?.textContent).toContain('€35.00 open');
    expect(element.textContent).toContain('Wasserhahn tropft');
    expect(element.textContent).not.toContain('Alt');
    // Tenants are never asked for a donation (decision 582).
    expect(byTestId('donation-notice')).toBeNull();
  });

  it('asks owners for a donation on the start page (decision 582)', async () => {
    localStorage.removeItem('ot.donation.hiddenUntil');
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getPortalMe:
            return Promise.resolve({
              displayName: 'Ahorn, Olivia',
              organizationName: 'Demo A',
              tenant: false,
              owner: true,
            });
          case listPortalLeases:
          case listPortalTickets:
            return Promise.resolve([]);
          case listPortalDocuments:
            return Promise.resolve({ items: [], page: 0, size: 5, totalItems: 0 });
          default:
            return Promise.reject(new Error('unexpected'));
        }
      }),
    };
    const { byTestId } = await render(PortalHomePage, api);

    expect((byTestId('donation-link') as HTMLAnchorElement).href).toContain('paypal.com/donate');
  });

  it('shows one meter reading notice for requests with the same date and deadline (requirement 131)', async () => {
    const request = (id: number, readingDate: string) => ({
      id,
      readingDate,
      deadline: '2027-01-15',
    });
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getPortalMe:
            return Promise.resolve({
              displayName: 'Schulz, Jonas',
              organizationName: 'Demo A',
              tenant: true,
            });
          case listPortalReadingRequests:
            return Promise.resolve([
              request(1, '2026-12-01'),
              request(2, '2026-12-01'),
              request(3, '2026-12-31'),
            ]);
          case listPortalLeases:
          case listPortalTickets:
            return Promise.resolve([]);
          case listPortalDocuments:
            return Promise.resolve({ items: [], page: 0, size: 5, totalItems: 0 });
          default:
            return Promise.reject(new Error('unexpected'));
        }
      }),
    };
    const { element } = await render(PortalHomePage, api);

    const notices = element.querySelectorAll('.reading-notice');
    expect(notices).toHaveLength(2);
    expect(notices[0].getAttribute('data-testid')).toBe('portal-home-reading-request-1');
  });
});

describe('PortalReportPage', () => {
  it('can be sent only when the leases are loaded', async () => {
    let loaded: (value: unknown) => void = () => undefined;
    TestBed.configureTestingModule({
      imports: [PortalReportPage, translocoTesting()],
      providers: [
        provideRouter([]),
        {
          provide: Api,
          useValue: { invoke: () => new Promise((resolve) => (loaded = resolve)) },
        },
      ],
    });
    const fixture = TestBed.createComponent(PortalReportPage);
    fixture.detectChanges();
    const submit = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        '[data-testid="portal-report-submit"]',
      )!;
    // Sent earlier, the report would lack its place and nothing would happen.
    expect(submit().disabled).toBe(true);

    loaded([lease]);
    await vi.waitFor(() => expect(submit().disabled).toBe(false));
  });

  it('reports damage in the own unit and uploads the photos afterwards', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listPortalLeases
          ? Promise.resolve([lease])
          : fn === reportPortalDamage
            ? Promise.resolve(details)
            : Promise.resolve({}),
      ),
    };
    const { fixture, byTestId } = await render(PortalReportPage, api);
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    const title = byTestId('portal-report-title') as HTMLInputElement;
    title.value = 'Heizung kalt';
    title.dispatchEvent(new Event('input'));
    const photo = new File(['jpeg'], 'IMG_1.jpg', { type: 'image/jpeg' });
    const text = new File(['x'], 'notes.txt', { type: 'text/plain' });
    const input = byTestId('portal-report-photos') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [photo, text], configurable: true });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Only JPEG, PNG and WebP');

    (byTestId('portal-report-submit') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(reportPortalDamage, {
      body: {
        leaseId: 4,
        unitId: 21,
        title: 'Heizung kalt',
        description: undefined,
        urgent: false,
        contactConsent: false,
      },
    });
    expect(api.invoke).toHaveBeenCalledWith(addPortalTicketPhoto, { id: 1, body: { file: photo } });
    expect(navigate).toHaveBeenCalledWith(['/portal/tickets', 1], { queryParams: {} });
  });
});

describe('PortalTicketPage', () => {
  it('shows status and visible history and sends a comment', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getPortalTicket || fn === commentPortalTicket
          ? Promise.resolve(details)
          : Promise.resolve({}),
      ),
    };
    const { fixture, element, byTestId } = await render(PortalTicketPage, api, { id: '1' });

    expect(byTestId('portal-ticket-status')?.textContent).toContain('In progress');
    expect(element.querySelectorAll('[data-testid="portal-ticket-event"]')).toHaveLength(3);
    expect(element.textContent).toContain('Der Handwerker kommt morgen.');
    expect(element.textContent).toContain('Your management');

    const comment = byTestId('portal-ticket-comment') as HTMLTextAreaElement;
    comment.value = 'Ich bin ab 8 Uhr da.';
    comment.dispatchEvent(new Event('input'));
    (byTestId('portal-ticket-comment-submit') as HTMLButtonElement).click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(commentPortalTicket, {
      id: 1,
      body: { text: 'Ich bin ab 8 Uhr da.' },
    });
  });
});

describe('PortalProfilePage', () => {
  it('changes the channels with both versions and sends requests to the management', async () => {
    const profile = {
      kind: 'PERSON',
      salutation: 'MR',
      firstName: 'Jonas',
      lastName: 'Schulz',
      email: 'jonas@example.com',
      notifyDocuments: true,
      notifyTickets: true,
      notifyReplies: true,
      notifyLetters: true,
      notifyReadings: true,
      contactVersion: 3,
      accountVersion: 1,
    };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getPortalProfile || fn === updatePortalProfile
          ? Promise.resolve(profile)
          : fn === listPortalLeases
            ? Promise.resolve([lease])
            : Promise.resolve(undefined),
      ),
    };
    const { fixture, byTestId } = await render(PortalProfilePage, api);

    expect(byTestId('portal-profile-name')?.textContent).toContain('Jonas Schulz');
    const mobile = byTestId('portal-profile-mobile') as HTMLInputElement;
    mobile.value = '0170 1234567';
    mobile.dispatchEvent(new Event('input'));
    (byTestId('portal-profile-save') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updatePortalProfile, {
      body: {
        email: 'jonas@example.com',
        phoneMobile: '0170 1234567',
        phoneLandline: undefined,
        notifyDocuments: true,
        notifyTickets: true,
        notifyReplies: true,
        notifyLetters: true,
        notifyReadings: true,
        contactVersion: 3,
        accountVersion: 1,
      },
    });

    const request = byTestId('portal-request-text') as HTMLTextAreaElement;
    request.value = 'Neue Bankverbindung';
    request.dispatchEvent(new Event('input'));
    (byTestId('portal-request-send') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(sendPortalRequest, {
      body: { text: 'Neue Bankverbindung' },
    });
    expect(byTestId('portal-request-sent')).not.toBeNull();
  });
});

describe('PortalJoinPage', () => {
  it('checks a typed access code, shows the organization and redeems it', async () => {
    const reload = vi.spyOn(reloadApp, 'to').mockImplementation(() => undefined);
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === lookupPortalAccess
          ? Promise.resolve({ organizationName: 'Demo A' })
          : Promise.resolve({ organizationName: 'Demo A' }),
      ),
    };
    const { fixture, byTestId } = await render(PortalJoinPage, api);

    const code = byTestId('portal-join-code') as HTMLInputElement;
    code.value = 'pm-7k4q-9xwd';
    code.dispatchEvent(new Event('input'));
    (byTestId('portal-join-check') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(byTestId('portal-join-organization')?.textContent).toContain('Demo A');

    (byTestId('portal-join-accept') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(redeemPortalAccess, {
      body: { token: 'pm-7k4q-9xwd' },
    });
    expect(reload).toHaveBeenCalledWith('/portal');
  });

  it('explains invalid links and blocked logins without revealing anything', async () => {
    const api = {
      invoke: vi.fn(() => Promise.reject(problem('PORTAL_ACCESS_INVALID'))),
    };
    const { fixture, byTestId } = await render(PortalJoinPage, api, { token: 'abc' });
    expect(byTestId('portal-join-error')?.textContent).toContain('ask your management');

    api.invoke.mockImplementation(() => Promise.reject(problem('PORTAL_TOO_MANY_ATTEMPTS')));
    const code = byTestId('portal-join-code') as HTMLInputElement;
    code.value = 'PM-2222-2222';
    code.dispatchEvent(new Event('input'));
    (byTestId('portal-join-check') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(byTestId('portal-join-error')?.textContent).toContain('in an hour');
  });
});

describe('PortalAccessSection', () => {
  async function section(permissions: { invite: boolean; admin: boolean }, status: object) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getContactPortalStatus || fn === deactivatePortalAccount
          ? Promise.resolve(status)
          : fn === writePortalAccessLetter
            ? Promise.resolve({ letter: { id: 8, subject: 'Zugang', documentId: 12 } })
            : fn === downloadDocument
              ? Promise.resolve(new Blob(['%PDF']))
              : Promise.resolve(status),
      ),
    };
    TestBed.configureTestingModule({
      providers: [
        {
          provide: CurrentUserService,
          useValue: {
            canInvitePortal: () => permissions.invite,
            canAdministerPortal: () => permissions.admin,
          },
        },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(true) }) } },
      ],
    });
    const rendered = await render(PortalAccessSection, api, { contactId: 3, hasEmail: false });
    return { ...rendered, api };
  }

  it('writes the access code letter and downloads it; without email no invitation is offered', async () => {
    const { fixture, byTestId, api } = await section(
      { invite: true, admin: false },
      { status: 'NONE' },
    );

    expect(byTestId('portal-status')?.textContent).toContain('No portal access yet');
    expect(byTestId('portal-invite')).toBeNull();
    byTestId('portal-code')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(writePortalAccessLetter, { contactId: 3 });
    expect(api.invoke).toHaveBeenCalledWith(downloadDocument, { id: 12 });
    expect(byTestId('portal-letter-written')?.textContent).toContain('filed with the contact');
  });

  it('explains that the access code letter needs a postal address (requirement 217)', async () => {
    const { fixture, byTestId, api } = await section(
      { invite: true, admin: false },
      { status: 'NONE' },
    );
    const error = problem('NO_POSTAL_ADDRESS');
    api.invoke.mockImplementation((fn: unknown) =>
      fn === writePortalAccessLetter ? Promise.reject(error) : Promise.resolve({ status: 'NONE' }),
    );

    byTestId('portal-code')!.click();
    await fixture.whenStable();

    expect(TestBed.inject(SaveFeedback).failed).toHaveBeenCalledWith(
      error,
      undefined,
      expect.any(Function),
    );
    expect(byTestId('portal-letter-written')).toBeNull();
    expect(
      TestBed.inject(TranslocoService).translate('common.errors.codes.NO_POSTAL_ADDRESS'),
    ).toBe(
      'The contact has no current postal address. Add one before writing the access code letter.',
    );
  });

  it('deactivates an active account after confirmation', async () => {
    const active = { status: 'ACTIVE', activatedAt: '2026-10-01T10:00:00Z', version: 2 };
    const { fixture, byTestId, api } = await section({ invite: true, admin: true }, active);

    expect(byTestId('portal-code')).toBeNull();
    byTestId('portal-deactivate')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(deactivatePortalAccount, {
      contactId: 3,
      body: { version: 2 },
    });
  });
});
