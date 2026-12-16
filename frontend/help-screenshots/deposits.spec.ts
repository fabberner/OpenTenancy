import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the deposit sections of the chapter "Leases" (requirement 072). */
forEachLanguage((language) => {
  test('leases deposits', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await login(page, USERS.accountantA, '/accounting/deposits');
    await expect(page.getByTestId('deposits').locator('tbody tr').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'leases', 'deposits');

    // The result step of the settlement of Clara Winter's deposit, without finalizing it.
    await page
      .getByTestId('deposits')
      .locator('tbody tr', { hasText: 'Winter' })
      .getByRole('link')
      .click();
    await page.getByTestId('deposit-settle').click();
    const next = page.locator('button[matStepperNext]');
    await next.nth(0).click();
    await next.nth(1).click();
    await page.getByTestId('settlement-add-other').click();
    await page
      .getByTestId('settlement-other-reason-0')
      .fill(language === 'de' ? 'Schaden Badezimmertür' : 'Damage bathroom door');
    await page.getByTestId('settlement-other-amount-0').fill('200');
    await next.nth(2).click();
    await page.getByTestId('settlement-retention').fill('150');
    await page
      .getByTestId('settlement-retention-reason')
      .fill(language === 'de' ? 'Nebenkostenabrechnung steht aus' : 'Utility statement pending');
    await page.getByTestId('settlement-to-result').click();
    await expect(page.getByTestId('settlement-payout')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'leases', 'deposit-settlement');
  });
});
