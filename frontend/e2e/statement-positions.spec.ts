import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 074: statement positions and the mixed key. */
test.describe('statement positions', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function openLindenhofCosts(page: Page): Promise<void> {
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-costs');
    await expect(byTestId(page, 'property-positions')).toBeVisible();
  }

  async function positionNames(page: Page): Promise<string[]> {
    await expect(byTestId(page, 'position-name-de-0')).toBeVisible();
    return page
      .locator('[data-testid^="position-name-de-"]')
      .evaluateAll((inputs) => inputs.map((i) => (i as HTMLInputElement).value));
  }

  test('the settings show the preset with water and sewage together', async ({ page }) => {
    await login(page, USERS.adminA, '/settings/cost-types');
    await page.getByRole('tab', { name: 'Statement positions' }).click();
    await expect(byTestId(page, 'positions-preset')).toBeVisible();
    expect(await positionNames(page)).toContain('Wasser und Abwasser');
  });

  test('grouping two cost types of a property shows one position in the run', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await openLindenhofCosts(page);
    // Left over from an interrupted run: back to the default first.
    await expect(page.getByRole('radio', { name: 'Use the default' })).toBeVisible();
    if (await page.getByRole('radio', { name: 'Own positions for this property' }).isChecked()) {
      const reset = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'positions-use-default').click();
      await reset;
    }
    const own = page.waitForResponse((r) => r.url().endsWith('/statement-positions'));
    await byTestId(page, 'positions-own').click();
    expect((await own).status()).toBe(200);
    await expect(byTestId(page, 'positions-differ')).toBeVisible();

    try {
      // Caretaker joins the insurance position.
      let names = await positionNames(page);
      expect(names).toContain('Hauswart');
      await byTestId(page, `position-remove-${names.indexOf('Hauswart')}`).click();
      await expect.poll(() => positionNames(page)).not.toContain('Hauswart');
      names = await positionNames(page);
      const insurance = names.indexOf('Sach- und Haftpflichtversicherung');
      await byTestId(page, `position-cost-types-${insurance}`).click();
      await byTestId(page, 'position-option-BETRKV_14_CARETAKER').click();
      await page.keyboard.press('Escape');
      await byTestId(page, `position-name-de-${insurance}`).fill('Versicherung und Hauswart');
      await byTestId(page, `position-name-en-${insurance}`).fill('Insurance and caretaker');
      const saved = page.waitForResponse(
        (r) => r.url().endsWith('/statement-positions') && r.request().method() === 'PUT',
      );
      await byTestId(page, 'property-positions-save').click();
      expect((await saved).status()).toBe(200);

      // A mixed key needs shares adding up to 100 %.
      await byTestId(page, 'rule-add').click();
      await byTestId(page, 'rule-cost-type').click();
      await byTestId(page, 'rule-cost-type-BETRKV_17_OTHER').click();
      await byTestId(page, 'rule-key').click();
      await byTestId(page, 'rule-key-MIXED').click();
      await expect(byTestId(page, 'rule-parts')).toBeVisible();
      await byTestId(page, 'rule-part-percent-1').fill('40');
      await byTestId(page, 'rule-save').click();
      await expect(byTestId(page, 'rule-parts-error')).toBeVisible();
      await page.keyboard.press('Escape');

      // The run of 2025 (the year of the demo bills) shows both cost types under the position.
      await page.goto('/accounting/statements');
      await byTestId(page, 'run-add').click();
      await byTestId(page, 'run-property').click();
      await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
      await byTestId(page, 'run-from').fill('01/01/2025');
      await byTestId(page, 'run-to').fill('31/12/2025');
      await byTestId(page, 'run-save').click();
      await expect(byTestId(page, 'run-title')).toContainText('Wohnanlage Lindenhof');
      // Requirement 147: the costs are step 3 of the flow.
      await byTestId(page, 'flow-step-3').click();
      try {
        const costs = byTestId(page, 'run-costs');
        for (const costType of [/Hauswart/, /Sach- und Haftpflichtversicherung/]) {
          await expect(costs.getByRole('row', { name: costType }).first()).toContainText(
            'Insurance and caretaker',
          );
        }
      } finally {
        await byTestId(page, 'run-delete').click();
        await byTestId(page, 'confirm-ok').click();
        await expect(page).toHaveURL(/\/accounting\/statements$/);
      }
    } finally {
      await openLindenhofCosts(page);
      const reset = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'positions-use-default').click();
      expect((await reset).status()).toBe(200);
    }
  });
});
