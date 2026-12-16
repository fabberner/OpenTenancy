import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 071: the tax overview of Lindenhof with the demo depreciation and loan. */
test.describe('tax overview', () => {
  test('an accountant opens the tax overview of Lindenhof', async ({ page }) => {
    const year = new Date().getFullYear();
    await login(page, USERS.accountantA, '/accounting');
    // Requirement 193: the tax overview is in the area "Tax and export".
    await page.getByTestId('accounting-group-tax').click();
    await page.waitForURL(/\/accounting\/tax-overview$/);
    await expect(page.getByTestId('tax-notice')).toContainText('no tax advice');

    await page.getByTestId('tax-year').click();
    await page.getByRole('option', { name: String(year) }).click();
    // The first property is preset once the properties are loaded; open the list afterwards.
    await expect(page.getByTestId('tax-line-RENT')).toBeVisible();
    await page.getByTestId('tax-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();

    // Demo depreciation: (450,000.00 − 90,000.00) × 2 % = 7,200.00 a year.
    await expect(page.getByTestId('tax-buildings')).toContainText('€7,200.00');
    await expect(page.getByTestId('tax-line-DEPRECIATION')).toContainText('€7,200.00');
    // The demo loan pays interest every month.
    await expect(page.getByTestId('tax-line-LOAN_INTEREST')).not.toContainText('€0.00');

    await page.getByTestId('tax-open-DEPRECIATION').click();
    await expect(page.locator('tr.item').first()).toContainText('€7,200.00');
    await expect(page.getByTestId('export-tax-overview')).toBeVisible();
  });

  test('read-only users see the overview without export and editing', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/tax-overview');
    // The first property is preset once the properties are loaded; open the list afterwards.
    await expect(page.getByTestId('tax-line-RENT')).toBeVisible();
    await page.getByTestId('tax-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(page.getByTestId('tax-buildings')).toBeVisible();
    await expect(page.getByTestId('export-tax-overview')).toHaveCount(0);
    await expect(page.locator('[data-testid^="tax-edit-depreciation-"]')).toHaveCount(0);
  });
});
