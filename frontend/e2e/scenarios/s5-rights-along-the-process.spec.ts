import { Page, expect, test } from '@playwright/test';

import { Actor, openActor } from '../support/actors';
import { callApi } from '../support/api';
import { USERS } from '../support/login';
import { uniqueName } from '../support/names';
import {
  ScenarioProperty,
  archiveScenarioProperty,
  createScenarioProperty,
  currentMonth,
} from '../support/scenario-data';
import {
  createLeaseInUi,
  createPersonInUi,
  recordCashPaymentInUi,
  rentDueOnTheFirst,
} from '../support/scenario-steps';
import { openTab } from '../support/tabs';

/**
 * Scenario S5 (requirement 162) – the rights along one process, the lease of S1 (matrix in RolePermissions,
 * ADR-016): the clerk prepares lease and access letter but books nothing, the accountant books but does not change
 * master data, the reader only reads, the administrator sees who changed what, organization B sees nothing.
 */
test.describe('S5 rights along the process', { tag: '@scenario' }, () => {
  test.describe.configure({ mode: 'serial' });

  const stamp = Date.now();
  const propertyName = `E2E-Szenario 5 ${stamp}`;
  const tenantName = { firstName: 'Rita', lastName: uniqueName('Rechte') };
  const month = currentMonth();

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  let clerk: Actor;
  let property: ScenarioProperty | undefined;
  const others: Actor[] = [];

  test.afterAll(async () => {
    // Clean-up (requirement 162): the property is archived; lease, letter and payment stay with it.
    if (clerk && property) {
      await archiveScenarioProperty(clerk.page, property.id);
    }
    for (const actor of [...others, clerk]) {
      await actor?.close();
    }
  });

  test('each role does exactly its part of a letting', async ({ browser }) => {
    clerk = await openActor(browser, USERS.clerkA, '/');
    property = await createScenarioProperty(clerk.page, propertyName, [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    let contactId = '';
    let leaseUrl = '';

    await test.step('the clerk prepares tenant, lease and access letter, but books nothing', async () => {
      const page = clerk.page;
      contactId = await createPersonInUi(page, tenantName);
      leaseUrl = await createLeaseInUi(page, {
        property: propertyName,
        unit: 'WE 01',
        tenantLastName: tenantName.lastName,
        start: month.first,
        end: month.last,
        coldRent: '750',
        advance: '150',
        total: '900.00',
      });
      await rentDueOnTheFirst(page, leaseUrl);
      await expect(byTestId(page, 'lease-edit')).toBeVisible();
      await openTab(page, 'lease-tab-account');
      await expect(byTestId(page, 'account-balance-value')).toContainText('900.00');
      await expect(byTestId(page, 'payment-add')).toHaveCount(0);

      await page.goto(`/contacts/${contactId}`);
      await openTab(page, 'contact-tab-portal');
      const download = page.waitForEvent('download');
      await byTestId(page, 'portal-code').click();
      expect((await download).suggestedFilename()).toMatch(/\.pdf$/);
      await expect(byTestId(page, 'portal-letter-written')).toBeVisible();
    });

    await test.step('the accountant books the rent, but does not change master data', async () => {
      const accountant = await openActor(browser, USERS.accountantA, leaseUrl);
      others.push(accountant);
      const page = accountant.page;
      await expect(byTestId(page, 'lease-title')).toBeVisible();
      await expect(byTestId(page, 'lease-edit')).toHaveCount(0);
      await recordCashPaymentInUi(page, leaseUrl, '900.00', `Miete ${tenantName.lastName}`);
      await expect(byTestId(page, 'account-balance-value')).toContainText('0.00');
      // The API refuses a change of master data as well.
      expect(
        await callApi(page, 'POST', '/api/v1/contacts', { kind: 'PERSON', lastName: 'Fremd' }),
      ).toBe(403);
    });

    await test.step('the reader sees everything without actions', async () => {
      const reader = await openActor(browser, USERS.readerA, leaseUrl);
      others.push(reader);
      const page = reader.page;
      await expect(byTestId(page, 'lease-title')).toBeVisible();
      await expect(byTestId(page, 'lease-edit')).toHaveCount(0);
      await openTab(page, 'lease-tab-account');
      await expect(byTestId(page, 'lease-payment-table')).toContainText('€900.00');
      await expect(byTestId(page, 'payment-add')).toHaveCount(0);
      expect(
        await callApi(page, 'POST', `/api/v1/contacts/${contactId}/portal/access-code`, {}),
      ).toBe(403);
    });

    await test.step('the administrator sees who changed the lease', async () => {
      const admin = await openActor(browser, USERS.adminA, leaseUrl);
      others.push(admin);
      const page = admin.page;
      await byTestId(page, 'history-open').click();
      const history = byTestId(page, 'history');
      await expect(history).toContainText('created');
      await expect(history).toContainText('Clara Clerk');
      await byTestId(page, 'history-close').click();
    });

    await test.step('organization B sees none of it', async () => {
      const adminB = await openActor(browser, USERS.adminB, '/leases');
      others.push(adminB);
      const page = adminB.page;
      await expect(byTestId(page, 'lease-create')).toBeVisible();
      await expect(page.getByText(tenantName.lastName)).toHaveCount(0);
      const leaseId = /\/leases\/(\d+)/.exec(leaseUrl)![1];
      expect(await callApi(page, 'GET', `/api/v1/leases/${leaseId}`)).toBe(404);
      expect(await callApi(page, 'GET', `/api/v1/contacts/${contactId}`)).toBe(404);
      expect(await callApi(page, 'GET', `/api/v1/properties/${property!.id}`)).toBe(404);
    });
  });
});
