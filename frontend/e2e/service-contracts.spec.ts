import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';

/** Requirement 174: a manager records a service contract, a price change and the notice. */
test.describe('service contracts', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('record a contract, change the price and record the notice', async ({ page }) => {
    const subject = uniqueName('Gartenpflege');
    await login(page, USERS.managerA, '/service-contracts');
    await byTestId(page, 'contract-create').click();

    // The properties load with the dialog; an empty select does not open.
    await expect(async () => {
      await byTestId(page, 'contract-property').click();
      await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click({ timeout: 1000 });
    }).toPass();
    await byTestId(page, 'contract-provider').fill('Hausmeister');
    await page.getByRole('option', { name: /Hausmeisterservice Schmidt GmbH/ }).click();
    await byTestId(page, 'contract-subject').fill(subject);
    await byTestId(page, 'contract-trade').click();
    await page.getByRole('option', { name: 'Hausmeister', exact: true }).click();
    await byTestId(page, 'contract-start').fill('2026-01-01');
    await byTestId(page, 'contract-minimum-term').fill('24');
    await byTestId(page, 'contract-renewal').fill('12');
    await byTestId(page, 'contract-amount').fill('120');
    await byTestId(page, 'contract-save').click();

    await page.waitForURL(/\/service-contracts\/\d+$/);
    await expect(byTestId(page, 'contract-title')).toHaveText(subject);
    // Ends 31.12.2027; notice 3 months to the end of the term (the defaults of the form).
    await expect(byTestId(page, 'contract-last-notice')).toContainText('30/09/2027');
    await expect(byTestId(page, 'contract-current-amount')).toContainText('€120.00');

    // A price change keeps the old amount in the history.
    await byTestId(page, 'contract-add-amount').click();
    await byTestId(page, 'amount-valid-from').fill('2026-07-01');
    await byTestId(page, 'amount-value').fill('130');
    await byTestId(page, 'amount-save').click();
    await expect(byTestId(page, 'contract-amounts').locator('tbody tr')).toHaveCount(2);

    // The notice: the end is suggested from the terms.
    await byTestId(page, 'contract-notice').click();
    await byTestId(page, 'notice-date').fill('2027-09-01');
    await expect(byTestId(page, 'notice-end')).toHaveValue('31/12/2027');
    await byTestId(page, 'notice-save').click();
    await expect(byTestId(page, 'contract-status')).toContainText('Notice given');

    // The list shows the running contracts by default, so the terminated one is gone from it.
    await page.goto('/service-contracts');
    await expect(byTestId(page, 'contracts')).toContainText('Hausmeisterdienst');
    await expect(byTestId(page, 'contracts')).not.toContainText(subject);
  });

  test('readers see contracts but cannot record them', async ({ page }) => {
    await login(page, USERS.readerA, '/service-contracts');
    await expect(byTestId(page, 'contracts')).toContainText('Hausmeisterdienst');
    await expect(byTestId(page, 'contract-create')).toHaveCount(0);
  });
});
