import { Page } from '@playwright/test';

import { callApiJson } from './api';
import { uniqueName } from './names';
import { ScenarioProperty, createPerson, createScenarioProperty } from './scenario-data';

/**
 * An owners' association of its own for E2E tests that change data for good (requirement 225, L79): a property with
 * the apartments W1–W3, co-ownership shares 334/333/333 of 1,000, one owner per unit (head principle) and, if
 * wanted, a managed bank account of the community with a unique IBAN.
 */
export interface TestCommunity {
  readonly property: ScenarioProperty;
  readonly id: number;
  readonly name: string;
  readonly owners: number[];
  /** Name of the community's bank account, if one was created. */
  readonly accountName?: string;
  readonly iban?: string;
}

export const COMMUNITY_SHARES = [334, 333, 333] as const;

export async function createTestCommunity(
  page: Page,
  label: string,
  /** bankAccountBy: a page logged in with the accounting settings (accountant, admin) records the account. */
  options: { bankAccountBy?: Page } = {},
): Promise<TestCommunity> {
  const stamp = Date.now();
  const property = await createScenarioProperty(page, `E2E-WEG ${label} ${stamp}`, [
    { name: 'W1', areaSqm: 70 },
    { name: 'W2', areaSqm: 70 },
    { name: 'W3', areaSqm: 70 },
  ]);
  const name = `WEG ${label} ${stamp}`;
  const community = await callApiJson<{ id: number }>(
    page,
    'POST',
    `/api/v1/properties/${property.id}/community`,
    { name, totalShares: 1000, votingPrinciple: 'HEAD' },
  );
  const owners: number[] = [];
  for (const [index, unit] of property.units.entries()) {
    await callApiJson(page, 'POST', `/api/v1/properties/${property.id}/allocation-values`, {
      unitId: unit.id,
      value: COMMUNITY_SHARES[index],
    });
    const owner = await createPerson(page, {
      firstName: 'Eva',
      lastName: uniqueName(['Eigenerste', 'Eigenzweite', 'Eigendritte'][index]),
    });
    owners.push(owner);
    await callApiJson(page, 'POST', `/api/v1/properties/${property.id}/ownerships`, {
      ownerContactId: owner,
      unitId: unit.id,
      shareNumerator: 1,
      shareDenominator: 1,
    });
  }
  if (!options.bankAccountBy) {
    return { property, id: community.id, name, owners };
  }
  const iban = uniqueIban();
  const accountName = `Hausgeld ${label} ${stamp}`;
  const account = await callApiJson<{ id: number }>(
    options.bankAccountBy,
    'POST',
    '/api/v1/bank-accounts',
    {
      name: accountName,
      iban,
      propertyIds: [property.id],
    },
  );
  const year = new Date().getFullYear();
  await callApiJson(page, 'POST', `/api/v1/communities/${community.id}/bank-accounts`, {
    bankAccountId: account.id,
    openingBalance: 0,
    openingDate: `${year - 1}-12-31`,
  });
  return { property, id: community.id, name, owners, accountName, iban };
}

/** A draft budget of the year with the management fee "Verwaltervergütung" by co-ownership shares (API). */
export async function createDraftBudget(
  page: Page,
  communityId: number,
  year: number,
  amount = 1200,
): Promise<number> {
  const budget = await callApiJson<{ id: number; version: number }>(
    page,
    'POST',
    `/api/v1/communities/${communityId}/budgets`,
    { year },
  );
  await callApiJson(page, 'PUT', `/api/v1/budgets/${budget.id}/lines`, {
    version: budget.version,
    lines: [
      {
        kind: 'FEE',
        description: 'Verwaltervergütung',
        amount,
        allocationKey: 'CO_OWNERSHIP_SHARE',
      },
    ],
  });
  return budget.id;
}

/** The unit accounts (W-…) of a community. */
export async function unitAccounts(
  page: Page,
  communityId: number,
): Promise<{ id: number; reference: string; unitName: string }[]> {
  return callApiJson(page, 'GET', `/api/v1/communities/${communityId}/unit-accounts`);
}

/**
 * A valid German IBAN that no other run uses: bank code 12030000 and an account number from the clock, with the
 * check digits of ISO 13616 (mod 97).
 */
export function uniqueIban(): string {
  const account = String(
    (Date.now() * 10 + Math.floor(Math.random() * 10)) % 10_000_000_000,
  ).padStart(10, '0');
  const bban = `12030000${account}`;
  // D = 13, E = 14; check digits 00 while computing.
  const check = 98 - Number(BigInt(`${bban}131400`) % 97n);
  return `DE${String(check).padStart(2, '0')}${bban}`;
}
