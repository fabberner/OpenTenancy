import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Screenshots of statement positions and the mixed key (requirement 074). */
forEachLanguage((language) => {
  test('statement-positions', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/settings/cost-types');
    await page.locator('.cost-types-tab-positions').click();
    await expect(page.getByTestId('positions')).toBeVisible();
    await shoot(page, language, 'cost-types', 'positions', { area: main });

    await page.goto('/properties');
    await settle(page);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-costs');
    await expect(page.getByTestId('positions')).toBeVisible();
    await shoot(page, language, 'cost-types', 'property-positions', {
      area: page.getByTestId('property-positions'),
    });

    const rule = await openDialog(page, page.getByTestId('rule-add'));
    await page.getByTestId('rule-cost-type').click();
    await page.getByTestId('rule-cost-type-BETRKV_02_WATER_SUPPLY').click();
    await page.getByTestId('rule-key').click();
    await page.getByTestId('rule-key-MIXED').click();
    await expect(page.getByTestId('rule-parts')).toBeVisible();
    await shoot(page, language, 'cost-types', 'mixed-key', { area: rule });
    await escape(page);
    await expect(rule).toHaveCount(0);
  });
});
