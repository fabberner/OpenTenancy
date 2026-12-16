import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { storeReadableReport } from './support/full-text';
import { openTab } from './support/tabs';
import { MORE } from './support/more';

/** Requirement 167: documents are found by their text, with the passage; the text can be read at the document. */
test.describe('full text of documents', () => {
  test.describe.configure({ mode: 'serial' });

  test('a manager finds a scan by a word of its text and reads the text', async ({ page }) => {
    test.setTimeout(240_000);
    await login(page, USERS.managerA, '/');
    const row = await storeReadableReport(page);

    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('Wasserschaden Keller');
    const passage = page.locator('[data-testid^="search-passage-DOCUMENT-"]').first();
    await expect(passage).toContainText('Wasserschaden');
    await expect(passage.locator('mark.ot-hit').first()).toBeVisible();
    await page.keyboard.press('Escape');

    // Requirement 194: in the "⋮" menu of the row.
    await row.getByRole('button', { name: MORE }).first().click();
    await page.getByRole('menu').locator('[data-testid^="document-edit-"]').click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('document-text-panel').click();
    await expect(dialog.getByTestId('document-text-content')).toContainText(
      'Leitung hinter dem Heizungsraum undicht',
    );
    await expect(dialog.getByTestId('document-text-status')).toHaveText('Searchable');
  });

  test('the document list finds the scan by its text', async ({ page }) => {
    await login(page, USERS.managerA, '/documents');
    await page.getByTestId('document-search').fill('Heizungsraum');
    await expect(page.getByRole('row', { name: /Scan_0042\.pdf/ })).toHaveCount(1);
  });
});

/** Requirement 168: a photographed letter is recognized by the OCR container and found by its text. */
test.describe('text recognition', () => {
  test('a photo of a letter is found by its text after recognition', async ({ browser, page }) => {
    test.setTimeout(300_000);
    // The "photo": a letter rendered by the browser, saved as PNG – no text layer, only pixels.
    const paper = await browser.newPage({ viewport: { width: 1240, height: 600 } });
    await paper.setContent(
      '<body style="background:#fff;font:32px Arial;padding:40px">' +
        '<p>Hausverwaltung Lindenhof</p><p>Ankuendigung: Fensterwartung am 14. Januar</p>' +
        '<p>Bitte halten Sie den Zugang zu den Fenstern frei.</p></body>',
    );
    const photo = {
      name: 'Foto_Brief.png',
      mimeType: 'image/png',
      buffer: await paper.screenshot(),
    };
    await paper.close();

    await login(page, USERS.managerA, '/');
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-documents');
    await page.getByTestId('document-add').click();
    await page.getByTestId('document-file-input').setInputFiles([photo]);
    await page.getByTestId('document-category').click();
    await page.getByTestId('document-category-LETTER').click();
    await page.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    // Read and recognized in the background (about a minute each); the search finds the photo then.
    await expect
      .poll(
        () =>
          page.evaluate(async () => {
            const stored = Object.values(sessionStorage).join(' ');
            const token = /"access_token":"([^"]+)"/.exec(stored)?.[1];
            const response = await fetch('/api/v1/search?q=Fensterwartung', {
              headers: { Authorization: `Bearer ${token}` },
            });
            return response.ok ? response.text() : '';
          }),
        { timeout: 240_000, intervals: [10_000] },
      )
      .toContain('Foto_Brief.png');
  });
});
