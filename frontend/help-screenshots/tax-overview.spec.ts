import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshot of the chapter "Tax overview" (requirement 071): Lindenhof this year, depreciation opened. */
forEachLanguage((language) => {
  test('tax-overview', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1100 });
    await login(page, USERS.accountantA, '/accounting/tax-overview');
    await page.getByTestId('tax-year').click();
    await page.getByRole('option', { name: String(new Date().getFullYear()) }).click();
    // The first property is preset once the properties are loaded; open the list afterwards.
    await expect(page.getByTestId('tax-line-RENT')).toBeVisible();
    await page.getByTestId('tax-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(page.getByTestId('tax-buildings')).toBeVisible();
    await page.getByTestId('tax-open-DEPRECIATION').click();
    await settle(page);
    await shoot(page, language, 'tax-overview', 'page');
  });
});
