import { Page, expect, test } from '@playwright/test';

import { openActor } from './support/actors';
import { callApiJson } from './support/api';
import { importCamt } from './support/camt';
import { TestCommunity, createTestCommunity, unitAccounts } from './support/community-data';
import { monthsDueThisYear } from './support/due-dates';
import { USERS, login } from './support/login';
import { archiveScenarioProperty } from './support/scenario-data';
import { today } from './support/scenario-steps';
import { openTab } from './support/tabs';

/** Requirement 029: WEG community, budget and house money (demo community "WEG Ahornweg 5"). */
test.describe('condominium', () => {
  const year = new Date().getFullYear();

  test('manager sees the active budget and the house money, then drafts and deletes the next budget', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.getByTestId('property-search').fill('Ahornweg');
    await page
      .getByTestId('property-table')
      .getByRole('row', { name: /Ahornweg 5/ })
      .click();
    await openTab(page, 'property-tab-weg');
    const section = page.getByTestId('community-section');
    await expect(section).toContainText('WEG Ahornweg 5');
    await expect(section).toContainText('Ahorn, Olivia');
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();

    await expect(page.getByTestId('community-title')).toHaveText('WEG Ahornweg 5');
    await expect(
      page.getByTestId('budgets').getByRole('row', { name: String(year) }),
    ).toContainText('Active');

    // The house money of the months up to today is charged to the unit accounts (nightly job / start).
    await openCommunityTab(page, 'Unit accounts');
    await page.getByRole('link', { name: 'W-000001' }).click();
    await expect(page.getByTestId('unit-account-title')).toContainText('W-000001');
    if (monthsDueThisYear() > 0) {
      await expect(page.getByTestId('unit-account-entries')).toContainText('House money');
    }
    await expect(page.getByTestId('unit-account-entries')).toContainText('€295.00');
    await page.goBack();

    await page.getByTestId('budget-year').fill(String(year + 1));
    await page.getByTestId('budget-add').click();
    await expect(page.getByRole('heading', { name: `Budget ${year + 1}` })).toBeVisible();
    await page.getByTestId('line-add').click();
    const line = page.getByTestId('line-0');
    await line.getByRole('combobox', { name: 'Kind' }).click();
    await page.getByRole('option', { name: 'Management fee' }).click();
    await line.getByLabel('Description').fill('Verwaltervergütung');
    await line.getByTestId('line-amount').fill('1200');
    const saved = page.waitForResponse((r) => r.url().endsWith('/lines'));
    await page.getByTestId('lines-save').click();
    expect((await saved).status()).toBe(200);
    // 1,200 by co-ownership shares 300/250/250/200 of 1,000: 30 + 25 + 25 + 20 per month.
    await expect(page.getByTestId('monthly-W1')).toHaveText('€30.00');
    await expect(page.getByTestId('monthly-total')).toHaveText('€100.00');

    await page.getByTestId('budget-delete').click();
    await expect(page.getByTestId('community-title')).toBeVisible();
    await expect(
      page.getByTestId('budgets').getByRole('row', { name: String(year + 1) }),
    ).toHaveCount(0);
  });

  test('reader sees the community without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.getByTestId('property-search').fill('Ahornweg');
    await page
      .getByTestId('property-table')
      .getByRole('row', { name: /Ahornweg 5/ })
      .click();
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();
    await expect(page.getByTestId('community-title')).toHaveText('WEG Ahornweg 5');
    await expect(page.getByTestId('budget-add')).toHaveCount(0);
  });
});

/** Requirement 030: annual statement of the demo WEG with the costs of the reference example. */
test.describe('community statement', () => {
  const year = new Date().getFullYear();

  test('manager prepares the annual statement, sees totals and asset report, and deletes the draft', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.getByTestId('property-search').fill('Ahornweg');
    await page
      .getByTestId('property-table')
      .getByRole('row', { name: /Ahornweg 5/ })
      .click();
    await openTab(page, 'property-tab-weg');
    await page.getByTestId('community-open').click();

    await openCommunityTab(page, 'Bank accounts');
    await expect(page.getByTestId('community-bank-accounts')).toContainText(
      'Hausgeldkonto WEG Ahornweg 5',
    );

    await openCommunityTab(page, 'Annual statements');
    await page.getByTestId('statement-year').fill(String(year));
    await page.getByTestId('statement-add').click();
    await expect(page.getByTestId('statement-title')).toHaveText(`Annual statement ${year}`);
    // Insurance 2,400 + caretaker 4,000 + electricity 1,400 + fee 1,200 + reserve 3,600 (the roof is a withdrawal).
    await expect(page.getByTestId('statement-total')).toHaveText('€12,600.00');
    await expect(page.getByTestId('statement-errors')).toHaveCount(0);

    const download = page.waitForEvent('download');
    await page.getByTestId('statement-pdf').click();
    expect((await download).suggestedFilename()).toBe(`Jahresabrechnung-${year}.pdf`);

    await page.getByRole('tab', { name: 'Asset report' }).click();
    // 20,000 + 3,600 contributions − 5,000 roof repair.
    await expect(page.getByTestId('reserve-closing')).toHaveText('€18,600.00');

    await page.getByTestId('statement-delete').click();
    await expect(page.getByTestId('community-title')).toBeVisible();
  });
});

/**
 * Requirement 225 (L79): a community of its own, so activation and finalization do not change the demo WEG.
 *
 * Hand-calculated (co-ownership shares 334/333/333 of 1,000):
 * - budget 1,200.00 a year, monthly house money: 1,200 × 334 / 1,000 / 12 = 33.40; 1,200 × 333 / 1,000 / 12 = 33.30;
 *   total 100.00;
 * - insurance 1,500.00: 1,500 × 334 / 1,000 = 501.00; 1,500 × 333 / 1,000 = 499.50; with the management fee of the
 *   budget (1,200 × 334 / 1,000 = 400.80; 399.60) the units bear 901.80 and 899.10, together 2,700.00.
 */
test.describe('own community', () => {
  // Whole flows from the budget to the statement on a community of their own.
  test.describe.configure({ mode: 'serial', timeout: 180_000 });
  const year = new Date().getFullYear();
  const months = monthsDueThisYear();
  let community: TestCommunity | undefined;

  test.afterAll(async ({ browser }) => {
    if (community) {
      const manager = await openActor(browser, USERS.managerA);
      await archiveScenarioProperty(manager.page, community.property.id);
      await manager.close();
    }
  });

  test('manager activates a budget; house money is charged and a bank payment is matched (requirement 029)', async ({
    page,
    browser,
  }) => {
    // The accountant records the bank account (accounting settings), the manager does the rest.
    const accountant = await openActor(browser, USERS.accountantA);
    await login(page, USERS.managerA, '/');
    community = await createTestCommunity(page, 'Haushalt', { bankAccountBy: accountant.page });
    await accountant.close();
    const created = community;

    await page.goto(`/communities/${created.id}`);
    await expect(page.getByTestId('community-title')).toHaveText(created.name, { timeout: 30_000 });
    await page.getByTestId('budget-year').fill(String(year));
    await page.getByTestId('budget-add').click();
    // The new budget opens on a page of its own.
    await expect(page.getByRole('heading', { name: `Budget ${year}` })).toBeVisible({
      timeout: 30_000,
    });
    await page.getByTestId('line-add').click();
    const line = page.getByTestId('line-0');
    await line.getByRole('combobox', { name: 'Kind' }).click();
    await page.getByRole('option', { name: 'Management fee' }).click();
    await line.getByLabel('Description').fill('Verwaltervergütung');
    await line.getByTestId('line-amount').fill('1200');
    const saved = page.waitForResponse((r) => r.url().endsWith('/lines'));
    await page.getByTestId('lines-save').click();
    expect((await saved).status()).toBe(200);
    await expect(page.getByTestId('monthly-W1')).toHaveText('€33.40');
    await expect(page.getByTestId('monthly-W2')).toHaveText('€33.30');
    await expect(page.getByTestId('monthly-W3')).toHaveText('€33.30');
    await expect(page.getByTestId('monthly-total')).toHaveText('€100.00');

    // From January (the proposed month) with the resolution of today.
    await expect(page.getByTestId('activation-from')).toHaveValue(/./);
    await page.getByTestId('activation-resolution').fill(today());
    const activated = page.waitForResponse((r) => r.url().endsWith('/activation'));
    await page.getByTestId('activate').click();
    expect((await activated).status()).toBe(200);
    await expect(page.getByTestId('budget-status')).toContainText('Active');

    // The unit accounts carry the house money of every month from January that is due.
    const accounts = await unitAccounts(page, created.id);
    const first = accounts.find((a) => a.unitName === 'W1')!;
    const second = accounts.find((a) => a.unitName === 'W2')!;
    await page.goto(`/communities/${created.id}`);
    await openCommunityTab(page, 'Unit accounts');
    await page.getByRole('link', { name: first.reference }).click();
    await expect(page.getByTestId('unit-account-title')).toContainText(first.reference);
    const entries = page.getByTestId('unit-account-entries');
    const houseMoney = entries.getByRole('row').filter({ hasText: 'House money' });
    await expect(houseMoney).toHaveCount(months);
    for (const row of await houseMoney.all()) {
      await expect(row).toContainText('€33.40');
    }
    await page.goto(`/unit-accounts/${second.id}`);
    await expect(houseMoney).toHaveCount(months);
    for (const row of await houseMoney.all()) {
      await expect(row).toContainText('€33.30');
    }

    // A transfer with the account reference into the community's account is allocated automatically; the payments
    // of the community's property offer its account for the import.
    await page.goto(`/accounting?propertyId=${created.property.id}`);
    // The import dialog takes the bank accounts the page has loaded when it opens.
    await page.waitForLoadState('networkidle');
    const result = await importCamt(
      page,
      new RegExp(created.accountName!),
      [{ amount: '33.40', party: 'Eva Eigentümerin', purpose: `Hausgeld ${first.reference}` }],
      created.iban,
    );
    expect(result).toContain('1 transactions read: 1 allocated automatically, 0 to be checked');
    await page.goto(`/unit-accounts/${first.id}`);
    await expect(entries.getByRole('row').filter({ hasText: 'Payment' })).toContainText('€33.40');
  });

  test('manager prepares, downloads and finalizes the annual statement; settlements reach the unit accounts (requirement 030)', async ({
    page,
  }) => {
    test.skip(!community, 'needs the community of the test before');
    const created = community!;
    await login(page, USERS.managerA, '/');
    const costTypes = await callApiJson<{ id: number; code: string }[]>(
      page,
      'GET',
      '/api/v1/cost-types',
    );
    const insurance = costTypes.find((c) => c.code === 'BETRKV_13_INSURANCE')!;
    // No allocation rule on the property: a community splits the costs by co-ownership shares (decision 104).
    await callApiJson(page, 'POST', '/api/v1/bills', {
      propertyId: created.property.id,
      costTypeId: insurance.id,
      invoiceNumber: `E2E-WEG-${Date.now()}`,
      invoiceDate: today(),
      grossAmount: 1500,
      apportionableAmount: 1500,
      paidDate: today(),
      description: 'Gebäudeversicherung',
    });

    await page.goto(`/communities/${created.id}`);
    await openCommunityTab(page, 'Annual statements');
    await page.getByTestId('statement-year').fill(String(year));
    await page.getByTestId('statement-add').click();
    // The statement is calculated when it is created; that can take a moment.
    await expect(page.getByTestId('statement-title')).toHaveText(`Annual statement ${year}`, {
      timeout: 30_000,
    });
    await expect(page.getByTestId('statement-total')).toHaveText('€2,700.00');
    await expect(page.getByTestId('statement-expenses')).toContainText('€1,500.00');
    await expect(page.getByTestId('statement-errors')).toHaveCount(0);

    const download = page.waitForEvent('download');
    await page.getByTestId('statement-pdf').click();
    expect((await download).suggestedFilename()).toBe(`Jahresabrechnung-${year}.pdf`);

    await page.getByRole('tab', { name: 'Individual statements' }).click();
    const units = page.getByTestId('statement-units');
    // Insurance 501.00 / 499.50 / 499.50 plus the management fee 400.80 / 399.60 / 399.60.
    await expect(units.getByRole('row').filter({ hasText: 'W1' })).toContainText('€901.80');
    await expect(units.getByRole('row').filter({ hasText: 'W2' })).toContainText('€899.10');
    await expect(units.getByRole('row').filter({ hasText: 'W3' })).toContainText('€899.10');
    const settlements: Record<string, string> = {};
    for (const unit of ['W1', 'W2', 'W3']) {
      settlements[unit] = (
        (await page.getByTestId(`settlement-${unit}`).textContent()) ?? ''
      ).trim();
    }

    await page.getByTestId('finalize-resolution').fill(today());
    await page.getByTestId('finalize-reference').fill('TOP 1');
    // Due today, so the unit accounts (charges due up to today) show the settlement at once.
    await page.getByLabel('Settlements due on').fill(today());
    const finalized = page.waitForResponse(
      (r) => r.url().includes('/community-statements/') && r.request().method() === 'POST',
    );
    await page.getByTestId('finalize-submit').click();
    expect((await finalized).status()).toBe(200);
    await expect(page.getByTestId('statement-status')).toContainText('Final');

    // Each unit account holds its settlement with the amount of the statement.
    // Through the community page, as a user goes (no reload of the app per account).
    await page.getByRole('link', { name: created.name }).first().click();
    await expect(page.getByTestId('community-title')).toHaveText(created.name);
    for (const account of await unitAccounts(page, created.id)) {
      await openCommunityTab(page, 'Unit accounts');
      await page.getByRole('link', { name: account.reference }).click();
      await expect(page.getByTestId('unit-account-title')).toContainText(account.reference);
      const settlement = page
        .getByTestId('unit-account-entries')
        .getByRole('row')
        .filter({ hasText: 'Settlement' });
      await expect(settlement).toHaveCount(1);
      await expect(settlement).toContainText(settlements[account.unitName].replace('-', ''));
      await page.goBack();
      await expect(page.getByTestId('community-title')).toHaveText(created.name);
    }
  });
});

/**
 * Opens a tab of the community page. Its nine tabs do not fit the bar: after a tab on the right, the bar scrolls and
 * a tab on the left lies under the navigation, so the click is dispatched, as in support/tabs.ts.
 */
async function openCommunityTab(page: Page, name: string): Promise<void> {
  const tab = page.getByRole('tab', { name });
  await tab.dispatchEvent('click');
  await expect(tab).toHaveAttribute('aria-selected', 'true');
}
