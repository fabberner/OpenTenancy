import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 070: loans with repayment plan; clerks see no financing data (decision 236). */
test.describe('loans', () => {
  test('an accountant records a loan for a property and sees its plan', async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting/loans');
    // Demo loan of Lindenhof.
    await expect(page.getByTestId('loans')).toContainText('Stadtsparkasse Musterstadt');

    await page.getByTestId('loan-create').click();
    await page.getByTestId('loan-property-0').click();
    await page.getByRole('option', { name: 'Altbau Gartenstraße' }).click();
    await page.getByTestId('loan-principal').fill('200000');
    await page.getByTestId('loan-payout').fill('2026-01-01');
    await page.getByTestId('loan-first').fill('2026-02-01');
    await page.getByTestId('loan-rate').fill('3.6');
    await page.getByTestId('loan-instalment').fill('1000');
    await page.getByTestId('loan-number').fill(`E2E-${Date.now()}`);
    await page.getByTestId('loan-save').click();

    await page.waitForURL(/\/accounting\/loans\/\d+$/);
    // First instalment: 200,000.00 × 3.6 % ÷ 12 = 600.00 interest.
    await expect(page.getByTestId('loan-plan').locator('tbody tr').first()).toContainText(
      '€600.00',
    );

    await page.getByTestId('loan-event-amount').fill('10000');
    await page.getByTestId('loan-event-date').fill('2026-07-01');
    await page.getByTestId('loan-event-add').click();
    await expect(page.getByTestId('loan-events')).toContainText('Special repayment');

    // Requirement 214, L33: 7 % from 1 March 2026 – the instalment of 1,000.00 no longer covers the interest.
    await expect(page.getByTestId('loan-never-repaid')).toHaveCount(0);
    await page.getByTestId('loan-event-type').click();
    await page.getByTestId('loan-event-type-RATE_CHANGE').click();
    await page.getByTestId('loan-event-rate').fill('7');
    await page.getByTestId('loan-event-date').fill('2026-03-01');
    await page.getByTestId('loan-event-add').click();
    await expect(page.getByTestId('loan-never-repaid')).toContainText(
      'With the instalment of €1,000.00 the loan is never repaid',
    );

    await page.getByTestId('loan-delete').click();
    await page.getByTestId('confirm-ok').click();
    await page.waitForURL(/\/accounting\/loans$/);
  });

  test('the demo loan warns about the debt at the end of the fixed interest', async ({ page }) => {
    // Requirement 214, L33: the fixed interest of the demo loan ends in five months.
    await login(page, USERS.accountantA, '/accounting/loans');
    const row = page.getByTestId('loans').locator('tr', { hasText: 'Stadtsparkasse Musterstadt' });
    await expect(row.locator('[data-testid^="loan-warning-"]')).toHaveText('warning');
    await row.getByRole('link', { name: 'Stadtsparkasse Musterstadt' }).click();
    await expect(page.getByTestId('loan-fixed-end-warning')).toContainText('are still owed');
    await expect(page.getByTestId('loan-never-repaid')).toHaveCount(0);
  });

  test('a clerk sees no financing tab', async ({ page }) => {
    await login(page, USERS.clerkA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-owners');
    await expect(page.locator('[data-tab-classes~="property-tab-financing"]')).toHaveCount(0);
  });
});
