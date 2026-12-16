import { Page, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Fills the sale wizard for Wohnung 1 of the Altbau Gartenstraße, sold to Erika Musterfrau. */
export async function fillSaleWizard(page: Page, transfer: string): Promise<void> {
  await page
    .locator('[data-testid^="sale-item-select-"]', { hasText: 'Wohnung 1' })
    .locator('input')
    .check();
  await page.getByTestId('sale-next-1').click();
  await page.getByTestId('sale-buyer-search').fill('Musterfrau, Erika');
  await page.getByRole('option', { name: 'Musterfrau, Erika' }).click();
  await expect(page.locator('[data-testid^="sale-buyer-"]').first()).toContainText('Musterfrau');
  await page.getByTestId('sale-next-2').click();
  await page.getByTestId('sale-contract-date').fill(transfer.replace(/-\d\d$/, '-01'));
  await page.getByTestId('sale-contract-date').press('Tab');
  await page.getByTestId('sale-transfer-date').fill(transfer);
  await page.getByTestId('sale-transfer-date').press('Tab');
  await page.getByTestId('sale-next-3').click();
  await expect(page.getByTestId('sale-check')).toBeVisible();
}

/**
 * Screenshots of the section "Change of owner" (requirement 063): the wizard and the sale page; the sale is undone
 * afterwards so that the next language can record it again.
 */
forEachLanguage((language) => {
  test('sales', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Altbau Gartenstraße/ })
      .click();
    await openTab(page, 'property-tab-owners');
    const section = page.getByTestId('sale-section');
    await expect(section).toBeVisible();

    const dialog = await openDialog(page, section.getByTestId('sale-add'));
    const transfer = `${new Date().getFullYear() + 1}-04-16`;
    await fillSaleWizard(page, transfer);
    await settle(page);
    await shoot(page, language, 'ownership', 'sale-wizard', { area: dialog });

    await page.getByTestId('sale-record').click();
    await expect(dialog).toHaveCount(0);
    await expect(page.getByTestId('sale-title')).toBeVisible();
    await expect(page.getByTestId('process-section')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'ownership', 'sale-page');

    await page.getByTestId('sale-undo').click();
    await page.getByTestId('process-reason').fill('Screenshot');
    await page.getByTestId('process-reason-save').click();
    await expect(page.getByTestId('sale-status')).toBeVisible();
  });
});
