import { Page, expect, test } from '@playwright/test';

import { dueThisMonth } from './support/due-dates';
import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';

/** Requirement 007: monthly charges of leases and manual charges. */
test.describe('charges', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant sees the generated charges of a demo lease and records a manual charge', async ({
    page,
  }) => {
    const description = `E2E-Schlüssel-${Date.now()}`;
    // The search in the address: the list is filtered from the start, so the click cannot hit a row being replaced.
    await login(page, USERS.accountantA, '/leases?q=Neumann');
    await expect(byTestId(page, 'lease-table').locator('tr.mat-mdc-row')).toHaveCount(1);
    await page.getByRole('row', { name: /Neumann, Lena/ }).click();
    await page.waitForURL(/\/leases\/\d+/);
    await openTab(page, 'lease-tab-account');
    const charges = byTestId(page, 'charge-table');
    // Generated on start: base rent, utility and heating prepayment of every month since the accounting start.
    await expect(charges).toContainText('Base rent');
    await expect(charges).toContainText('€610.00');
    // Before the rent of the month is due, the payments of the demo data can exceed the charges.
    await expect(byTestId(page, 'account-balance')).toContainText(
      dueThisMonth() ? 'Open' : /Open|Credit/,
    );
    // Accountants cannot change the lease itself.
    await expect(byTestId(page, 'lease-edit')).toHaveCount(0);

    await byTestId(page, 'charge-add').click();
    await byTestId(page, 'charge-description').fill(description);
    await byTestId(page, 'charge-amount').fill('85.50');
    await byTestId(page, 'charge-due').fill('2026-12-15');
    await byTestId(page, 'charge-save').click();
    const row = charges.getByRole('row', { name: new RegExp(description) });
    await expect(row).toContainText('€85.50');
    await expect(row).toContainText('Manual');

    await rowAction(page, row, 'Delete');
    // While the dialog is open, the page behind it is hidden from the accessibility tree; wait for the server.
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await deleted).status()).toBe(204);
    await expect(row).toHaveCount(0);
  });
});
