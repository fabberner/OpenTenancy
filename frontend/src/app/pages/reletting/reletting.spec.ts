import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import {
  Api,
  PublicApplicationResponse,
  PublicListingResponse,
  applyForListing,
  getPublicApplication,
  getPublicListing,
  savePublicDisclosure,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PublicApplicationPage } from './public-application-page';
import { PublicListingPage } from './public-listing-page';
import { firstViewingDay, missingEnergy, openApplicant } from './reletting';

const LISTING: PublicListingResponse = {
  title: 'Helle 2-Zimmer-Wohnung',
  address: 'Lindenstraße 12, 10969 Berlin',
  facts: [{ label: 'Nettokaltmiete', value: '780,00 €' }],
  features: ['Balkon'],
  pictureIds: [],
  energy: [{ label: 'Art des Energieausweises', value: 'Energieverbrauchsausweis' }],
  subsidized: false,
  organization: 'Demo Hausverwaltung',
};

function application(patch: Partial<PublicApplicationResponse>): PublicApplicationResponse {
  return {
    listing: LISTING,
    status: 'NEW',
    firstName: 'Mia',
    lastName: 'Muster',
    viewings: [],
    disclosureOpen: false,
    documentsOpen: false,
    documents: [],
    ...patch,
  };
}

async function render<T>(component: Type<T>, invoke: (fn: unknown) => unknown) {
  const api = { invoke: vi.fn(async (fn: unknown) => invoke(fn)) };
  TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      { provide: Api, useValue: api },
      provideRouter([]),
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
    ],
  });
  const fixture = TestBed.createComponent(component);
  fixture.componentRef.setInput('token', 'a'.repeat(43));
  fixture.detectChanges();
  await vi.waitFor(async () => {
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('mat-progress-bar')).toBeNull();
  });
  return { api, fixture, element: fixture.nativeElement as HTMLElement };
}

describe('re-letting (requirement 180)', () => {
  it('names the missing energy details of § 87 GEG and the open applicants', () => {
    expect(missingEnergy({ kind: 'DEMAND', value: 98, source: 'Gas', year: 1990 })).toEqual([
      'class',
    ]);
    expect(missingEnergy({})).toEqual(['kind', 'value', 'source', 'year', 'class']);
    expect(openApplicant('VIEWED')).toBe(true);
    expect(openApplicant('REJECTED')).toBe(false);
  });

  it('offers a viewing on the day the flat is available, but never in the past', () => {
    expect(firstViewingDay('2027-03-01', '2026-12-11')).toBe('2027-03-01');
    expect(firstViewingDay('2026-11-01', '2026-12-11')).toBe('2026-12-11');
    expect(firstViewingDay('2026-12-11', '2026-12-11')).toBe('2026-12-11');
    expect(firstViewingDay(undefined, '2026-12-11')).toBe('2026-12-11');
  });

  it('shows the listing without login and sends the enquiry only with consent', async () => {
    const { api, fixture, element } = await render(PublicListingPage, (fn) =>
      fn === getPublicListing ? LISTING : undefined,
    );
    expect(element.querySelector('[data-testid="public-listing-title"]')!.textContent).toContain(
      'Helle 2-Zimmer-Wohnung',
    );
    expect(element.querySelector('[data-testid="public-privacy"]')!.textContent).toContain(
      'Demo Hausverwaltung',
    );
    const component = fixture.componentInstance as unknown as {
      form: Record<string, unknown>;
      apply(): Promise<void>;
    };
    Object.assign(component.form, {
      firstName: 'Mia',
      lastName: 'Muster',
      email: 'mia@example.org',
      consent: true,
    });
    fixture.detectChanges();
    await component.apply();
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(applyForListing, {
      token: 'a'.repeat(43),
      body: expect.objectContaining({ firstName: 'Mia', consent: true, website: undefined }),
    });
    expect(element.querySelector('[data-testid="public-apply-sent"]')).not.toBeNull();
  });

  it('answers "no longer available" for a stopped listing', async () => {
    const { element } = await render(PublicListingPage, () => {
      throw new Error('404');
    });
    expect(element.querySelector('[data-testid="public-listing-gone"]')).not.toBeNull();
  });

  it('asks the self-disclosure only after the request, with the listed fields and nothing else', async () => {
    const before = await render(PublicApplicationPage, (fn) =>
      fn === getPublicApplication ? application({}) : undefined,
    );
    expect(before.element.querySelector('[data-testid="public-disclosure"]')).toBeNull();
    expect(before.element.querySelector('[data-testid="public-documents"]')).toBeNull();
    TestBed.resetTestingModule();

    const { api, fixture, element } = await render(PublicApplicationPage, (fn) =>
      fn === getPublicApplication
        ? application({ status: 'VIEWED', disclosureOpen: true })
        : undefined,
    );
    const section = element.querySelector('[data-testid="public-disclosure"]')!;
    const labels = [...section.querySelectorAll('mat-label')].map((l) => l.textContent!.trim());
    expect(labels).toEqual([
      'Adults',
      'Children',
      'Net household income per month',
      'Kind of employment',
      'Pets',
    ]);
    const component = fixture.componentInstance as unknown as {
      disclosure: Record<string, unknown>;
      saveDisclosure(subsidized: boolean): Promise<void>;
    };
    Object.assign(component.disclosure, {
      adults: 2,
      children: 1,
      netIncome: 3850,
      employment: 'EMPLOYED',
      pets: 'CAT',
      wbs: true,
    });
    await component.saveDisclosure(false);
    expect(api.invoke).toHaveBeenCalledWith(savePublicDisclosure, {
      token: 'a'.repeat(43),
      body: {
        adults: 2,
        children: 1,
        netIncome: 3850,
        employment: 'EMPLOYED',
        pets: 'CAT',
        wbs: undefined,
        wbsValidUntil: undefined,
      },
    });
  });

  it('asks for the WBS only for subsidized flats and for proofs only when requested', async () => {
    const { element } = await render(PublicApplicationPage, (fn) =>
      fn === getPublicApplication
        ? application({
            status: 'SHORTLISTED',
            disclosureOpen: true,
            documentsOpen: true,
            listing: { ...LISTING, subsidized: true },
          })
        : undefined,
    );
    const labels = [...element.querySelectorAll('[data-testid="public-disclosure"] mat-label')].map(
      (l) => l.textContent!.trim(),
    );
    expect(labels).toContain('Housing entitlement certificate (WBS)');
    expect(element.querySelector('[data-testid="public-documents"]')).not.toBeNull();
  });
});
