import { expect, test } from '@playwright/test';

import { monthsDueThisYear } from './support/due-dates';
import { USERS, login } from './support/login';

/** Requirement 032: owner.a (Olivia Ahorn, W1 of "WEG Ahornweg 5", chair of the advisory board) in the portal. */
test.describe('owner portal', { tag: '@mobile' }, () => {
  const year = new Date().getFullYear();

  test('owner sees their unit, house money account, budget, register, board and the bills as board member', async ({
    page,
  }) => {
    await login(page, USERS.ownerA, '/portal');
    // By address: on a phone the tab bar pages its tabs with a CSS transform, which a test click cannot reach
    // (portal-layout.spec.ts covers the tabs), and the overview of an owner with a community has no link to it
    // (requirement 215).
    await page.goto('/portal/ownership');
    await expect(page.getByTestId('portal-properties')).toContainText('Ahornweg 5 · W1');
    await page.getByRole('link', { name: 'Open' }).click();

    await expect(page.getByTestId('portal-community-title')).toHaveText('WEG Ahornweg 5');
    await expect(page.getByTestId('portal-unit-account')).toHaveCount(1);
    await expect(page.getByTestId('portal-unit-account')).toContainText('W1 · W-000001');
    await expect(page.getByTestId('portal-budget')).toContainText('€295.00 per month');
    await expect(page.getByTestId('portal-register')).toContainText(`Wirtschaftsplan ${year}`);
    await expect(page.getByTestId('portal-board')).toContainText('Ahorn, Olivia (chair)');

    // As chair of the advisory board she audits the bills of the year.
    await page.getByRole('button', { name: '›' }).click();
    await expect(
      page.getByRole('heading', { name: `Bills and transactions ${year}` }),
    ).toBeVisible();
    await expect(page.getByTestId('portal-audit')).toContainText(
      'Sach- und Haftpflichtversicherung',
    );

    await page.getByRole('link', { name: 'Show account' }).click();
    await expect(page.getByTestId('portal-unit-account-entries')).toContainText(
      // In the first days of January only the payment is there.
      monthsDueThisYear() > 0 ? 'House money' : 'Payment',
    );
  });

  test('a tenant without ownership sees no properties', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    // The menu is beside the page, on phones behind the menu button (requirement 195).
    await expect(page.getByTestId('portal-nav-home')).toBeAttached();
    // The entry is not offered; opening the page directly shows that nothing is owned.
    await expect(page.getByTestId('portal-nav-ownership')).toHaveCount(0);
    await page.goto('/portal/ownership');
    await expect(page.getByTestId('portal-no-ownership')).toBeVisible();
  });
});
