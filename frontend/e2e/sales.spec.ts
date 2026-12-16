import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { openTab } from './support/tabs';

/** Undoes earlier recorded sales of the Gartenstraße, so that a repeated run can record the sale again. */
async function undoEarlierSales(page: Page): Promise<void> {
  for (;;) {
    const sale = page
      .getByTestId('sale-section')
      .locator('li', { hasNotText: /Undone|Rückgängig/ })
      .locator('a')
      .first();
    await page.waitForLoadState('networkidle');
    if ((await sale.count()) === 0) {
      return;
    }
    await sale.click();
    if ((await page.getByTestId('sale-undo').count()) === 0) {
      throw new Error(
        'An earlier sale of the Gartenstraße cannot be undone; use a fresh database.',
      );
    }
    await page.getByTestId('sale-undo').click();
    await page.getByTestId('process-reason').fill('E2E cleanup');
    await page.getByTestId('process-reason-save').click();
    await expect(page.getByTestId('sale-status')).toBeVisible();
    await page.goBack();
    await openTab(page, 'property-tab-owners');
  }
}

/** Requirement 063: manager.a sells Wohnung 1 of the Altbau Gartenstraße and works through the change of owner. */
test('manager records a sale and informs the tenants after the land register entry', async ({
  page,
}) => {
  await login(page, USERS.managerA, '/properties');
  await page
    .getByTestId('property-grid')
    .getByRole('link', { name: /Altbau Gartenstraße/ })
    .click();
  await openTab(page, 'property-tab-owners');
  await undoEarlierSales(page);

  await page.getByTestId('sale-add').click();
  await page
    .locator('[data-testid^="sale-item-select-"]', { hasText: 'Wohnung 1' })
    .locator('input')
    .check();
  await page.getByTestId('sale-next-1').click();
  // A new buyer is created from the wizard.
  await page.getByTestId('sale-buyer-new').click();
  await page.getByTestId('contact-first-name').fill('Kira');
  await page.getByTestId('contact-last-name').fill(uniqueName('Käufer'));
  await page.getByTestId('contact-save').click();
  await expect(page.locator('[data-testid^="sale-buyer-"]').first()).toContainText('Kira');
  await page.getByTestId('sale-next-2').click();
  const year = new Date().getFullYear() + 1;
  await page.getByTestId('sale-contract-date').fill(`${year}-03-01`);
  await page.getByTestId('sale-transfer-date').fill(`${year}-04-16`);
  await page.getByTestId('sale-transfer-date').press('Tab');
  await page.getByTestId('sale-next-3').click();
  const check = page.getByTestId('sale-check');
  await expect(check.getByTestId('sale-change-END')).toContainText(`15/04/${year}`);
  await expect(check.getByTestId('sale-change-BUYER')).toContainText('Kira');
  await page.getByTestId('sale-record').click();

  // The sale page with the running process; the tenant letter waits for the land register entry.
  await expect(page.getByTestId('sale-title')).toContainText(`16/04/${year}`);
  const process = page.getByTestId('process-section');
  await expect(process.getByTestId('process-step-4')).toContainText('waits for the previous step');
  await expect(page.getByTestId('sale-leases')).toBeVisible();

  await page.getByTestId('sale-land-register-input').fill(`${year}-05-10`);
  await page.getByTestId('sale-land-register-save').click();
  await expect(page.getByTestId('sale-land-register')).toContainText(`10/05/${year}`);
  await expect(process.getByTestId('process-step-3')).toContainText('Completed automatically');
  await expect(process.getByTestId('process-step-4')).toContainText(`24/05/${year}`);

  await page.getByTestId('sale-tenant-letters').click();
  await expect(process.getByTestId('process-step-4')).toContainText('Completed automatically');
  // After a later step the sale cannot be undone any more.
  await expect(page.getByTestId('sale-undo')).toHaveCount(0);

  // The owners tab shows the buyer from the transfer.
  await page.getByRole('link', { name: 'Altbau Gartenstraße' }).first().click();
  await openTab(page, 'property-tab-owners');
  await expect(page.getByTestId('ownership-table')).toContainText('Kira');
});
