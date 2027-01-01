import { Page, expect } from '@playwright/test';

import { callApiJson } from './api';
import { openTab } from './tabs';
import { chooseLoadedOption } from './select';

/** UI steps that several E2E scenarios share (requirement 162). */

/** Creates a person contact; returns its ID. */
export async function createPersonInUi(
  page: Page,
  name: { firstName: string; lastName: string },
): Promise<string> {
  await page.goto('/contacts');
  await page.getByTestId('contact-create').click();
  await page.getByTestId('contact-first-name').fill(name.firstName);
  await page.getByTestId('contact-last-name').fill(name.lastName);
  await page.getByTestId('contact-save').click();
  await expect(page.getByTestId('contact-title')).toContainText(name.lastName);
  return /\/contacts\/(\d+)/.exec(page.url())![1];
}

/**
 * Lets a unit to a tenant in the lease assistant with cold rent and advance payment; returns the URL of the lease.
 * The period is given, e.g. the current month only, so no further charges arise after the scenario.
 */
export async function createLeaseInUi(
  page: Page,
  lease: {
    property: string;
    unit: string;
    tenantLastName: string;
    start: string;
    end?: string;
    coldRent: string;
    advance: string;
    total: string;
  },
): Promise<string> {
  await page.goto('/leases');
  await page.getByTestId('lease-create').click();
  await chooseLoadedOption(page, 'lease-property', lease.property);
  await chooseLoadedOption(page, 'lease-units', new RegExp(`^${lease.unit} `));
  await page.keyboard.press('Escape');
  await page.getByTestId('lease-next').click();
  await page.getByTestId('lease-start').fill(lease.start);
  if (lease.end) {
    await page.getByTestId('lease-end').fill(lease.end);
  }
  await page.getByTestId('lease-next').click();
  await page.getByTestId('lease-tenant-search').fill(lease.tenantLastName);
  await page.getByRole('option', { name: new RegExp(lease.tenantLastName) }).click();
  await page.getByTestId('rent-component-amount-0').fill(lease.coldRent);
  await page.getByTestId('rent-component-amount-1').fill(lease.advance);
  await page.getByTestId('lease-persons').fill('1');
  await page.getByTestId('lease-next').click();
  await expect(page.getByTestId('lease-summary')).toContainText(lease.total);
  await page.getByTestId('lease-save').click();
  await expect(page.getByTestId('lease-reference')).toHaveText(/^M-\d{6}$/);
  return page.url();
}

/**
 * The rent is due on the first of the month instead of the third working day, so the account shows the charge of the
 * current month whatever day the scenario runs on. Reloads the lease.
 */
export async function rentDueOnTheFirst(page: Page, leaseUrl: string): Promise<void> {
  const path = `/api/v1/leases/${leaseUrl.split('/').pop()}`;
  const lease = await callApiJson<{ units: { id: number }[] }>(page, 'GET', path);
  await callApiJson(page, 'PUT', path, {
    ...lease,
    unitIds: lease.units.map((unit) => unit.id),
    steps: undefined,
    rentDueRule: 'DAY_OF_MONTH',
    rentDueDay: 1,
  });
  await page.goto(leaseUrl);
}

/** Records a cash payment on the lease account (accountant). */
export async function recordCashPaymentInUi(
  page: Page,
  leaseUrl: string,
  amount: string,
  purpose: string,
): Promise<void> {
  await page.goto(leaseUrl);
  await openTab(page, 'lease-tab-account');
  await page.getByTestId('payment-add').click();
  await page.getByTestId('payment-amount').fill(amount);
  await page.getByTestId('payment-purpose').fill(purpose);
  await page.getByTestId('payment-save').click();
  await expect(
    page.getByTestId('lease-payment-table').getByRole('row', { name: new RegExp(purpose) }),
  ).toBeVisible();
}

/** Today as ISO date in local time. */
export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
