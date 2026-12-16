import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 072: the deposit overview and the settlement of the demo deposit of Clara Winter (ended lease). */
test.describe('deposits', () => {
  test('an accountant settles the deposit of an ended lease and opens the letter', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting');
    await page.getByTestId('to-deposits').click();
    await page.waitForURL(/\/accounting\/deposits$/);
    const row = page.getByTestId('deposits').locator('tbody tr', { hasText: 'Winter' });
    await expect(row).toContainText('€1,853.18');
    await row.getByRole('link').click();
    await page.waitForURL(/\/leases\/\d+$/);

    // 1,830.00 + interest 1.83 + 9.15 + 12.20 = 1,853.18.
    await expect(page.getByTestId('deposit-balance')).toHaveText('€1,853.18');
    await page.getByTestId('deposit-settle').click();
    const next = page.locator('button[matStepperNext]');
    await next.nth(0).click();
    // Open items (if any) stay unchecked for this test.
    for (const box of await page.locator('[data-testid^="settlement-item-"] input').all()) {
      if (await box.isChecked()) {
        await box.uncheck();
      }
    }
    await next.nth(1).click();
    await page.getByTestId('settlement-add-other').click();
    await page.getByTestId('settlement-other-reason-0').fill('Schaden Badezimmertür');
    await page.getByTestId('settlement-other-amount-0').fill('200');
    await next.nth(2).click();
    await page.getByTestId('settlement-retention').fill('150');
    await page.getByTestId('settlement-retention-reason').fill('Nebenkostenabrechnung steht aus');
    await page.getByTestId('settlement-to-result').click();
    // 1,853.18 − 200.00 − 150.00 = 1,503.18.
    await expect(page.getByTestId('settlement-payout')).toHaveText('€1,503.18');
    await page.getByTestId('settlement-iban').fill('DE89370400440532013000');
    await page.getByTestId('settlement-finalize').click();

    await expect(page.getByTestId('deposit-status')).toHaveText('Settlement in progress');
    await expect(page.getByTestId('deposit-settlement')).toContainText('Settlement final');
    const download = page.waitForEvent('download');
    await page.getByTestId('deposit-letter').click();
    expect((await download).suggestedFilename()).toMatch(/\.pdf$/);
  });

  test('read-only users see the overview with sums but cannot export', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/deposits');
    await expect(page.getByTestId('deposits')).toContainText('Brandt');
    await expect(page.locator('[data-testid^="deposit-sum-"]').first()).toBeVisible();
    await expect(page.getByTestId('export-deposits')).toHaveCount(0);
  });
});
