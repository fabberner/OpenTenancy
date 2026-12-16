import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the chapter "Jurisdiction" (requirement 064): the header of the demo property in Vienna. */
forEachLanguage((language) => {
  test('jurisdictions', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await page.getByTestId('property-search').fill('Mariahilf');
    await page.waitForURL(/q=Mariahilf/);
    await page.waitForLoadState('networkidle');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnhaus Mariahilf/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await expect(page.getByTestId('jurisdiction-hint')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'jurisdictions', 'property', {
      area: page.locator('ot-page-header'),
    });
  });
});
