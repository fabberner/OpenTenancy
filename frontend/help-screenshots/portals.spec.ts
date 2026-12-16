import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';
import { openTab } from '../e2e/support/tabs';
import { rowAction } from '../e2e/support/more';

/** Screenshots of the portal chapters (requirement 041), on a computer and on a phone. */
forEachLanguage((language) => {
  test('portals-staff', async ({ page }) => {
    await login(page, USERS.adminA, '/contacts');
    await settle(page);
    await page.getByRole('row', { name: /Musterfrau, Erika/ }).click();
    await expect(page.getByTestId('contact-title')).toBeVisible();
    await openTab(page, 'contact-tab-portal');
    await expect(page.getByTestId('portal-access-section')).toBeVisible();
    await shoot(page, language, 'portals-staff', 'access', {
      area: page.getByTestId('portal-access-section'),
    });
  });

  test('portal-tenant', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await expect(page.getByTestId('portal-lease')).toBeVisible();
    await shoot(page, language, 'portal-tenant', 'home', { mobile: true });
    await page.goto('/portal/tickets/new');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'portal-tenant', 'report', { mobile: true });
    // Requirement 145: the bell of the portal with the demo notifications.
    await page.goto('/portal');
    await page.getByTestId('notification-bell').click();
    await expect(page.locator('.ot-notification-panel .item').first()).toBeVisible();
    await shoot(page, language, 'portal-tenant', 'bell');
    await page.keyboard.press('Escape');
  });

  test('portal-tenant-missing-rent', async ({ page, browser }) => {
    // Requirement 066: a charge of Jonas Schulz unpaid ten days after its due date; removed again afterwards.
    const staff = await browser.newPage();
    const description = `Schlüssel-${language}-${Date.now()}`;
    const tenDaysAgo = new Date(Date.now() - 10 * 24 * 3600 * 1000).toISOString().slice(0, 10);
    await login(staff, USERS.accountantA, '/leases');
    await staff.getByTestId('lease-search').fill('Schulz');
    await staff.getByRole('row', { name: /M-000001/ }).click();
    await openTab(staff, 'lease-tab-account');
    await staff.getByTestId('charge-add').click();
    await staff.getByTestId('charge-description').fill(description);
    await staff.getByTestId('charge-amount').fill('35.00');
    await staff.getByTestId('charge-due').fill(tenDaysAgo);
    await staff.getByTestId('charge-save').click();
    const row = staff
      .getByTestId('charge-table')
      .getByRole('row', { name: new RegExp(description) });
    await expect(row).toBeVisible();

    await login(page, USERS.tenantA, '/portal');
    const notice = page.locator('[data-testid^="portal-missing-rent-"]');
    await expect(notice).toBeVisible();
    await settle(page);
    await shoot(page, language, 'portal-tenant', 'missing-rent', { area: notice, mobile: true });

    await rowAction(page, row, /Delete|Löschen/);
    const deleted = staff.waitForResponse((r) => r.request().method() === 'DELETE');
    await staff.getByTestId('confirm-ok').click();
    expect((await deleted).status()).toBe(204);
    await staff.close();
  });

  test('portal-owner', async ({ page }) => {
    await login(page, USERS.ownerA, '/portal/ownership');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'portal-owner', 'properties', { mobile: true });

    // Requirement 048: the subsidy binding of W1 ended (demo data); the dialog is not saved.
    const confirm = page.locator('[data-testid^="portal-subsidy-confirm-"]').first();
    await expect(confirm).toBeVisible();
    const dialog = await openDialog(page, confirm);
    await shoot(page, language, 'portal-owner', 'subsidy-end', { area: dialog, mobile: true });
    await escape(page);
    await expect(dialog).toHaveCount(0);
  });

  test('portal-owner-home', async ({ page }) => {
    // Requirement 215 (L53): the start page with the house money account of W1 in "WEG Ahornweg 5".
    await login(page, USERS.ownerA, '/portal');
    await expect(page.locator('[data-testid^="portal-home-community-"]').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'portal-owner', 'home', { mobile: true });
  });

  test('portal-owner-development', async ({ page }) => {
    // Requirement 073: the development of W1 in "Ahornweg 5" (demo lease of changeset 0095).
    await login(page, USERS.ownerA, '/portal/development');
    await expect(page.getByTestId('chart-development').locator('canvas')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'portal-owner', 'development', { mobile: true });
  });
});
