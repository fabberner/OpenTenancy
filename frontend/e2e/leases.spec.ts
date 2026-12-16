import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { openTab } from './support/tabs';
import { moreAction } from './support/more';
import { archiveScenarioProperty, createScenarioProperty } from './support/scenario-data';

/** Requirement 006: leases with tenants, rent, deposit and occupancy. */
test.describe('leases', { tag: '@core' }, () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function chooseUnit(page: Page, property: string, unit: string) {
    // The select may not open while the dialog and the list behind it are still loading: try again.
    await expect(async () => {
      await byTestId(page, 'lease-property').click();
      await expect(page.getByRole('option', { name: property })).toBeVisible({ timeout: 2_000 });
    }).toPass();
    await page.getByRole('option', { name: property }).click();
    // The units load after the property is chosen.
    const option = page.getByRole('option', { name: new RegExp(`^${unit} `) });
    await expect(async () => {
      await byTestId(page, 'lease-units').click();
      await expect(option).toBeVisible({ timeout: 2_000 });
    }).toPass();
    await option.click();
    await page.keyboard.press('Escape');
  }

  test('manager creates and activates a lease, changes the rent and cannot lease the unit twice', async ({
    page,
  }) => {
    const tenant = uniqueName('Mieter');
    await login(page, USERS.managerA, '/contacts');

    await byTestId(page, 'contact-create').click();
    await byTestId(page, 'contact-last-name').fill(tenant);
    await byTestId(page, 'contact-save').click();
    await expect(byTestId(page, 'contact-title')).toHaveText(tenant);
    const contactUrl = page.url();
    let leaseUrl: string | undefined;

    try {
      await page.goto('/leases');
      await byTestId(page, 'lease-create').click();
      // Requirement 138: four steps.
      await chooseUnit(page, 'Wohnanlage Lindenhof', 'WE 03');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-start').fill('2030-01-01');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-tenant-search').fill(tenant);
      await page.getByRole('option', { name: tenant }).click();
      await byTestId(page, 'rent-component-amount-0').fill('700');
      await byTestId(page, 'rent-component-amount-1').fill('150');
      await byTestId(page, 'lease-deposit-type').click();
      await byTestId(page, 'lease-deposit-type-CASH').click();
      await byTestId(page, 'lease-deposit-amount').fill('2100');
      await byTestId(page, 'lease-persons').fill('1');
      await byTestId(page, 'lease-next').click();
      await expect(byTestId(page, 'lease-summary')).toContainText('850.00');
      await byTestId(page, 'lease-save').click();

      await expect(byTestId(page, 'lease-title')).toHaveText(tenant);
      leaseUrl = page.url();
      await expect(byTestId(page, 'lease-status')).toHaveText('Future');
      await expect(byTestId(page, 'lease-reference')).toHaveText(/^M-\d{6}$/);
      await expect(byTestId(page, 'deposit-amount-value')).toContainText('2,100.00');
      await expect(byTestId(page, 'warning-deposit')).toHaveCount(0);

      // Rent change one year later, prefilled with the current lines.
      await openTab(page, 'lease-tab-rent');
      await byTestId(page, 'term-add').click();
      await byTestId(page, 'term-valid-from').fill('2031-01-01');
      await byTestId(page, 'rent-component-amount-0').fill('730');
      await byTestId(page, 'term-save').click();
      const terms = byTestId(page, 'term-table').getByRole('row');
      await expect(terms).toHaveCount(3);
      await expect(terms.last()).toContainText('880.00');

      // The contact page lists the lease.
      await page.goto(contactUrl);
      await openTab(page, 'contact-tab-relations');
      await expect(byTestId(page, 'lease-section')).toContainText('Wohnanlage Lindenhof');

      // A second lease of the same unit in an overlapping period is rejected.
      await page.goto('/leases');
      await byTestId(page, 'lease-create').click();
      await chooseUnit(page, 'Wohnanlage Lindenhof', 'WE 03');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-start').fill('2030-06-01');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-tenant-search').fill(tenant);
      await page.getByRole('option', { name: tenant }).click();
      await byTestId(page, 'rent-component-amount-0').fill('700');
      await byTestId(page, 'rent-component-amount-1').fill('150');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-save').click();
      // The server refuses the unit: the assistant goes back to the step of the units.
      await expect(byTestId(page, 'lease-units-error')).toContainText('already leased');
      // The changed form asks before it is closed (requirement 138).
      await page.getByRole('button', { name: 'Cancel' }).click();
      await expect(page.getByText('Discard changes?')).toBeVisible();
      await byTestId(page, 'confirm-ok').click();
    } finally {
      if (leaseUrl) {
        await page.goto(leaseUrl);
        await (await moreAction(page, 'lease-delete')).click();
        await byTestId(page, 'confirm-ok').click();
        await expect(page).toHaveURL(/\/leases$/);
      }
      await page.goto(contactUrl);
      await (await moreAction(page, 'contact-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/contacts$/);
    }
  });

  test('manager enters the steps of a stepped rent with the lease (requirement 222)', async ({
    page,
  }) => {
    const tenant = uniqueName('Staffel');
    await login(page, USERS.managerA, '/contacts');
    await byTestId(page, 'contact-create').click();
    await byTestId(page, 'contact-last-name').fill(tenant);
    await byTestId(page, 'contact-save').click();
    await expect(byTestId(page, 'contact-title')).toHaveText(tenant);
    const contactUrl = page.url();
    let leaseUrl: string | undefined;

    try {
      await page.goto('/leases');
      await byTestId(page, 'lease-create').click();
      await chooseUnit(page, 'Wohnanlage Lindenhof', 'WE 03');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-start').fill('2040-01-01');
      await byTestId(page, 'lease-rent-type').click();
      await byTestId(page, 'lease-rent-type-STEPPED').click();
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-tenant-search').fill(tenant);
      await page.getByRole('option', { name: tenant }).click();
      await byTestId(page, 'rent-component-amount-0').fill('800');
      await byTestId(page, 'rent-component-amount-1').fill('150');
      await byTestId(page, 'rent-step-add').click();
      await byTestId(page, 'rent-step-date-0').fill('2041-01-01');
      await byTestId(page, 'rent-step-amount-0').fill('830');
      await byTestId(page, 'rent-step-add').click();
      await byTestId(page, 'rent-step-date-1').fill('2042-01-01');
      await byTestId(page, 'rent-step-amount-1').fill('860');
      await byTestId(page, 'lease-next').click();
      await expect(byTestId(page, 'lease-summary-steps')).toContainText('830.00');
      await expect(byTestId(page, 'lease-summary-steps')).toContainText('860.00');
      // A draft, so that it does not overlap other leases of the unit.
      await byTestId(page, 'lease-activate').click();
      await byTestId(page, 'lease-save').click();

      await expect(byTestId(page, 'lease-title')).toHaveText(tenant);
      leaseUrl = page.url();
      await openTab(page, 'lease-tab-rent');
      const terms = byTestId(page, 'term-table').getByRole('row');
      await expect(terms).toHaveCount(4);
      await expect(terms.filter({ hasText: 'Rent step' })).toHaveCount(2);
      await expect(terms.last()).toContainText('1,010.00');
    } finally {
      if (leaseUrl) {
        await page.goto(leaseUrl);
        await (await moreAction(page, 'lease-delete')).click();
        await byTestId(page, 'confirm-ok').click();
        await expect(page).toHaveURL(/\/leases$/);
      }
      await page.goto(contactUrl);
      await (await moreAction(page, 'contact-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/contacts$/);
    }
  });

  test('accountant sees the demo leases without actions', async ({ page }) => {
    await login(page, USERS.accountantA, '/leases');

    await byTestId(page, 'lease-search').fill('Schulz');
    const row = page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ });
    await expect(row).toContainText('TG 01, WE 01');
    await expect(row).toContainText('Active');
    await expect(byTestId(page, 'lease-create')).toHaveCount(0);

    // The list renders again after the search; click until the detail page opens.
    await expect(async () => {
      await row.click({ timeout: 2000 });
      await expect(page).toHaveURL(/\/leases\/\d+/, { timeout: 2000 });
    }).toPass({ timeout: 20_000 });
    await expect(byTestId(page, 'lease-title')).toBeVisible();
    await expect(byTestId(page, 'lease-edit')).toHaveCount(0);
    await openTab(page, 'lease-tab-parties');
    await expect(byTestId(page, 'party-table')).toContainText('Schulz, Mia');
    await expect(byTestId(page, 'party-add')).toHaveCount(0);
    await openTab(page, 'lease-tab-rent');
    await expect(byTestId(page, 'term-table').getByRole('row')).toHaveCount(3);

    await openTab(page, 'lease-tab-overview');
    await page.getByRole('link', { name: 'Wohnanlage Lindenhof' }).click();
    await openTab(page, 'property-tab-leases');
    await expect(byTestId(page, 'lease-section')).toContainText('Neumann, Lena');
  });
  test('manager activates a lease that started last month and sees its charges since the start (requirement 007)', async ({
    page,
  }) => {
    const tenant = uniqueName('Aktiv');
    await login(page, USERS.managerA, '/contacts');
    // A property of its own: the activation creates charges for good (requirement 225, L79).
    const property = await createScenarioProperty(page, uniqueName('Aktivierung'), [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    try {
      await byTestId(page, 'contact-create').click();
      await byTestId(page, 'contact-last-name').fill(tenant);
      await byTestId(page, 'contact-save').click();
      await expect(byTestId(page, 'contact-title')).toHaveText(tenant);

      // The first day of the previous month: after the accounting start of the demo organization.
      const now = new Date();
      const start = new Date(now.getFullYear(), now.getMonth() - 1, 1);
      const iso = `${start.getFullYear()}-${String(start.getMonth() + 1).padStart(2, '0')}-01`;

      await page.goto('/leases');
      await byTestId(page, 'lease-create').click();
      await chooseUnit(page, property.name, 'WE 01');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-start').fill(iso);
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-tenant-search').fill(tenant);
      await page.getByRole('option', { name: tenant }).click();
      await byTestId(page, 'rent-component-amount-0').fill('700');
      await byTestId(page, 'rent-component-amount-1').fill('150');
      await byTestId(page, 'lease-next').click();
      await byTestId(page, 'lease-activate').click();
      await expect(byTestId(page, 'lease-activate').locator('input')).not.toBeChecked();
      await byTestId(page, 'lease-save').click();
      await expect(byTestId(page, 'lease-title')).toHaveText(tenant);

      // Saved as a draft: no charges yet; the activation charges every month since the start.
      const activated = page.waitForResponse((r) => r.url().endsWith('/activate'));
      await byTestId(page, 'lease-activate-button').click();
      expect((await activated).ok()).toBe(true);
      await expect(byTestId(page, 'lease-activate-button')).toHaveCount(0);
      await openTab(page, 'lease-tab-account');
      const rows = byTestId(page, 'charge-table').locator('tbody tr.mat-mdc-row');
      await expect(rows).toHaveCount(4);
      await expect(rows.filter({ hasText: 'Base rent' })).toHaveCount(2);
      await expect(rows.filter({ hasText: 'Utility prepayment' })).toHaveCount(2);
      for (const row of await rows.filter({ hasText: 'Base rent' }).all()) {
        await expect(row).toContainText('€700.00');
      }
      for (const row of await rows.filter({ hasText: 'Utility prepayment' }).all()) {
        await expect(row).toContainText('€150.00');
      }
    } finally {
      await archiveScenarioProperty(page, property.id);
    }
  });
});
