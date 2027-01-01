import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirements 014, 015: a statement run for the demo property Wohnanlage Lindenhof. */
test.describe('utility statements', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant calculates the statements of 2025 for Lindenhof', async ({ page }) => {
    const lastYear = new Date().getFullYear() - 1;
    await login(page, USERS.accountantA, '/accounting');
    // Requirement 193: utility statements are in the area "Statements".
    await byTestId(page, 'accounting-group-statements').click();

    await byTestId(page, 'run-add').click();
    await byTestId(page, 'run-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(byTestId(page, 'run-from')).toHaveValue(`01/01/${lastYear}`);
    // The demo bills and readings are of 2025.
    await byTestId(page, 'run-from').fill('01/01/2025');
    await byTestId(page, 'run-to').fill('31/12/2025');
    await byTestId(page, 'run-save').click();
    await expect(byTestId(page, 'run-title')).toContainText('Wohnanlage Lindenhof');

    try {
      // Requirement 147: a new run opens at step 2 (completeness); step 3 has the costs and keys.
      await expect(byTestId(page, 'flow-step-2')).toHaveAttribute('aria-current', 'step');
      // Requirement 148: the completeness check in five groups; Continue waits while an error is open, an error
      // accepted with a note no longer blocks.
      for (const group of ['BILLS', 'READINGS', 'PERSONS', 'HEATING', 'KEYS']) {
        await expect(byTestId(page, `completeness-${group}`)).toBeVisible();
      }
      const accept = page.getByTestId('finding-accept');
      const errors = await accept.count();
      for (let left = errors; left > 0; left--) {
        await expect(byTestId(page, 'flow-next')).toBeDisabled();
        await accept.first().click();
        await byTestId(page, 'check-note').fill('E2E: accepted');
        const accepted = page.waitForResponse((r) => r.url().includes('/checks/'));
        await byTestId(page, 'check-note-save').click();
        expect((await accepted).status()).toBe(200);
        await expect(accept).toHaveCount(left - 1);
      }
      await expect(byTestId(page, 'completeness-blocking')).toHaveCount(0);
      await expect(byTestId(page, 'flow-next')).toBeEnabled();
      await byTestId(page, 'flow-next').click();
      await expect(byTestId(page, 'flow-step-3')).toHaveAttribute('aria-current', 'step');
      // Costs of the demo bills: property tax by area, insurance across the year change by days.
      const costs = byTestId(page, 'run-costs');
      await expect(costs).toContainText('Grundsteuer und öffentliche Lasten');
      await expect(costs).toContainText('€1,850.40');
      await expect(costs).toContainText('Sach- und Haftpflichtversicherung');

      // Metering service: heating amount for the first occupant, total for comparison.
      const heating = page.locator('[data-testid^="external-amount-0-"]').first();
      await heating.fill('850.00');
      await page.locator('[data-testid^="external-total-input-"]').first().fill('900.00');
      await expect(page.locator('[data-testid^="external-entered-"]').first()).toContainText(
        'Difference',
      );
      const saved = page.waitForResponse((r) => r.url().endsWith('/external-shares'));
      await byTestId(page, 'external-save').click();
      expect((await saved).status()).toBe(200);

      await byTestId(page, 'flow-next').click();
      const calculated = page.waitForResponse((r) => r.url().endsWith('/calculation'));
      await byTestId(page, 'run-calculate').click();
      expect((await calculated).status()).toBe(200);
      await expect(byTestId(page, 'run-warnings')).toContainText(
        'differ from the total of the metering service',
      );
      // Requirement 028: the combined heating is calculated from the demo readings per HeizkostenV
      // (hot water by the heat meter: 9,360 of 52,000 kWh = 18 %).
      await expect(byTestId(page, 'run-heating')).toContainText('Heating per HeizkostenV');
      await expect(byTestId(page, 'run-heating')).toContainText('9,360 kWh (18 %)');
      // Requirement 076: the seeded water increase of 32 % against the final run of the year before.
      const plausibility = byTestId(page, 'run-plausibility');
      await expect(plausibility).toContainText('Wasserversorgung');
      await expect(plausibility).toContainText('+ 32 %');
      await plausibility.getByTestId('plausibility-mark').first().click();
      await byTestId(page, 'check-note').fill('Price increase of the water supplier');
      const marked = page.waitForResponse((r) => r.url().includes('/checks/'));
      await byTestId(page, 'check-note-save').click();
      expect((await marked).status()).toBe(200);
      await expect(byTestId(page, 'plausibility-checked').first()).toContainText(
        'Price increase of the water supplier',
      );

      // Step 5: one statement per lease as preview.
      await byTestId(page, 'flow-next').click();
      await expect(byTestId(page, 'flow-step-5')).toHaveAttribute('aria-current', 'step');
      const statements = byTestId(page, 'run-statements');
      // Not by position: while the statements load, the table has a row "no statements".
      await statements.locator('tr[data-testid^="statement-"]').first().click();
      await expect(byTestId(page, 'statement-lines')).toContainText('Grundsteuer');
      await expect(byTestId(page, 'statement-lines')).toContainText('Heating cost regulation');
      await expect(byTestId(page, 'statement-heating')).toContainText('consumption + area');
      await expect(byTestId(page, 'statement-summary')).toContainText('Prepayments');
      await page.getByRole('button', { name: 'Close' }).click();
    } finally {
      await byTestId(page, 'run-delete').click();
      const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'confirm-ok').click();
      expect((await deleted).status()).toBe(204);
      await expect(page).toHaveURL(/\/accounting\/statements$/);
    }
  });

  test('reader sees the runs without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/statements');

    await expect(byTestId(page, 'runs')).toBeVisible();
    await expect(byTestId(page, 'run-add')).toHaveCount(0);
  });
});
