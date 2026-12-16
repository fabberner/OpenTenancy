import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import {
  Api,
  OwnerCommunityEntry,
  OwnerCommunityResponse,
  getPortalCommunity,
  getPortalCommunityAudit,
  getPortalMe,
  listPortalCommunities,
  listPortalDocuments,
  listPortalLeases,
  listPortalTickets,
  listPortalOwnerStatements,
  listPortalProperties,
  listPortalResolutions,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { AuthService } from '../../core/auth/auth.service';
import { DONATION_URL } from '../../core/donation/donation';
import { PortalCommunityPage } from './portal-community-page';
import { PortalHomePage } from './portal-home-page';
import { PortalOwnershipPage } from './portal-ownership-page';

const community: OwnerCommunityResponse = {
  id: 5,
  name: 'WEG Ahornweg 5',
  propertyName: 'Ahornweg 5',
  accounts: [
    { id: 3, unitName: 'W1', reference: 'W-000001', validFrom: '2026-01-01', balance: 295 },
  ],
  budget: {
    year: 2026,
    monthlyTotal: 1000,
    units: [{ unitName: 'W1', monthly: 295, yearTotal: 3540 }],
  },
  statements: [],
  meetings: [],
  board: [{ name: 'Ahorn, Olivia', chair: true }],
  boardMember: false,
};

async function render<T>(component: new (...args: never[]) => T, responses: Map<unknown, unknown>) {
  const api = { invoke: vi.fn((fn: unknown) => Promise.resolve(responses.get(fn))) };
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: Api, useValue: api },
      { provide: AuthService, useValue: { displayName: () => 'Olivia Ahorn' } },
      { provide: DONATION_URL, useValue: 'https://www.paypal.com/donate/?hosted_button_id=TEST' },
    ],
  }).compileComponents();
  const fixture = TestBed.createComponent(component as never);
  const element = (fixture as { nativeElement: HTMLElement }).nativeElement;
  return { fixture, element, api };
}

describe('Owner portal (requirement 032)', () => {
  it('lists the properties, communities and owner statements of the owner', async () => {
    const { fixture, element } = await render(
      PortalOwnershipPage,
      new Map<unknown, unknown>([
        [
          listPortalProperties,
          [
            {
              propertyId: 1,
              propertyName: 'Ahornweg 5',
              unitId: 7,
              unitName: 'W1',
              shareNumerator: 1,
              shareDenominator: 1,
            },
          ],
        ],
        [
          listPortalCommunities,
          [{ id: 5, name: 'WEG Ahornweg 5', propertyName: 'Ahornweg 5', boardMember: true }],
        ],
        [listPortalOwnerStatements, []],
      ]),
    );
    await fixture.whenStable();

    expect(element.querySelector('[data-testid="portal-properties"]')?.textContent).toContain(
      'Ahornweg 5 · W1',
    );
    expect(element.querySelector('[data-testid="portal-community-5"]')).not.toBeNull();
    expect(element.textContent).toContain('advisory board');
    expect(element.querySelector('[data-testid="portal-owner-statements"]')).toBeNull();
  });

  it('shows the own account, budget, register and board; the audit only for board members', async () => {
    const { fixture, element, api } = await render(
      PortalCommunityPage,
      new Map<unknown, unknown>([
        [getPortalCommunity, community],
        [
          listPortalResolutions,
          [
            {
              number: 1,
              resolvedOn: '2025-12-05',
              kind: 'MEETING',
              title: 'Wirtschaftsplan 2026',
              wording: 'Der Wirtschaftsplan wird beschlossen.',
              result: 'ACCEPTED',
              annotations: [],
            },
          ],
        ],
      ]),
    );
    (
      fixture as { componentRef: { setInput(name: string, value: unknown): void } }
    ).componentRef.setInput('id', '5');
    await fixture.whenStable();

    expect(element.querySelector('[data-testid="portal-unit-account"]')?.textContent).toContain(
      'Open: €295.00',
    );
    expect(element.querySelector('[data-testid="portal-budget"]')?.textContent).toContain(
      '€295.00 per month',
    );
    expect(element.querySelector('[data-testid="portal-register"]')?.textContent).toContain(
      'Wirtschaftsplan 2026',
    );
    expect(element.querySelector('[data-testid="portal-board"]')?.textContent).toContain(
      'Ahorn, Olivia (chair)',
    );
    expect(element.querySelector('[data-testid="portal-audit"]')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(getPortalCommunityAudit, expect.anything());
  });

  it('shows per community the balances and the next meeting on the start page (requirement 215)', async () => {
    const communities: OwnerCommunityEntry[] = [
      {
        id: 5,
        name: 'WEG Ahornweg 5',
        propertyName: 'Ahornweg 5',
        boardMember: false,
        accounts: [
          { id: 3, unitName: 'W1', reference: 'W-000001', validFrom: '2026-01-01', balance: 295 },
          { id: 4, unitName: 'G1', reference: 'W-000005', validFrom: '2026-01-01', balance: -10 },
        ],
        nextMeeting: {
          id: 9,
          startsAt: '2027-03-12T17:00:00Z',
          place: 'Gemeinschaftsraum',
          status: 'INVITED',
          invitationDocumentId: 41,
        },
      },
      {
        id: 6,
        name: 'WEG Birkenweg 2',
        propertyName: 'Birkenweg 2',
        boardMember: false,
        accounts: [
          { id: 7, unitName: 'W3', reference: 'W-000007', validFrom: '2026-01-01', balance: 0 },
        ],
      },
    ];
    const { fixture, element, api } = await render(
      PortalHomePage,
      new Map<unknown, unknown>([
        [
          getPortalMe,
          { displayName: 'Ahorn, Olivia', organizationName: 'Demo A', tenant: false, owner: true },
        ],
        [listPortalLeases, []],
        [listPortalTickets, []],
        [listPortalDocuments, { items: [], page: 0, size: 5, totalItems: 0 }],
        [listPortalCommunities, communities],
      ]),
    );
    await fixture.whenStable();
    const byTestId = (id: string) => element.querySelector(`[data-testid="${id}"]`);

    expect(api.invoke).toHaveBeenCalledWith(listPortalCommunities);
    const first = byTestId('portal-home-community-5')!;
    expect(first.textContent).toContain('W1 · W-000001');
    expect(byTestId('portal-home-balance-3')?.textContent).toContain('Due €295.00');
    expect(byTestId('portal-home-balance-3')?.classList).toContain('due');
    expect(byTestId('portal-home-balance-4')?.textContent).toContain('Credit €10.00');
    const meeting = first.querySelector('[data-testid="portal-home-meeting"]')!.textContent!;
    expect(meeting).toContain('Next meeting:');
    expect(meeting).toContain('12 March 2027');
    expect(meeting).toContain('18:00');
    expect(meeting).toContain('Gemeinschaftsraum');
    expect(first.querySelector('[data-testid="portal-home-invitation"]')).not.toBeNull();
    const second = byTestId('portal-home-community-6')!;
    expect(byTestId('portal-home-balance-7')?.textContent).toContain('Settled');
    expect(second.textContent).toContain('No meeting invited');
    expect(second.querySelector('[data-testid="portal-home-invitation"]')).toBeNull();
    // Owners with a community get the community cards instead of the general owner card.
    expect(byTestId('portal-owner-card')).toBeNull();
  });
});
