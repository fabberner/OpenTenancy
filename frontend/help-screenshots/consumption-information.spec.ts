import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Consumption information" (requirement 183) with the demo metering company of
 * Lindenhof: the metering services with the assigned units, the consumption of WE 01 and the tenant portal.
 */
forEachLanguage((language) => {
  test('consumption-information', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1000 });
    await login(page, USERS.adminA, '/settings/metering');
    await expect(page.locator('[data-testid^="metering-service-"]').first()).toContainText(
      'Muster-Messdienst',
    );
    await expect(page.getByTestId('metering-residential-unit-0001')).toContainText('WE 01');
    await settle(page);
    await shoot(page, language, 'consumption-information', 'services', {
      area: page.locator('main'),
    });

    await page.goto('/properties');
    // The list opens with the tiles (decision 540).
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await page.getByRole('link', { name: 'WE 01', exact: true }).click();
    await page.waitForURL(/\/units\/\d+$/);
    await openTab(page, 'unit-tab-meters');
    const consumption = page.getByTestId('unit-consumption');
    await expect(consumption.getByTestId('unit-consumption-HEATING')).toBeVisible();
    await shoot(page, language, 'consumption-information', 'unit', { area: consumption });
  });

  test('portal-tenant-consumption', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/consumption');
    await expect(page.locator('[data-testid^="portal-consumption-20"]').first()).toBeVisible();
    await shoot(page, language, 'portal-tenant', 'consumption', { mobile: true });
  });
});
