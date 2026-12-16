import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 064: a property in Austria works as framework, a German one keeps its legal rules. */
test.describe('jurisdictions', () => {
  test('the Austrian demo property shows the framework and offers no rent increase', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-search').fill('Mariahilf');
    await page.waitForURL(/q=Mariahilf/);
    await page.waitForLoadState('networkidle');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnhaus Mariahilf/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await expect(page.getByTestId('jurisdiction-AT')).toBeVisible();
    await expect(page.getByTestId('jurisdiction-hint')).toBeVisible();

    // The capping limit belongs to German law and is not offered.
    await page.getByTestId('property-edit').click();
    await expect(page.getByTestId('property-capping-limit')).toHaveCount(0);
    await page.keyboard.press('Escape');

    // The lease of Top 1: hint line, no rent increase, no landlord confirmation.
    await openTab(page, 'property-tab-leases');
    await page
      .getByRole('link', { name: /Gruber/ })
      .first()
      .click();
    await page.waitForURL(/\/leases\/\d+$/);
    await expect(page.getByTestId('jurisdiction-hint')).toBeVisible();
    await openTab(page, 'lease-tab-rent');
    await expect(page.getByTestId('rent-increase-jurisdiction')).toBeVisible();
  });

  test('a German property shows its country without hint', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await expect(page.getByTestId('jurisdiction-DE')).toBeVisible();
    await expect(page.getByTestId('jurisdiction-hint')).toHaveCount(0);
  });
});
