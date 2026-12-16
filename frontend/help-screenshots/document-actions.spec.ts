import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { storeNoticeOfJonas } from '../e2e/support/termination';
import { textPdf } from '../e2e/support/text-pdf';
import { escape, forEachLanguage, settle, shoot } from './support/shoot';

const REPORT = textPdf('Maengelanzeige-Fahrradkeller.pdf', [
  'Mängelanzeige',
  'Das Schloss des Fahrradkellers klemmt seit einer Woche.',
]);

/** Screenshots of tickets and bills from documents (requirement 170): the menu and the prefilled ticket. */
forEachLanguage((language) => {
  test('document actions', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-documents');
    const section = page.getByTestId('document-section');
    await expect(section.getByTestId('document-table')).toBeVisible();
    await page.waitForLoadState('networkidle');
    const row = section.getByRole('row', { name: new RegExp(REPORT.name) }).first();
    if ((await row.count()) === 0) {
      await page.getByTestId('document-add').click();
      await page.getByTestId('document-file-input').setInputFiles([REPORT]);
      await page.getByTestId('document-category').click();
      await page.getByTestId('document-category-LETTER').click();
      await page.getByTestId('document-description').fill('Mängelanzeige Fahrradkeller');
      await page.getByTestId('document-upload').click();
      await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    }
    await expect(row).toBeVisible();
    await row.locator('[data-testid^="document-actions-"]').click();
    const menu = page.locator('.mat-mdc-menu-panel');
    await expect(menu).toBeVisible();
    await settle(page);
    await shoot(page, language, 'documents', 'actions');

    await menu.locator('[data-testid^="document-create-ticket-"]').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('ticket-from-document')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'tickets', 'from-document', { area: dialog });
    await escape(page);
  });
});

/** Screenshot of "Recording a termination from the letter" (requirement 171). */
forEachLanguage((language) => {
  test('termination', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const row = await storeNoticeOfJonas(page);
    await row.locator('[data-testid^="document-actions-"]').click();
    await page.locator('[data-testid^="document-record-termination-"]').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('termination-explanation')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'leases', 'termination', { area: dialog });
    await escape(page);
  });
});
