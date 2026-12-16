import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';
import { openTab } from '../e2e/support/tabs';

/** Screenshots of the utility cost chapters (requirement 037). */
forEachLanguage((language) => {
  test('utility-statements', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/settings/cost-types');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'cost-types', 'list', { area: main });

    await page.goto('/properties');
    await settle(page);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-costs');
    await shoot(page, language, 'cost-types', 'rules', {
      area: page.getByTestId('allocation-section'),
    });
    await shoot(page, language, 'heating-costs', 'setup', {
      area: page.getByTestId('heating-section'),
    });
    await openTab(page, 'property-tab-meters');
    await shoot(page, language, 'meters', 'section', { area: page.getByTestId('meter-section') });
    const readings = await openDialog(
      page,
      page.locator('[data-testid^="meter-readings-"]').first(),
    );
    await shoot(page, language, 'meters', 'readings', { area: readings });
    await escape(page);
    await expect(readings).toHaveCount(0);

    await page.goto('/accounting/bills');
    await expect(page.getByTestId('bills')).toBeVisible();
    await shoot(page, language, 'bills', 'list', { area: main, mobile: true });
    const bill = await openDialog(page, page.getByTestId('bill-add'));
    await shoot(page, language, 'bills', 'form', { area: bill });
    await escape(page);
    await expect(bill).toHaveCount(0);

    // A statement run of last year for the demo property, deleted again at the end.
    await page.goto('/accounting/statements');
    await openDialog(page, page.getByTestId('run-add'));
    await page.getByTestId('run-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await page.getByTestId('run-save').click();
    await expect(page.getByTestId('run-title')).toContainText('Wohnanlage Lindenhof');

    // Requirement 147: the six steps of the flow, one picture each.
    await expect(page.getByTestId('flow-step-2')).toHaveAttribute('aria-current', 'step');
    await shoot(page, language, 'utility-statements', 'step-2', { area: main });
    await page.getByTestId('flow-step-1').click();
    await shoot(page, language, 'utility-statements', 'step-1', { area: main });
    await page.getByTestId('flow-step-3').click();
    await expect(page.getByTestId('run-costs')).toBeVisible();
    await shoot(page, language, 'utility-statements', 'step-3', { area: main });
    await shoot(page, language, 'external-cost-shares', 'tab', { area: main });

    await page.getByTestId('flow-step-4').click();
    await page.getByTestId('run-calculate').click();
    await expect(page.getByTestId('run-not-calculated')).toHaveCount(0);
    await shoot(page, language, 'utility-statements', 'step-4', { area: main });
    // Requirement 076: the plausibility warnings of the demo run (water + 32 %, the insurance bill twice).
    await expect(page.getByTestId('run-plausibility')).toBeVisible();
    await shoot(page, language, 'utility-statements', 'check', {
      area: page.getByTestId('run-plausibility'),
    });

    await page.getByTestId('flow-step-5').click();
    await expect(page.getByTestId('run-statements')).toBeVisible();
    await shoot(page, language, 'utility-statements', 'step-5', { area: main });
    await page.getByTestId('flow-step-6').click();
    await expect(page.getByTestId('run-finalize')).toBeVisible();
    await shoot(page, language, 'utility-statements', 'step-6', { area: main });

    await page.getByTestId('run-delete').click();
    await page.getByTestId('confirm-ok').click();
    await expect(page.getByTestId('runs')).toBeVisible();

    await page.goto('/settings/cost-types');
    await page.locator('.cost-types-tab-checks').click();
    await expect(page.getByTestId('check-settings')).toBeVisible();
    await shoot(page, language, 'utility-statements', 'check-settings', {
      area: page.getByTestId('check-settings'),
    });
  });
});
