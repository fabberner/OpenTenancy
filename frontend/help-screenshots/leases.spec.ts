import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';
import { openTab } from '../e2e/support/tabs';
import { rowAction } from '../e2e/support/more';

/** Screenshots of the lease chapters (requirement 035). */
forEachLanguage((language) => {
  test('leases', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/leases');

    const schulz = page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ });
    await expect(schulz).toBeVisible();
    await shoot(page, language, 'leases', 'list', { area: main });

    // Requirement 224: one picture per step of a new lease; the lease is not saved.
    const dialog = await openDialog(page, page.getByTestId('lease-create'));
    // Requirement 222: a stepped rent, so that step 3 shows its rent steps too.
    // The dialog may still open or load its properties: open the list again until the property is there.
    await expect(async () => {
      if (!(await page.getByRole('listbox').isVisible())) {
        await page.getByTestId('lease-property').click();
      }
      await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    // The units load after the property is chosen: open the list again until the unit is there.
    const unit = page.getByRole('option', { name: /^WE 03 / });
    await expect(async () => {
      if (!(await page.getByRole('listbox').isVisible())) {
        await page.getByTestId('lease-units').click();
      }
      await unit.click({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await page.keyboard.press('Escape');
    await expect(page.getByRole('listbox')).toHaveCount(0);
    await shoot(page, language, 'leases', 'form-units', { area: dialog });

    await page.getByTestId('lease-next').click();
    await page.getByTestId('lease-start').fill('2027-03-01');
    await page.getByTestId('lease-rent-type').click();
    await page.getByTestId('lease-rent-type-STEPPED').click();
    await expect(page.getByRole('listbox')).toHaveCount(0);
    await shoot(page, language, 'leases', 'form-terms', { area: dialog });

    await page.getByTestId('lease-next').click();
    await page.getByTestId('lease-tenant-search').fill('Beispiel');
    await page
      .getByRole('option', { name: /Beispiel/ })
      .first()
      .click();
    await page.getByTestId('rent-component-amount-0').fill('800');
    await page.getByTestId('rent-component-amount-1').fill('150');
    await page.getByTestId('rent-step-add').click();
    await page.getByTestId('rent-step-date-0').fill('2028-03-01');
    await page.getByTestId('rent-step-amount-0').fill('830');
    await page.getByTestId('rent-step-add').click();
    await page.getByTestId('rent-step-date-1').fill('2029-03-01');
    await page.getByTestId('rent-step-amount-1').fill('860');
    await page.getByTestId('lease-deposit-type').click();
    await page.getByTestId('lease-deposit-type-CASH').click();
    await page.getByTestId('lease-deposit-amount').fill('2400');
    await page.getByTestId('lease-persons').fill('2');
    await page.getByTestId('lease-tenant-search').scrollIntoViewIfNeeded();
    await shoot(page, language, 'leases', 'form-tenants', { area: dialog });
    const steps = dialog.getByTestId('rent-steps');
    await steps.scrollIntoViewIfNeeded();
    await shoot(page, language, 'leases', 'form-steps', { area: steps });

    await page.getByTestId('lease-next').click();
    await expect(page.getByTestId('lease-summary')).toBeVisible();
    await shoot(page, language, 'leases', 'form-check', { area: dialog });
    await escape(page);
    await expect(dialog).toHaveCount(0);

    await page.getByTestId('to-adjustments').click();
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.getByTestId('adjustments').locator('tbody tr').nth(1)).toBeVisible();
    await shoot(page, language, 'rent-adjustments', 'overview', { area: main });

    await page.goto('/leases');
    await page.getByTestId('lease-search').fill('Schulz');
    await settle(page);
    await page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    await expect(page.getByTestId('lease-title')).toBeVisible();
    await shoot(page, language, 'leases', 'detail');

    await openTab(page, 'lease-tab-account');
    await shoot(page, language, 'charges', 'account', {
      area: page.getByTestId('account-section'),
    });

    // An increase to the comparative rent in preparation (not saved).
    await openTab(page, 'lease-tab-rent');
    const increase = await openDialog(page, page.getByTestId('increase-add'));
    await page.getByTestId('increase-new-rent').fill('850');
    await page
      .getByTestId('increase-justification')
      .fill(language === 'de' ? 'Mietspiegel 2026, Feld B3' : 'Rent index 2026, field B3');
    await shoot(page, language, 'rent-adjustments', 'increase', { area: increase });
    await escape(page);
    await expect(increase).toHaveCount(0);

    // A move-in protocol draft, deleted again afterwards.
    await openTab(page, 'lease-tab-meters');
    await page.getByTestId('handover-move-in').click();
    await expect(page.getByTestId('handover-title')).toBeVisible();
    await shoot(page, language, 'handover-protocols', 'page');
    await page.getByTestId('back-to-lease').click();
    const protocols = page.getByTestId('handover-protocols');
    await rowAction(page, protocols, language === 'de' ? 'Löschen' : 'Delete');
    await page.getByTestId('confirm-ok').click();
    await expect(protocols.getByRole('row')).toHaveCount(2);
  });

  test('subsidized-housing', async ({ page }) => {
    const dialog = page.locator('mat-dialog-container');
    // Requirement 048: the binding of W1 in Ahornweg 5 ended last month (demo data).
    await login(page, USERS.adminA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Ahornweg 5/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    const pending = page.locator('[data-testid^="unit-subsidy-confirm-"]').first();
    await expect(pending).toBeVisible();
    await openDialog(page, pending);
    await shoot(page, language, 'units', 'subsidy-end', { area: dialog });
    await escape(page);
    await expect(dialog).toHaveCount(0);

    // The lease M-000002 of the subsidized WE 02 in Lindenhof has no WBS.
    await page.goto('/leases');
    await page.getByTestId('lease-search').fill('Neumann');
    await settle(page);
    await page.getByRole('row', { name: /Neumann, Lena/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    await expect(page.getByTestId('warning-WBS_MISSING')).toBeVisible();
    await shoot(page, language, 'leases', 'wbs-check');
  });
});
