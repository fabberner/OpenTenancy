import { Locator, Page, expect } from '@playwright/test';

import { openTab } from './tabs';
import { WATER_DAMAGE_REPORT } from './text-pdf';

/**
 * Stores the contractor's report with the property "Wohnanlage Lindenhof" (once; later runs find it) and waits until
 * its text is read – the job reads texts about once a minute (requirement 167). Returns the row of the report.
 */
export async function storeReadableReport(page: Page): Promise<Locator> {
  await page.goto('/properties');
  await page
    .getByTestId('property-grid')
    .getByRole('link', { name: /Wohnanlage Lindenhof/ })
    .click();
  await page.waitForURL(/\/properties\/\d+$/);
  await openTab(page, 'property-tab-documents');
  const documents = page.getByTestId('document-section');
  // Earlier runs (and the other language of the screenshots) stored it already; count only after the list loaded.
  const row = documents.getByRole('row', { name: new RegExp(WATER_DAMAGE_REPORT.name) }).first();
  await expect(documents.getByTestId('document-table')).toBeVisible();
  await page.waitForLoadState('networkidle');
  if ((await row.count()) === 0) {
    await page.getByTestId('document-add').click();
    await page.getByTestId('document-file-input').setInputFiles([WATER_DAMAGE_REPORT]);
    await page.getByTestId('document-category').click();
    await page.getByTestId('document-category-LETTER').click();
    await page.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  }
  await expect(row).toBeVisible();
  await expect
    .poll(
      async () => {
        await page.reload();
        await openTab(page, 'property-tab-documents');
        await expect(row).toBeVisible();
        return row.locator('.text-status').count();
      },
      { timeout: 150_000, intervals: [5_000] },
    )
    .toBe(0);
  return row;
}
