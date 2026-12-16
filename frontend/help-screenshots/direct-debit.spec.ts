import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Fourth day of the next month, moved to a Monday on weekends: a bank working day far enough ahead. */
function nextCollection(): { month: string; day: string } {
  const today = new Date();
  const day = new Date(Date.UTC(today.getFullYear(), today.getMonth() + 1, 4));
  const weekday = day.getUTCDay();
  day.setUTCDate(day.getUTCDate() + (weekday === 6 ? 2 : weekday === 0 ? 1 : 0));
  const iso = day.toISOString().slice(0, 10);
  return { month: iso.slice(0, 7), day: iso };
}

/**
 * Screenshots of the chapter "Direct debit" (requirement 181) with the demo mandates of Lindenhof: the run of the
 * next month (created by the first language, opened by the second), the creditor identifier and the mandates.
 */
forEachLanguage((language) => {
  test('direct debit', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await login(page, USERS.accountantA, '/accounting/direct-debits');
    const main = page.locator('main');
    await settle(page);

    const existing = page.locator('[data-testid^="run-"]').filter({ hasText: 'Musterbank' });
    if ((await existing.count()) === 0) {
      const { month, day } = nextCollection();
      await page.getByTestId('run-add').click();
      await page.getByTestId('run-account').click();
      await page.getByRole('option', { name: 'Mietkonto Musterbank' }).click();
      await page.getByTestId('run-month').fill(month);
      await page.getByTestId('run-collection-date').fill(day);
      await page.getByTestId('run-create').click();
    } else {
      await existing.first().click();
    }
    await expect(page.getByTestId('run-lines')).toBeVisible();
    await shoot(page, language, 'direct-debit', 'run', { area: main });

    await page.getByTestId('run-back').click();
    await page
      .getByRole('tab', { name: language === 'de' ? 'Gläubiger-ID' : 'Creditor identifier' })
      .click();
    await expect(page.getByTestId('creditor-id')).toHaveValue('DE98ZZZ09999999999');
    await shoot(page, language, 'direct-debit', 'creditor-id', { area: main });

    await page.getByRole('tab', { name: language === 'de' ? 'Läufe' : 'Runs' }).click();
    await page.locator('[data-testid^="run-"]').filter({ hasText: 'Musterbank' }).first().click();
    await page.getByTestId('run-lines').getByRole('link', { name: 'Jonas Schulz' }).click();
    const mandates = page.getByTestId('mandates-section');
    await expect(mandates).toContainText('M-');
    await mandates.scrollIntoViewIfNeeded();
    await shoot(page, language, 'direct-debit', 'mandates', { area: mandates });
  });
});
