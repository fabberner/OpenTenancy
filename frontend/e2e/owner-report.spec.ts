import { expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';

/**
 * Requirement 186: the demo owner Olivia Ahorn (her WEG flat is let through OpenTenancy) gets a report; the manager
 * previews it, creates the reports of the previous month, and she finds hers in the owner portal.
 */
test.describe('Monthly owner report', () => {
  test('a manager previews and creates the report, the owner sees it in the portal', async ({
    page,
    browser,
  }) => {
    await login(page, USERS.managerA, '/');
    const contacts = await callApiJson<{ items: { id: number; displayName: string }[] }>(
      page,
      'GET',
      '/api/v1/contacts?q=Ahorn&size=10',
    );
    const olivia = contacts.items.find((c) => c.displayName === 'Ahorn, Olivia')!;

    await page.goto('/accounting/owner-reports');
    const state = page.getByTestId(`owner-report-state-${olivia.id}`);
    await expect(state).toContainText(/Not created yet – in the portal|In the portal since/);

    await page.getByTestId(`owner-report-preview-${olivia.id}`).click();
    await expect(page.getByTestId('owner-report-totals')).toContainText('Rent due');
    await expect(page.getByTestId('owner-report-leases-0')).toContainText(/M-\d{6}/);
    await page.getByRole('button', { name: 'Close' }).click();

    const created = page.waitForResponse(
      (r) => /\/owner-reports\/\d{4}-\d{2}$/.test(r.url()) && r.request().method() === 'POST',
    );
    await page.getByTestId('owner-report-create').click();
    await page.getByTestId('confirm-ok').click();
    expect((await created).status()).toBe(200);
    await expect(state).toContainText('In the portal since');

    // The owner finds the report among her documents.
    const owner = await browser.newPage();
    await login(owner, USERS.ownerA, '/portal/documents');
    await expect(owner.getByText(/Monatsbericht|Monthly report/).first()).toBeVisible();
    await owner.close();
  });
});
