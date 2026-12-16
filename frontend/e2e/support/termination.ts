import { Locator, Page, expect } from '@playwright/test';

import { openTab } from './tabs';
import { textPdf } from './text-pdf';

/** The letter of Jonas Schulz (demo tenant), stored with his lease once; returns its row in the lease documents. */
export async function storeNoticeOfJonas(page: Page): Promise<Locator> {
  const name = 'Kuendigung-Schulz.pdf';
  await page.goto('/leases?q=Schulz');
  await page
    .getByRole('row', { name: /Schulz, Jonas/ })
    .first()
    .click();
  await page.waitForURL(/\/leases\/\d+/);
  await openTab(page, 'lease-tab-documents');
  const section = page.getByTestId('document-section');
  await expect(section.getByTestId('document-table')).toBeVisible();
  await page.waitForLoadState('networkidle');
  const row = section.getByRole('row', { name: new RegExp(name) }).first();
  if ((await row.count()) === 0) {
    await page.getByTestId('document-add').click();
    await page
      .getByTestId('document-file-input')
      .setInputFiles([
        textPdf(name, ['Kündigung', 'Hiermit kündige ich die Wohnung fristgerecht.']),
      ]);
    await page.getByTestId('document-category').click();
    await page.getByTestId('document-category-LETTER').click();
    await page.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  }
  await expect(row).toBeVisible();
  return row;
}
