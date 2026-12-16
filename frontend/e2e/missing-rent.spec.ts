import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';

/** Requirement 066: own due date of a lease, and missing rent in the tenant portal. */
test.describe('due dates and missing rent', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a manager agrees the 15th as due date of the draft lease', async ({ page }) => {
    await login(page, USERS.managerA, '/leases?status=DRAFT');
    await page
      .getByRole('row', { name: /Yilmaz/ })
      .first()
      .click();
    await page.waitForURL(/\/leases\/\d+$/);
    await byTestId(page, 'lease-edit').click();
    await byTestId(page, 'lease-rent-due').click();
    await byTestId(page, 'lease-rent-due-DAY_OF_MONTH').click();
    await byTestId(page, 'lease-rent-due-day').fill('15');
    await byTestId(page, 'lease-save').click();

    await expect(byTestId(page, 'lease-rent-due-show')).toContainText('On day 15 of the month');
  });

  test('the tenant sees a charge missing after the days of the management', async ({ browser }) => {
    const staff = await browser.newPage();
    const description = `E2E-Schlüssel-${Date.now()}`;
    const tenDaysAgo = new Date(Date.now() - 10 * 24 * 3600 * 1000).toISOString().slice(0, 10);
    await login(staff, USERS.accountantA, '/leases');
    await byTestId(staff, 'lease-search').fill('Schulz');
    await staff.getByRole('row', { name: /M-000001/ }).click();
    await openTab(staff, 'lease-tab-account');
    await byTestId(staff, 'charge-add').click();
    await byTestId(staff, 'charge-description').fill(description);
    await byTestId(staff, 'charge-amount').fill('35.00');
    await byTestId(staff, 'charge-due').fill(tenDaysAgo);
    await byTestId(staff, 'charge-save').click();
    const row = byTestId(staff, 'charge-table').getByRole('row', { name: new RegExp(description) });
    await expect(row).toContainText('€35.00');

    const tenant = await browser.newPage();
    await login(tenant, USERS.tenantA, '/portal');
    const notice = tenant.locator('[data-testid^="portal-missing-rent-"]');
    await expect(notice).toContainText('€35.00');
    await expect(notice).toContainText('If you have already paid');

    // Clean up for the other tests.
    await rowAction(staff, row, 'Delete');
    const deleted = staff.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(staff, 'confirm-ok').click();
    expect((await deleted).status()).toBe(204);
    await tenant.close();
    await staff.close();
  });
});
