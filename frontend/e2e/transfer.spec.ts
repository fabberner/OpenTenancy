import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** The full export (requirement 155): queued, run by the job, downloaded as ZIP. */
test.describe('full export', () => {
  test('an administrator exports all data and downloads the ZIP', async ({ page }) => {
    test.setTimeout(120_000);
    await login(page, USERS.adminA, '/settings');
    const section = page.getByTestId('transfer-section');
    await expect(section).toBeVisible();
    // The demo organization has data: no import.
    await expect(page.getByTestId('transfer-import')).toHaveCount(0);

    await page.getByTestId('transfer-export').click();
    // The job runs every 10 seconds; the list refreshes itself.
    const download = section.locator('[data-testid^="transfer-download-"]').first();
    await expect(download).toBeVisible({ timeout: 60_000 });
    const file = page.waitForEvent('download');
    await download.click();
    expect((await file).suggestedFilename()).toMatch(/^opentenancy-export-\d+\.zip$/);
  });
});
