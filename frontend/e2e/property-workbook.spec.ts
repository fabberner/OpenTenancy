import { readFileSync } from 'node:fs';

import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * The property workbook (requirement 156): the empty template is imported as it is – its example rows form a whole
 * property with owner, tenant, lease, meter and bank account.
 */
test.describe('property workbook', () => {
  test('the template downloads, is checked and imported', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-workbook').click();
    const dialog = page.locator('mat-dialog-container');

    const download = page.waitForEvent('download');
    await dialog.getByTestId('workbook-template').click();
    const template = await download;
    expect(template.suggestedFilename()).toBe('property-workbook.xlsx');

    await dialog.getByTestId('workbook-file').setInputFiles({
      name: 'property-workbook.xlsx',
      mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      buffer: readFileSync(await template.path()),
    });
    await expect(dialog.getByTestId('workbook-summary')).toBeVisible();
    await dialog.getByTestId('workbook-run').click();
    await expect(dialog.getByTestId('workbook-result')).toBeVisible();
    await dialog.getByTestId('workbook-close').click();
    await expect(
      page
        .getByTestId('property-grid')
        .getByRole('link', { name: /Sample house/ })
        .first(),
    ).toBeVisible();
  });
});
