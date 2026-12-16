import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';
import { openTab } from '../e2e/support/tabs';

/** Screenshots of the WEG chapters (requirement 040), from the demo community "Ahornweg 5". */
forEachLanguage((language) => {
  test('weg', async ({ page }) => {
    const main = page.locator('main.content');
    const tab = (en: string, de: string) =>
      page.getByRole('tab', { name: new RegExp(language === 'de' ? de : en) });
    await login(page, USERS.adminA, '/properties');
    await settle(page);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Ahornweg 5/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();
    await expect(page.getByTestId('community-title')).toBeVisible();
    await shoot(page, language, 'weg-community', 'page');

    await page.locator('[data-testid^="budget-2"]').first().click();
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'weg-house-money', 'budget', { area: main });
    await page.goBack();

    await tab('Unit accounts', 'Einheitenkonten').click();
    await page.getByTestId('unit-accounts').getByRole('link').first().click();
    await expect(page.getByTestId('unit-account-title')).toBeVisible();
    await shoot(page, language, 'weg-house-money', 'account', { area: main });
    await page.goBack();

    await tab('Annual statements', 'Jahresabrechnungen').click();
    // The demo data have no annual statement; the first language prepares one of the current year.
    const existing = page.locator('[data-testid^="statement-2"]');
    await expect(page.getByTestId('statements')).toBeVisible();
    await settle(page);
    if ((await existing.count()) > 0) {
      await expect(async () => {
        await existing.first().click({ timeout: 2000 });
        await expect(page.getByTestId('statement-title')).toBeVisible({ timeout: 2000 });
      }).toPass({ timeout: 30_000 });
    } else {
      await page.getByTestId('statement-year').fill(String(new Date().getFullYear()));
      await page.getByTestId('statement-add').click();
    }
    await expect(page.getByTestId('statement-title')).toBeVisible();
    await shoot(page, language, 'weg-annual-statement', 'page');
    await page.goBack();

    await tab('Meetings', 'Versammlungen').click();
    await page
      .locator('[data-testid^="meeting-"]')
      .filter({ has: page.locator('xpath=self::a') })
      .first()
      .click();
    await expect(page.getByTestId('meeting-title')).toBeVisible();
    await shoot(page, language, 'weg-meetings', 'page');
  });
});
