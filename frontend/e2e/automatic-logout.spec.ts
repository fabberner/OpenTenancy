import { expect, test } from '@playwright/test';

import { login } from './support/login';

/** Automatic logout after inactivity (requirement 113); the browser's clock is moved on instead of waiting. */
test.describe('automatic logout', () => {
  test('warns a minute before, keeps the login on request and logs out after 30 minutes', async ({
    page,
  }) => {
    await login(page);
    await page.clock.install();
    await page.goto('/leases');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

    await page.clock.fastForward('29:01');
    await expect(page.getByTestId('idle-countdown')).toBeVisible();
    await page.getByTestId('idle-stay').click();
    await expect(page.getByTestId('idle-countdown')).toHaveCount(0);

    await page.clock.fastForward('29:01');
    await expect(page.getByTestId('idle-countdown')).toBeVisible();
    await page.clock.fastForward('01:00');

    // Straight back to the login (requirement 149); the server session has ended.
    await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    // The page offers the password field again (the reason appears after the next login, see app.spec.ts; logging
    // in again here would fail on the clock moved an hour ahead, which makes every new token look expired).
    await expect(page.locator('#password')).toBeVisible();
  });
});
