import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 073: owner.a sees the development of the let W1 in "Ahornweg 5" (demo lease of changeset 0095). */
test.describe('owner portal development', () => {
  test('the owner opens the development of their unit on the desktop', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await login(page, USERS.ownerA, '/portal/ownership');
    await page.getByTestId('ownership-to-development').click();
    await page.waitForURL(/\/portal\/development$/);

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Development');
    await expect(page.getByTestId('chart-development').locator('canvas')).toBeVisible();
    await expect(page.getByTestId('chart-development-vacancy')).toBeVisible();
    await page.getByTestId('development-monthly').click();
    await expect(page.getByTestId('chart-development').locator('canvas')).toBeVisible();
    // No tenant names in the portal charts.
    await expect(page.locator('main')).not.toContainText('Lindqvist');
  });

  test('the page fits a phone without horizontal scrolling', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await login(page, USERS.ownerA, '/portal/development');
    await expect(page.getByTestId('chart-development').locator('canvas')).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(0);
  });

  test('tenants do not see the page', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/development');
    await expect(page.getByTestId('development-unavailable')).toBeVisible();
  });
});
