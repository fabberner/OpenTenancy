import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshot of the key register (requirement 176). */
forEachLanguage((language) => {
  test('keys', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await settle(page);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-keys');
    await expect(page.locator('section.key-type').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'keys', 'register');
  });
});
