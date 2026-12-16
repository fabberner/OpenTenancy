import { readFileSync } from 'node:fs';

import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { moreAction } from '../e2e/support/more';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Importing data" (requirement 156): the check of the template as it is. The owner of the
 * example row exists already, so the check names her as an existing contact (requirement 222).
 */
forEachLanguage((language) => {
  test('importing-data', async ({ page }) => {
    await login(page, USERS.managerA, '/contacts');
    await page.getByTestId('contact-create').click();
    await page.getByTestId('contact-first-name').fill('Anna');
    await page.getByTestId('contact-last-name').fill('Beispiel');
    await page.getByTestId('contact-save').click();
    await expect(page.getByTestId('contact-title')).toHaveText('Beispiel, Anna');
    const contactUrl = page.url();
    await page.goto('/properties');
    await page.getByTestId('property-workbook').click();
    const dialog = page.locator('mat-dialog-container');
    const download = page.waitForEvent('download');
    await dialog.getByTestId('workbook-template').click();
    const template = await download;
    await dialog.getByTestId('workbook-file').setInputFiles({
      name: template.suggestedFilename(),
      mimeType: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      buffer: readFileSync(await template.path()),
    });
    await expect(dialog.getByTestId('workbook-summary')).toBeVisible();
    await expect(dialog.getByTestId('workbook-reused')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'importing-data', 'workbook', { area: dialog });

    await page.keyboard.press('Escape');
    await page.goto(contactUrl);
    await (await moreAction(page, 'contact-delete')).click();
    await page.getByTestId('confirm-ok').click();
    await expect(page).toHaveURL(/\/contacts$/);
  });
});
