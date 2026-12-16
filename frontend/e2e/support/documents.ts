import { Locator, Page, expect } from '@playwright/test';

import { openTab } from './tabs';
import { textPdf } from './text-pdf';

/**
 * Uploads a text PDF with the property "Wohnanlage Lindenhof" (a new name each time, so runs do not meet) and returns
 * its row in the documents section with the document ID.
 */
export async function uploadToLindenhof(
  page: Page,
  name: string,
  category: string,
  lines: readonly string[],
  description?: string,
): Promise<{ row: Locator; id: number }> {
  await page.goto('/properties');
  await page
    .getByTestId('property-grid')
    .getByRole('link', { name: /Wohnanlage Lindenhof/ })
    .click();
  await page.waitForURL(/\/properties\/\d+$/);
  await openTab(page, 'property-tab-documents');
  await page.getByTestId('document-add').click();
  await page.getByTestId('document-file-input').setInputFiles([textPdf(name, lines)]);
  await page.getByTestId('document-category').click();
  await page.getByTestId(`document-category-${category}`).click();
  if (description) {
    await page.getByTestId('document-description').fill(description);
  }
  await page.getByTestId('document-upload').click();
  await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  const row = page.getByTestId('document-section').getByRole('row', { name: new RegExp(name) });
  await expect(row).toHaveCount(1);
  const testId = await row.locator('[data-testid^="document-open-"]').getAttribute('data-testid');
  return { row, id: Number(testId?.replace('document-open-', '')) };
}
