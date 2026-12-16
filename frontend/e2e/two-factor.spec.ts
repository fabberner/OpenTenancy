import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 188, decision 551: the user menu leads to the page of the Keycloak account where a login sets up an
 * authenticator app; the session of the application signs in there too.
 */
test.describe('two-factor sign-in', () => {
  test('the user menu opens the page where an authenticator app is set up', async ({
    page,
    context,
  }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('user-menu').click();
    const link = page.getByTestId('two-factor');
    await expect(link).toHaveAttribute('href', /\/account\/account-security\/signing-in$/);
    const [account] = await Promise.all([context.waitForEvent('page'), link.click()]);
    await account.waitForLoadState();
    await expect(
      account.getByText(/Authenticator application|Authenticator-Anwendung/i).first(),
    ).toBeVisible({
      timeout: 30_000,
    });
  });
});
