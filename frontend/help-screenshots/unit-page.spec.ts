import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, shoot } from './support/shoot';

/** Screenshots of the unit page (requirement 058) and of the unit page of the owner portal. */
forEachLanguage((language) => {
  test('unit-page', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await page.getByRole('link', { name: 'WE 01', exact: true }).click();
    await page.waitForURL(/\/units\/\d+$/);
    await expect(page.getByTestId('unit-title')).toBeVisible();
    await expect(page.getByTestId('unit-status')).toBeVisible();
    await shoot(page, language, 'units', 'unit-page');

    await openTab(page, 'unit-tab-leases');
    await expect(page.getByTestId('unit-occupancy')).toBeVisible();
    await shoot(page, language, 'units', 'unit-leases', {
      area: page.getByTestId('unit-occupancy'),
    });
  });

  test('unit-page-portal-owner', async ({ page }) => {
    await login(page, USERS.ownerA, '/portal/ownership');
    await page.locator('[data-testid^="portal-unit-link-"]').first().click();
    await page.waitForURL(/\/portal\/units\/\d+$/);
    await expect(page.getByTestId('portal-unit-title')).toBeVisible();
    await shoot(page, language, 'portal-owner', 'unit', { mobile: true });
  });
});
