import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshot of the chapter "Loans" (requirement 070) with the demo loan of Lindenhof. */
forEachLanguage((language) => {
  test('loans', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await login(page, USERS.accountantA, '/accounting/loans');
    await page.getByRole('link', { name: 'Stadtsparkasse Musterstadt' }).click();
    await expect(page.getByTestId('chart-loan-debt').locator('canvas')).toBeVisible();
    // Requirement 214, L33: the demo loan's fixed interest ends in five months.
    await expect(page.getByTestId('loan-fixed-end-warning')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'loans', 'plan');
  });
});
