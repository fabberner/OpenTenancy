import { TestBed } from '@angular/core/testing';

import {
  Api,
  ContactResponse,
  LeaseResponse,
  OccupantsResponse,
  RequestResponse,
  getContact,
  getLease,
  listLeaseOccupants,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { RequestReviewFacts } from './request-review-facts';

/** Requirement 220 (L30, L31, L56) with the examples of the requirement. */
describe('RequestReviewFacts', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };
  let lease: Partial<LeaseResponse>;
  let occupants: OccupantsResponse;
  let contact: Partial<ContactResponse>;

  beforeEach(async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2027-07-19T10:00:00Z'));
    lease = {
      id: 9,
      propertyArchived: false,
      occupancy: [{ id: 1, validFrom: '2025-01-01', numberOfPersons: 2, version: 0 }],
      units: [
        { id: 1, name: 'WE 01', buildingName: 'Haus A', type: 'APARTMENT', areaSqm: 60.5 },
        { id: 2, name: 'Keller', buildingName: 'Haus A', type: 'CELLAR', areaSqm: 8 },
        { id: 3, name: 'Stellplatz', buildingName: 'Haus A', type: 'PARKING' },
      ],
      rentTerms: [
        {
          id: 1,
          validFrom: '2025-01-01',
          reason: 'INITIAL',
          components: [],
          total: 880,
          current: false,
          version: 0,
        },
        {
          id: 2,
          validFrom: '2026-01-01',
          reason: 'AGREEMENT',
          components: [],
          total: 930,
          current: true,
          version: 0,
        },
      ],
    };
    occupants = {
      occupants: [
        {
          id: 1,
          firstName: 'Mia',
          lastName: 'Schulz',
          relationship: 'PARTNER',
          movedInOn: '2026-03-01',
          version: 0,
        },
        {
          id: 2,
          firstName: 'Tom',
          lastName: 'Schulz',
          relationship: 'CHILD',
          movedInOn: '2025-01-01',
          movedOutOn: '2026-08-31',
          version: 1,
        },
      ],
      permissions: [
        {
          id: 1,
          kind: 'SUBLEASE',
          persons: 'Ana Lima',
          scope: 'PART',
          validFrom: '2027-03-01',
          validTo: '2027-08-31',
          decision: 'GRANTED',
        },
        {
          id: 2,
          kind: 'SUBLEASE',
          persons: 'Ben Ruiz',
          scope: 'WHOLE',
          validFrom: '2026-01-01',
          validTo: '2026-02-28',
          decision: 'REFUSED',
        },
      ],
    };
    contact = { id: 3, bankAccounts: [{ id: 1, iban: 'DE89370400440532013000', version: 0 }] };
    api = {
      invoke: vi.fn((fn: unknown) => {
        if (fn === getLease) return Promise.resolve(lease);
        if (fn === listLeaseOccupants) return Promise.resolve(occupants);
        if (fn === getContact) return Promise.resolve(contact);
        return Promise.resolve(undefined);
      }),
    };
    await TestBed.configureTestingModule({
      imports: [RequestReviewFacts, translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    }).compileComponents();
  });

  afterEach(() => vi.useRealTimers());

  async function render(type: RequestResponse['type'], payload: Record<string, unknown>) {
    const fixture = TestBed.createComponent(RequestReviewFacts);
    fixture.componentRef.setInput('request', {
      id: 5,
      type,
      status: 'IN_REVIEW',
      contactId: 3,
      contactName: 'Schulz, Jonas',
      propertyId: 7,
      leaseId: 9,
      payload,
      submittedAt: '2027-07-01T09:00:00Z',
      legalDeclaration: false,
      messages: [],
      attachments: [],
      followUps: [],
      version: 1,
    } satisfies RequestResponse);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const text = (id: string) =>
      element
        .querySelector<HTMLElement>(`[data-testid="${id}"]`)
        ?.textContent?.replace(/\s+/g, ' ')
        .trim();
    return { text, element };
  }

  it('a partner moving in: co-residents now, 2 persons now and 3 from the date', async () => {
    const { text } = await render('CO_RESIDENT', {
      event: 'MOVE_IN',
      date: '2027-07-01',
      firstName: 'Lea',
      lastName: 'Berg',
      relationship: 'PARTNER',
    });

    expect(text('review-co-residents')).toBe('Mia Schulz (Partner, since 01/03/2026)');
    expect(text('review-persons-now')).toBe('2 persons since 01/01/2025');
    expect(text('review-persons-after')).toBe('From 01/07/2027: 3 persons');
  });

  it('a move-out after the end of the lease changes nothing', async () => {
    lease = { ...lease, endDate: '2027-10-31' };
    occupants = { ...occupants, occupants: [] };
    const { text } = await render('CO_RESIDENT', { event: 'MOVE_OUT', date: '2027-10-31' });

    expect(text('review-co-residents')).toBe('No co-residents recorded');
    expect(text('review-persons-after')).toBe('No change – the lease ends before');
  });

  it('a sublease: rent, area, persons, earlier permissions and the overlap', async () => {
    const { text, element } = await render('SUBLEASE', {
      scope: 'PART',
      persons: 'Kim Ito',
      from: '2027-08-01',
      to: '2028-01-31',
      reason: 'Semester abroad',
    });

    expect(text('review-rent')).toBe('€930.00 a month (current rent, total)');
    expect(text('review-area')).toBe('68.5 m²');
    expect(text('review-persons-now')).toBe('2 persons since 01/01/2025');
    expect(text('review-permissions')).toBe(
      'Granted 01/03/2027 – 31/08/2027: Ana Lima (part) Refused 01/01/2026 – 28/02/2026: Ben Ruiz (whole apartment)',
    );
    expect(text('review-overlap-1')).toContain(
      'Overlaps the permission for Ana Lima from 01/03/2027 to 31/08/2027.',
    );
    expect(element.querySelector('[data-testid="review-overlap-2"]')).toBeNull();
  });

  it('a sublease starting after the granted one has no overlap', async () => {
    occupants = { ...occupants, permissions: [] };
    lease = { ...lease, units: [], occupancy: [] };
    const { text, element } = await render('SUBLEASE', { from: '2027-09-01' });

    expect(text('review-area')).toBe('–');
    expect(text('review-persons-now')).toBe('No number of persons recorded');
    expect(text('review-permissions')).toBe('No earlier sublease permissions');
    expect(element.querySelector('ot-notice')).toBeNull();
  });

  it('the landlord confirmation of a move-in on 10/07/2027 is due by 24/07/2027: 5 days left', async () => {
    const { text, element } = await render('LANDLORD_CONFIRMATION', {
      event: 'MOVE_IN',
      date: '2027-07-10',
      persons: ['Jonas Schulz'],
    });

    expect(text('review-deadline')).toContain(
      'Due at the registration office by 24/07/2027 (two weeks after moving in, § 19 BMG) – 5 days left',
    );
    expect(element.querySelector('[data-testid="review-deadline"]')!.classList).toContain(
      'tone-info',
    );
  });

  it('an overdue landlord confirmation is a warning; a move-out has no deadline', async () => {
    vi.setSystemTime(new Date('2027-07-26T10:00:00Z'));
    const overdue = await render('LANDLORD_CONFIRMATION', { event: 'MOVE_IN', date: '2027-07-10' });
    expect(overdue.text('review-deadline')).toContain('– 2 days overdue');
    expect(overdue.element.querySelector('[data-testid="review-deadline"]')!.classList).toContain(
      'tone-warning',
    );

    const moveOut = await render('LANDLORD_CONFIRMATION', {
      event: 'MOVE_OUT',
      date: '2027-07-10',
    });
    expect(moveOut.text('review-deadline')).toBeUndefined();
  });

  it('a known bank account is not added a second time', async () => {
    const known = await render('CONTACT_CHANGE', {
      bankAccount: { iban: 'de89 3704 0044 0532 0130 00', accountHolder: 'Jonas Schulz' },
    });
    expect(known.text('review-iban-known')).toContain(
      'Already known – it is not added a second time.',
    );

    const fresh = await render('CONTACT_CHANGE', {
      bankAccount: { iban: 'DE02120300000000202051' },
    });
    expect(fresh.text('review-iban-known')).toBeUndefined();
  });

  it('loads nothing for a change without a bank account', async () => {
    await render('CONTACT_CHANGE', { name: { firstName: 'Jonas', lastName: 'Schulz' } });

    expect(api.invoke).not.toHaveBeenCalled();
  });
});
