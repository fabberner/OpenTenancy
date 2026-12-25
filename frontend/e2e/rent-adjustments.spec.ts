import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';

/** Requirement 010: rent adjustments with deadline checks. */
test.describe('rent adjustments', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager sees the next adjustments and maintains the price index', async ({ page }) => {
    await login(page, USERS.managerA, '/leases');
    await byTestId(page, 'to-adjustments').click();

    const overview = byTestId(page, 'adjustments');
    await expect(overview.getByRole('row', { name: /Neumann, Lena/ })).toContainText('Index rent');
    // Stepped rent of a subsidized flat (decision 651); the next step itself is in rent-adjustments-page.spec.ts.
    await expect(overview.getByRole('row', { name: /Hoffmann, Tim/ })).toContainText(
      'Subsidized housing – not supported',
    );
    await expect(overview.getByRole('row', { name: /Schulz, Jonas/ })).toContainText(
      'Declaration from',
    );

    await page.getByRole('tab', { name: 'Price index' }).click();
    await byTestId(page, 'index-month').fill('2030-01');
    await byTestId(page, 'index-value').fill('130.1');
    const saved = page.waitForResponse((r) => r.url().endsWith('/price-index'));
    await byTestId(page, 'index-save').click();
    expect((await saved).status()).toBe(200);
    const row = byTestId(page, 'index-2030-01-01');
    await expect(row).toContainText('130.1');
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await rowAction(page, row, 'Delete');
    expect((await deleted).status()).toBe(204);
    await expect(row).toHaveCount(0);
  });

  test('manager prepares a comparative rent increase above the capping limit and within it', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/leases');
    await byTestId(page, 'lease-search').fill('Schulz');
    await page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ }).click();

    await openTab(page, 'lease-tab-rent');
    await byTestId(page, 'increase-add').click();
    await byTestId(page, 'increase-new-rent').fill('5000');
    await byTestId(page, 'increase-justification').fill('Mietspiegel 2026, Feld B3');
    await byTestId(page, 'increase-save').click();
    await expect(byTestId(page, 'increase-new-rent-error')).toContainText('capping limit');
    await byTestId(page, 'increase-new-rent').fill('850');
    const created = page.waitForResponse((r) => r.url().endsWith('/rent-increases'));
    await byTestId(page, 'increase-save').click();
    expect((await created).status()).toBe(201);

    const increase = byTestId(page, 'increase-table').getByRole('row', { name: /Draft/ });
    await expect(increase).toContainText('€820.00 → €850.00');
    await increase.getByRole('button', { name: 'Cancel' }).click();
    const cancelled = page.waitForResponse((r) => r.url().endsWith('/cancel'));
    await byTestId(page, 'confirm-ok').click();
    expect((await cancelled).status()).toBe(200);
    await expect(byTestId(page, 'increase-table')).toContainText('Cancelled');
  });
});
