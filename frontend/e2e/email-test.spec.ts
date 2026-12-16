import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 146: the test email of the organization settings. */
test.describe('test email', () => {
  test('administrators send a test email to themselves', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    await expect(page.getByTestId('email-settings')).toContainText('SMTP server');
    await page.getByTestId('email-test').click();
    await expect(page.getByTestId('email-test-result')).toContainText('The test email was sent to');
  });

  test('other roles do not see the email settings', async ({ page }) => {
    await login(page, USERS.managerA, '/settings');
    await expect(page.getByTestId('read-only-hint')).toBeVisible();
    await expect(page.getByTestId('email-test')).toHaveCount(0);
  });
});
