import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { moreAction, rowAction } from './support/more';

/** Requirement 011: cost types and allocation keys per property. */
test.describe('cost types and allocation', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager overrides the allocation key of a cost type for a property', async ({ page }) => {
    const propertyName = `E2E Allocation ${Date.now()}`;
    await login(page, USERS.managerA, '/settings');

    // The BetrKV catalogue with its default keys.
    await byTestId(page, 'settings-tab-lists').click();
    await byTestId(page, 'settings-page-cost-types').click();
    await expect(byTestId(page, 'cost-type-BETRKV_01_PUBLIC_CHARGES')).toContainText('Living area');
    await expect(byTestId(page, 'cost-type-BETRKV_02_WATER_SUPPLY')).toContainText('Persons');

    await page.goto('/properties');
    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(propertyName);
    await byTestId(page, 'address-street').fill('Teststraße');
    await byTestId(page, 'address-house-number').fill('5');
    await byTestId(page, 'address-zip-code').fill('10115');
    await byTestId(page, 'address-city').fill('Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'property-title')).toHaveText(propertyName);
    await openTab(page, 'property-tab-costs');
    const rules = byTestId(page, 'rule-table');

    try {
      // Property tax by units instead of living area.
      await byTestId(page, 'rule-add').click();
      await byTestId(page, 'rule-cost-type').click();
      await byTestId(page, 'rule-cost-type-BETRKV_01_PUBLIC_CHARGES').click();
      await byTestId(page, 'rule-key').click();
      await byTestId(page, 'rule-key-UNITS').click();
      await byTestId(page, 'rule-valid-from').fill('2027-01-01');
      await byTestId(page, 'rule-save').click();
      await expect(rules).toContainText('Units');
      await expect(rules).toContainText('Apartments and commercial units');

      // A consumption key needs a meter type.
      await byTestId(page, 'rule-add').click();
      await byTestId(page, 'rule-cost-type').click();
      await byTestId(page, 'rule-cost-type-BETRKV_02_WATER_SUPPLY').click();
      await byTestId(page, 'rule-key').click();
      await byTestId(page, 'rule-key-CONSUMPTION').click();
      await byTestId(page, 'rule-save').click();
      await expect(page.getByRole('dialog')).toContainText('required');
      await page.getByRole('button', { name: 'Cancel' }).click();
      // The changed dialog asks before it closes (requirement 138).
      await page.getByTestId('confirm-ok').click();

      // Delete the rule: the default key applies again.
      await rowAction(page, rules, 'Delete');
      const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'confirm-ok').click();
      expect((await deleted).status()).toBe(204);
      await expect(rules).toContainText('No rules');
    } finally {
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/properties$/);
    }
  });

  test('reader sees cost types and allocation without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/settings/cost-types');

    await expect(byTestId(page, 'cost-type-BETRKV_17_OTHER')).toBeVisible();
    await expect(byTestId(page, 'cost-type-add')).toHaveCount(0);

    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-costs');
    await expect(byTestId(page, 'allocation-section')).toBeVisible();
    await expect(byTestId(page, 'rule-add')).toHaveCount(0);
  });
});
