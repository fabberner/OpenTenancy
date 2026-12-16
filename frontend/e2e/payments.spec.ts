import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';
import { openActor } from './support/actors';
import { callApiJson } from './support/api';
import { importCamt } from './support/camt';
import { uniqueName } from './support/names';
import {
  archiveScenarioProperty,
  createPerson,
  createScenarioProperty,
  currentMonth,
} from './support/scenario-data';

/** Requirement 008: payments, allocation to leases and charges. */
test.describe('payments', () => {
  // The tests share the open demo payment "Unbekannter Absender": one after another.
  test.describe.configure({ mode: 'default' });
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant assigns an unknown payment to a lease and undoes it again', async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting');

    const open = byTestId(page, 'open-payments');
    const row = open.getByRole('row', { name: /Unbekannter Absender/ });
    await expect(row).toContainText('€49.99');
    await row.getByRole('button', { name: 'Assign' }).click();
    await expect(byTestId(page, 'no-suggestions')).toBeVisible();
    await byTestId(page, 'allocation-search').fill('Neumann');
    await page.getByRole('option', { name: /Neumann, Lena/ }).click();
    // Dialogs hide the page behind them from the accessibility tree: wait for the server, not the row.
    const allocated = page.waitForResponse((r) => r.url().endsWith('/allocation'));
    await byTestId(page, 'allocation-save').click();
    expect((await allocated).status()).toBe(200);
    await expect(row).toHaveCount(0);

    // The payment now belongs to the lease; undo returns it to the payments to be checked.
    await page.getByRole('tab', { name: 'All payments' }).click();
    await byTestId(page, 'payment-search').fill('Unbekannter');
    const assigned = byTestId(page, 'all-payments').getByRole('row', {
      name: /Unbekannter Absender/,
    });
    await expect(assigned).toContainText('Neumann, Lena');
    await assigned.getByRole('button', { name: 'Undo allocation' }).click();
    const undone = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await undone).status()).toBe(200);
    await page.getByRole('tab', { name: /To be checked/ }).click();
    await expect(open.getByRole('row', { name: /Unbekannter Absender/ })).toBeVisible();
  });

  test('accountant splits an open payment between two leases and undoes it (requirement 214)', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting');

    const open = byTestId(page, 'open-payments');
    const row = open.getByRole('row', { name: /Unbekannter Absender/ });
    await row.getByRole('button', { name: 'Assign' }).click();
    await byTestId(page, 'allocation-split').click();
    await byTestId(page, 'split-debtor-0').fill('Neumann');
    await page.getByRole('option', { name: /Neumann, Lena/ }).click();
    await byTestId(page, 'split-amount-0').fill('24.99');
    await byTestId(page, 'split-debtor-1').fill('Schulz');
    await page
      .getByRole('option', { name: /Schulz, Jonas/ })
      .first()
      .click();
    await byTestId(page, 'split-amount-1').fill('20');
    await expect(byTestId(page, 'split-rest')).toContainText('€5.00');
    await expect(byTestId(page, 'split-save')).toBeDisabled();
    await byTestId(page, 'split-amount-1').fill('25');
    await expect(byTestId(page, 'split-rest')).toContainText('€0.00');
    const split = page.waitForResponse(
      (r) => r.url().endsWith('/split') && r.request().method() === 'POST',
    );
    await byTestId(page, 'split-save').click();
    expect((await split).status()).toBe(200);
    await expect(row).toHaveCount(0);

    // "All payments" shows the bank transaction once, with its parts; undoing opens it again.
    await page.getByRole('tab', { name: 'All payments' }).click();
    await byTestId(page, 'payment-search').fill('Unbekannter');
    const original = byTestId(page, 'all-payments').getByRole('row', {
      name: /Unbekannter Absender/,
    });
    await expect(original).toHaveCount(1);
    await expect(original).toContainText('Split');
    await expect(original).toContainText('€24.99');
    await expect(original).toContainText('€25.00');
    await rowAction(page, original, 'Undo split');
    const undone = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await undone).status()).toBe(200);
    await page.getByRole('tab', { name: /To be checked/ }).click();
    await expect(open.getByRole('row', { name: /Unbekannter Absender/ })).toBeVisible();
  });

  test('accountant records a cash payment on a lease and deletes it', async ({ page }) => {
    await login(page, USERS.accountantA, '/leases');
    await byTestId(page, 'lease-search').fill('Wagner');
    await page.getByRole('row', { name: /Wagner, Paul/ }).click();
    await openTab(page, 'lease-tab-account');

    await byTestId(page, 'payment-add').click();
    await byTestId(page, 'payment-amount').fill('25.00');
    await byTestId(page, 'payment-purpose').fill('E2E Barzahlung');
    await byTestId(page, 'payment-save').click();
    const payment = byTestId(page, 'lease-payment-table').getByRole('row', {
      name: /E2E Barzahlung/,
    });
    await expect(payment).toContainText('€25.00');

    await rowAction(page, payment, 'Delete');
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await deleted).status()).toBe(204);
    await expect(payment).toHaveCount(0);
  });

  test('accountant chooses a property first and imports into its accounts (requirement 115)', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting');

    await byTestId(page, 'payments-property').click();
    await page.getByRole('menuitemradio', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(page).toHaveURL(/propertyId=/);
    // The demo account is used for all properties, so its open payment belongs to every property.
    await expect(
      byTestId(page, 'open-payments').getByRole('row', { name: /Unbekannter Absender/ }),
    ).toBeVisible();

    await byTestId(page, 'import-open').click();
    await byTestId(page, 'import-account').click();
    await expect(page.getByRole('option', { name: /Mietkonto Musterbank/ })).toContainText(
      'for all properties',
    );
    await page.keyboard.press('Escape');
    await byTestId(page, 'import-close').click();
    await expect(byTestId(page, 'import-run')).toHaveCount(0);
  });

  test('reader sees payments without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting');

    await expect(byTestId(page, 'open-payments')).toContainText('Unbekannter Absender');
    await expect(byTestId(page, 'import-open')).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Assign' })).toHaveCount(0);
  });

  test('accountant imports a CAMT file: one payment allocated automatically, one assigned by hand (requirement 225)', async ({
    page,
    browser,
  }) => {
    // A lease of its own (activated, this month), so the import changes no demo account; the manager creates it.
    const manager = await openActor(browser, USERS.managerA, '/properties');
    const lastName = uniqueName('Camt');
    const property = await createScenarioProperty(manager.page, uniqueName('Kontoauszug'), [
      { name: 'WE 01', areaSqm: 55 },
    ]);
    try {
      const tenant = await createPerson(manager.page, { firstName: 'Erik', lastName });
      const { id: leaseId } = await callApiJson<{ id: number }>(
        manager.page,
        'POST',
        '/api/v1/leases',
        {
          propertyId: property.id,
          unitIds: [property.units[0].id],
          usage: 'RESIDENTIAL',
          startDate: currentMonth().first,
          rentType: 'STANDARD',
          parties: [{ contactId: tenant, role: 'TENANT' }],
          rentComponents: [
            { type: 'BASE_RENT', amount: 700 },
            { type: 'UTILITY_PREPAYMENT', amount: 150 },
          ],
          activate: true,
        },
      );
      const { reference } = await callApiJson<{ reference: string }>(
        manager.page,
        'GET',
        `/api/v1/leases/${leaseId}`,
      );
      await login(page, USERS.accountantA, '/accounting');
      const sender = `E2E Absender ${lastName}`;

      // Rule 1 of the matching: the lease reference and exactly the open amount; the other one has no reference.
      const result = await importCamt(page, /Mietkonto Musterbank/, [
        { amount: '850.00', party: `${lastName} Erik`, purpose: `Miete ${reference}` },
        { amount: '42.17', party: sender, purpose: 'Überweisung' },
      ]);
      expect(result).toContain('2 transactions read: 1 allocated automatically, 1 to be checked');

      const open = byTestId(page, 'open-payments');
      const row = open.getByRole('row', { name: new RegExp(sender) });
      await expect(row).toContainText('€42.17');
      await expect(open.getByRole('row', { name: new RegExp(`Miete ${reference}`) })).toHaveCount(
        0,
      );
      await row.getByRole('button', { name: 'Assign' }).click();
      await byTestId(page, 'allocation-search').fill(lastName);
      await page.getByRole('option', { name: new RegExp(lastName) }).click();
      const allocated = page.waitForResponse((r) => r.url().endsWith('/allocation'));
      await byTestId(page, 'allocation-save').click();
      expect((await allocated).status()).toBe(200);
      await expect(row).toHaveCount(0);

      await page.goto(`/leases/${leaseId}`);
      await openTab(page, 'lease-tab-account');
      const payments = byTestId(page, 'lease-payment-table');
      await expect(
        payments.getByRole('row', { name: new RegExp(`Miete ${reference}`) }),
      ).toContainText('€850.00');
      await expect(payments.getByRole('row', { name: /Überweisung/ })).toContainText('€42.17');
    } finally {
      // Imported payments cannot be deleted; they stay allocated to the lease of the archived property.
      await archiveScenarioProperty(manager.page, property.id);
      await manager.close();
    }
  });
});
