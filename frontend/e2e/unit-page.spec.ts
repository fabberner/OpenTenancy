import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 058: the unit page for staff and its reduced version in the owner portal, on the demo data. */
test.describe('unit page', () => {
  test('staff open a unit from the property, see its lease and come back from the lease', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await page.getByRole('link', { name: 'WE 01', exact: true }).click();
    await page.waitForURL(/\/units\/\d+$/);

    await expect(page.getByTestId('unit-title')).toHaveText('WE 01');
    await expect(page.getByTestId('unit-status')).toBeVisible();
    await expect(page.getByTestId('unit-current-lease')).toContainText('Schulz, Jonas');
    await expect(page.getByTestId('unit-lease-covers')).toContainText('TG 01');
    await expect(page.getByTestId('unit-owners')).toContainText('Mustermann, Max');

    await openTab(page, 'unit-tab-leases');
    await expect(page.getByTestId('unit-occupancy')).toContainText('Schulz, Jonas');

    await openTab(page, 'unit-tab-meters');
    await expect(page.getByTestId('meter-section')).toBeVisible();

    await openTab(page, 'unit-tab-overview');
    await page.getByTestId('unit-lease-link').click();
    await page.waitForURL(/\/leases\/\d+/);
    await page.locator('[data-testid^="lease-unit-link-"]', { hasText: 'WE 01' }).click();
    await page.waitForURL(/\/units\/\d+/);
    await expect(page.getByTestId('unit-title')).toHaveText('WE 01');
  });

  test('owners open their unit in the portal without tenant names', async ({ page }) => {
    await login(page, USERS.ownerA, '/portal/ownership');
    await page.locator('[data-testid^="portal-unit-link-"]').first().click();
    await page.waitForURL(/\/portal\/units\/\d+$/);

    await expect(page.getByTestId('portal-unit-title')).toContainText('W1');
    await expect(page.getByTestId('portal-unit-share')).toContainText('1/1');
    await expect(page.locator('main')).not.toContainText('Schulz');
  });
});
