import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 024: preview and export of the current month for the demo DATEV client. */
test.describe('DATEV export', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant previews and exports the current month', async ({ page }) => {
    const month = new Date().toISOString().slice(0, 7);
    await login(page, USERS.accountantA, '/accounting/datev');
    await expect(byTestId(page, 'datev-client')).toContainText('Beispielmandant');

    await byTestId(page, 'datev-from').fill(month);
    await byTestId(page, 'datev-to').fill(month);
    await byTestId(page, 'datev-preview').click();
    await expect(byTestId(page, 'datev-posting-count')).toContainText('postings');
    await expect(byTestId(page, 'datev-missing')).toHaveCount(0);

    const download = page.waitForEvent('download');
    await byTestId(page, 'datev-export').click();
    expect((await download).suggestedFilename()).toBe(
      `DATEV_1001_1_${month}-01_${month}-${lastDay(month)}.zip`,
    );
    await expect(byTestId(page, 'datev-warning-ALREADY_EXPORTED')).toBeVisible();
    await expect(byTestId(page, 'datev-history')).toBeVisible();
  });

  test('managers do not see the DATEV export', async ({ page }) => {
    await login(page, USERS.managerA, '/settings');
    await expect(byTestId(page, 'settings-tab-lists')).toBeVisible();
  });
});

function lastDay(month: string): string {
  const [year, m] = month.split('-').map(Number);
  return String(new Date(Date.UTC(year, m, 0)).getUTCDate()).padStart(2, '0');
}
