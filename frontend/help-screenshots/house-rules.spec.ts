import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/**
 * Screenshots of the house rules form and its text (requirements 079, 173); the PDF picture comes from
 * HouseRulesIntegrationTest.
 */
forEachLanguage((language) => {
  test('house-rules', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await settle(page);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-documents');
    await expect(page.getByTestId('house-rules')).toBeVisible();
    const form = await openDialog(page, page.getByTestId('house-rules-create'));
    await page
      .getByTestId('hr-waste')
      .fill(language === 'de' ? 'im Hof links' : 'in the yard on the left');
    await page.getByTestId('hr-caretaker').fill('Herr Krause, 0170 1234567');
    await form.locator('mat-dialog-content').evaluate((el) => el.scrollTo(0, 0));
    await shoot(page, language, 'properties', 'house-rules-form', { area: form });
    // Requirement 173: the sample text by section, to edit.
    await page.getByTestId('hr-next').click();
    await expect(page.getByTestId('hr-section-title-0')).toBeVisible();
    await form.locator('mat-dialog-content').evaluate((el) => el.scrollTo(0, 0));
    await shoot(page, language, 'properties', 'house-rules-text', { area: form });
    await escape(page);
    await expect(form).toHaveCount(0);
  });
});
