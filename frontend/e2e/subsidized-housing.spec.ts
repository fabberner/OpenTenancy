import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 048: the WBS check of leases of subsidized apartments with the exemption of the housing office, and
 * the confirmation of the end of a subsidy binding (demo data: W1 in Ahornweg 5, binding ended last month). The
 * tests leave the demo data as they found them – the confirmation itself is covered by the backend tests.
 */
test.describe('subsidized housing', () => {
  test('a lease without WBS warns until the housing office granted an exemption', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/leases');
    await page.getByTestId('lease-search').fill('Neumann');
    const row = page.getByRole('row', { name: /Neumann, Lena/ });
    await expect(row.locator('[data-testid^="wbs-warning-"]')).toBeVisible();
    await row.click();
    await page.waitForURL(/\/leases\/\d+$/);

    const warning = page.locator('[data-testid^="warning-WBS_"]').first();
    await expect(warning).toBeVisible();
    await page.getByTestId('subsidy-exemption-add').click();
    await page.getByTestId('exemption-granted-on').fill('01/09/2021');
    await page.getByTestId('exemption-reason').fill('E2E exemption of the housing office');
    await page.getByTestId('exemption-save').click();

    try {
      await expect(page.getByTestId('subsidy-exemption')).toContainText(
        'E2E exemption of the housing office',
      );
      await expect(page.locator('[data-testid^="warning-WBS_"]')).toHaveCount(0);
    } finally {
      await page.getByTestId('subsidy-exemption-delete').click();
      await page.getByTestId('confirm-ok').click();
    }
    await expect(page.getByTestId('subsidy-exemption')).toHaveCount(0);
    await expect(page.locator('[data-testid^="warning-WBS_"]').first()).toBeVisible();
  });

  test('the management sees an ended binding and the dialog to confirm it', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Ahornweg 5/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);

    await expect(page.locator('[data-testid^="unit-subsidy-pending-"]').first()).toContainText(
      'Binding ended – confirmation pending',
    );
    await page.locator('[data-testid^="unit-subsidy-confirm-"]').first().click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog).toContainText('The subsidy binding ended on');
    // An extension needs a new end.
    await page.getByTestId('subsidy-end-extended').getByRole('radio').check();
    await expect(page.getByTestId('subsidy-end-until')).toBeVisible();
    await page.getByTestId('subsidy-end-save').click();
    await expect(dialog).toContainText('This field is required.');
    // The changed dialog asks before Esc closes it (requirement 138).
    await page.keyboard.press('Escape');
    await page.getByTestId('confirm-ok').click();
    await expect(dialog).toHaveCount(0);
  });

  test('clerks see the ended binding but cannot confirm it', async ({ page }) => {
    await login(page, USERS.clerkA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Ahornweg 5/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await expect(page.locator('[data-testid^="unit-subsidy-pending-"]').first()).toBeVisible();
    await expect(page.locator('[data-testid^="unit-subsidy-confirm-"]')).toHaveCount(0);
  });

  test('the owner is asked to confirm in the portal', async ({ page }) => {
    await login(page, USERS.ownerA, '/portal/ownership');
    const card = page.locator('[data-testid^="portal-subsidy-end-"]').first();
    await expect(card).toContainText('Subsidy binding ended');
    await card.locator('[data-testid^="portal-subsidy-confirm-"]').click();
    await expect(page.locator('mat-dialog-container')).toContainText('Subsidy binding of W1');
    await page.keyboard.press('Escape');
  });
});
