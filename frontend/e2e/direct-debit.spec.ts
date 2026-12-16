import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Fourth day of the month after next, moved to a Monday on weekends: a bank working day far enough ahead. */
function collection(): { month: string; day: string } {
  const today = new Date();
  const day = new Date(Date.UTC(today.getFullYear(), today.getMonth() + 2, 4));
  const weekday = day.getUTCDay();
  day.setUTCDate(day.getUTCDate() + (weekday === 6 ? 2 : weekday === 0 ? 1 : 0));
  const iso = day.toISOString().slice(0, 10);
  return { month: iso.slice(0, 7), day: iso };
}

/** Requirement 181: the demo mandates of Lindenhof, a run with pre-notification and the pain.008 file. */
test.describe('Direct debit', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant creates a run, announces it and downloads the file', async ({ page }) => {
    const { month, day } = collection();
    await login(page, USERS.accountantA, '/accounting/direct-debits');
    await expect(byTestId(page, 'creditor-missing')).toHaveCount(0);

    await byTestId(page, 'run-add').click();
    await byTestId(page, 'run-account').click();
    await page.getByRole('option', { name: 'Mietkonto Musterbank' }).click();
    await byTestId(page, 'run-month').fill(month);
    await byTestId(page, 'run-collection-date').fill(day);
    await byTestId(page, 'run-create').click();

    const lines = byTestId(page, 'run-lines');
    await expect(lines).toContainText('Jonas Schulz');
    await expect(byTestId(page, 'run-status')).toHaveText('Draft');

    await byTestId(page, 'run-pre-notify').click();
    await expect(page.locator('mat-snack-bar-container')).toContainText('Pre-notifications');
    await expect(byTestId(page, 'line-notify-needed')).toHaveCount(0);

    const download = page.waitForEvent('download');
    await byTestId(page, 'run-create-file').click();
    expect((await download).suggestedFilename()).toBe(
      `SEPA-Lastschrift_${month}_Mietkonto-Musterbank.xml`,
    );
    await expect(byTestId(page, 'run-status')).toHaveText('File created');

    await byTestId(page, 'run-submitted').click();
    await expect(byTestId(page, 'run-status')).toHaveText('Submitted to the bank');

    // The mandate shows its last collection on the lease.
    await lines.getByRole('link', { name: 'Jonas Schulz' }).click();
    await expect(byTestId(page, 'mandates-section')).toContainText('Last collection');
  });

  test('clerks see runs but cannot create them', async ({ page }) => {
    await login(page, USERS.clerkA, '/accounting/direct-debits');
    await expect(page.getByRole('heading', { name: 'Direct debits' })).toBeVisible();
    await expect(byTestId(page, 'run-add')).toHaveCount(0);
  });
});
