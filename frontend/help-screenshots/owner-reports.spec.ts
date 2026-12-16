import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, shoot } from './support/shoot';

/** Screenshot of the section "Monthly owner report" of the chapter "Owner statements" (requirement 186). */
forEachLanguage((language) => {
  test('owner-reports', async ({ page }) => {
    await login(page, USERS.managerA, '/accounting/owner-reports');
    await expect(page.getByTestId('owner-report-table')).toBeVisible();
    await shoot(page, language, 'owner-statements', 'monthly-reports', {
      area: page.locator('main.content'),
    });
  });
});
