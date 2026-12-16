import { Page } from '@playwright/test';

import { callApi, callApiJson } from './api';

/**
 * Preconditions of an E2E scenario (requirement 162) that are not under test, created through the API: each
 * scenario works in a property of its own, so it shares no data with other scenarios or suites.
 */
export interface ScenarioUnit {
  readonly id: number;
  readonly name: string;
}

export interface ScenarioProperty {
  readonly id: number;
  readonly name: string;
  readonly units: ScenarioUnit[];
}

interface PropertyResponse {
  id: number;
  version: number;
  buildings: { id: number }[];
}

/** A property with one building and the given apartments, e.g. `[{ name: 'WE 01', areaSqm: 60 }]`. */
export async function createScenarioProperty(
  page: Page,
  name: string,
  units: { name: string; areaSqm: number }[],
): Promise<ScenarioProperty> {
  const property = await callApiJson<PropertyResponse>(page, 'POST', '/api/v1/properties', {
    name,
    address: {
      street: 'Szenarioweg',
      houseNumber: String(1 + (Date.now() % 900)),
      zipCode: '10115',
      city: 'Berlin',
      countryCode: 'DE',
    },
  });
  const created: ScenarioUnit[] = [];
  for (const unit of units) {
    const { id } = await callApiJson<{ id: number }>(
      page,
      'POST',
      `/api/v1/properties/${property.id}/units`,
      {
        buildingId: property.buildings[0].id,
        name: unit.name,
        type: 'APARTMENT',
        areaSqm: unit.areaSqm,
        heatedAreaSqm: unit.areaSqm,
      },
    );
    created.push({ id, name: unit.name });
  }
  return { id: property.id, name, units: created };
}

/**
 * Clean-up: a property with units, final bookings or letters cannot be deleted, as in real operation; it is
 * archived, so it leaves the lists of the other suites.
 */
export async function archiveScenarioProperty(page: Page, propertyId: number): Promise<void> {
  const { version } = await callApiJson<PropertyResponse>(
    page,
    'GET',
    `/api/v1/properties/${propertyId}`,
  );
  await callApi(page, 'POST', `/api/v1/properties/${propertyId}/archive`, { version });
}

/** The first and last day of the current month as ISO dates (lease periods within the month). */
export function currentMonth(today = new Date()): { first: string; last: string } {
  const year = today.getFullYear();
  const month = today.getMonth();
  const iso = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  return { first: iso(new Date(year, month, 1)), last: iso(new Date(year, month + 1, 0)) };
}

/** A new portal access code of a contact; the printed access letter holds the real one, tests take it here. */
export async function accessCode(page: Page, contactId: string | number): Promise<string> {
  const { code } = await callApiJson<{ code: string }>(
    page,
    'POST',
    `/api/v1/contacts/${contactId}/portal/access-code`,
    {},
  );
  return code;
}

/** A person contact with the given name; returns its ID. */
export async function createPerson(
  page: Page,
  name: { firstName: string; lastName: string },
): Promise<number> {
  const { id } = await callApiJson<{ id: number }>(page, 'POST', '/api/v1/contacts', {
    kind: 'PERSON',
    salutation: 'MS',
    ...name,
  });
  return id;
}

/** The contact owns the whole property (1/1). */
export async function ownWholeProperty(
  page: Page,
  propertyId: number,
  ownerContactId: number,
): Promise<void> {
  await callApiJson(page, 'POST', `/api/v1/properties/${propertyId}/ownerships`, {
    ownerContactId,
    shareNumerator: 1,
    shareDenominator: 1,
  });
}

/** Ends portal access of the contacts, ignoring contacts without it (clean-up). */
export async function endPortalAccess(page: Page, contactIds: (string | number)[]): Promise<void> {
  for (const id of contactIds) {
    await callApi(page, 'POST', `/api/v1/contacts/${id}/portal/deactivation`, {});
  }
}

/**
 * The two full months before the current one as a statement period, e.g. 2026-10-01 to 2026-11-30 in December:
 * within the demo organization's accounting (from 2026-10-01), so prepayment charges exist for it.
 */
export function previousTwoMonths(today = new Date()): {
  first: string;
  last: string;
  months: number;
} {
  const year = today.getFullYear();
  const month = today.getMonth();
  const iso = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  return {
    first: iso(new Date(year, month - 2, 1)),
    last: iso(new Date(year, month, 0)),
    months: 2,
  };
}
