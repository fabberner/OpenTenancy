import { Page, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { resetPaperless } from '../e2e/support/paperless';
import { openTab } from '../e2e/support/tabs';
import { textPdf } from '../e2e/support/text-pdf';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Paperless-ngx" (requirement 163): the connection of organization A to the Paperless-ngx
 * stand-in of the demo data.
 */
forEachLanguage((language) => {
  test('paperless connection', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    const section = page.getByTestId('paperless-settings');
    await section.scrollIntoViewIfNeeded();
    await section.getByTestId('paperless-check').click();
    await expect(section.getByTestId('paperless-state')).toContainText('3.5.1');
    await settle(page);
    await shoot(page, language, 'paperless', 'settings', { area: section });

    await section.getByTestId('paperless-edit').click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('paperless-test').click();
    await expect(dialog.getByTestId('paperless-check-result')).toContainText('3.5.1');
    await settle(page);
    await shoot(page, language, 'paperless', 'connect', { area: dialog });
  });

  test('paperless inbox', async ({ page }) => {
    await resetPaperless();
    await login(page, USERS.managerA, '/documents?tab=inbox');
    await page.getByTestId('document-inbox-item-11').click();
    await expect(page.getByTestId('document-inbox-property')).toContainText('Wohnanlage Lindenhof');
    await expect(page.locator('.preview iframe')).toBeVisible();
    await settle(page);
    // Requirement 224: the inbox is also used on phones.
    await shoot(page, language, 'paperless', 'inbox', { mobile: true });
  });

  test('paperless bill', async ({ page }) => {
    await resetPaperless();
    await login(page, USERS.accountantA, '/documents?tab=inbox');
    await page.getByTestId('document-inbox-item-11').click();
    await page.getByTestId('document-inbox-record-bill').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('bill-invoice-number')).toHaveValue('HS-2026-117');
    await settle(page);
    await shoot(page, language, 'paperless', 'bill', { area: dialog });
    await dialog.getByRole('button', { name: language === 'de' ? 'Abbrechen' : 'Cancel' }).click();
  });
});

/** A notice and a lease of Wohnanlage Lindenhof (once; the other language finds them). */
async function storeDocuments(page: Page): Promise<void> {
  await page.goto('/properties');
  await page
    .getByTestId('property-grid')
    .getByRole('link', { name: /Wohnanlage Lindenhof/ })
    .click();
  await page.waitForURL(/\/properties\/\d+$/);
  await openTab(page, 'property-tab-documents');
  const section = page.getByTestId('document-section');
  await expect(section.getByTestId('document-table')).toBeVisible();
  await page.waitForLoadState('networkidle');
  const documents = [
    {
      name: 'Aushang-Treppenhaus.pdf',
      category: 'LETTER',
      lines: ['Aushang', 'Treppenhausreinigung'],
    },
    {
      name: 'Mietvertrag-WE-01.pdf',
      category: 'CONTRACT',
      lines: ['Mietvertrag', 'Wohnung WE 01'],
    },
  ];
  for (const document of documents) {
    if ((await section.getByRole('row', { name: new RegExp(document.name) }).count()) > 0) {
      continue;
    }
    await page.getByTestId('document-add').click();
    await page
      .getByTestId('document-file-input')
      .setInputFiles([textPdf(document.name, document.lines)]);
    await page.getByTestId('document-category').click();
    await page.getByTestId(`document-category-${document.category}`).click();
    await page.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    await expect(section.getByRole('row', { name: new RegExp(document.name) })).toHaveCount(1);
  }
}

/** Screenshots of "Send documents to Paperless-ngx" (requirement 169): the confirmation and the bulk export. */
forEachLanguage((language) => {
  test('paperless export', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await storeDocuments(page);
    await page.goto('/documents');
    for (const name of ['Aushang-Treppenhaus.pdf', 'Mietvertrag-WE-01.pdf']) {
      await page
        .getByRole('row', { name: new RegExp(name) })
        .first()
        .locator('mat-checkbox')
        .click();
    }
    await page.getByTestId('documents-send-to-paperless').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('paperless-export-count')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'paperless', 'export', { area: dialog });
  });

  test('paperless bulk export', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    const dialog = page.locator('mat-dialog-container');
    // The documents just stored are read in the background; their progress bar would keep the page busy.
    test.setTimeout(240_000);
    await expect
      .poll(
        async () => {
          await page.reload();
          return page.getByTestId('document-text-progress').textContent();
        },
        { timeout: 180_000, intervals: [5_000] },
      )
      .toMatch(/searchable|durchsuchbar/);
    const section = page.getByTestId('paperless-settings');
    await section.scrollIntoViewIfNeeded();
    await section.getByTestId('paperless-bulk-export').click();
    await dialog.getByTestId('paperless-export-property').click();
    await expect(page.getByRole('option', { name: 'Wohnanlage Lindenhof' })).toBeVisible();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(dialog.getByTestId('paperless-export-count')).toBeVisible();
    // Only the dialog: the settings page behind may still show the progress of reading texts.
    await expect(dialog.locator('mat-progress-bar')).toHaveCount(0);
    await shoot(page, language, 'paperless', 'bulk-export', { area: dialog });
  });
});
