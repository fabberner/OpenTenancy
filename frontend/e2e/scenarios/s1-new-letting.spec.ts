import { Page, expect, test } from '@playwright/test';

import { Actor, openActor, registerPortalUser } from '../support/actors';
import { callApi } from '../support/api';
import { deleteKeycloakUsers } from '../support/keycloak-admin';
import { USERS } from '../support/login';
import { uniqueName } from '../support/names';
import {
  ScenarioProperty,
  accessCode,
  archiveScenarioProperty,
  createScenarioProperty,
  currentMonth,
  endPortalAccess,
} from '../support/scenario-data';
import {
  createLeaseInUi,
  createPersonInUi,
  recordCashPaymentInUi,
  rentDueOnTheFirst,
} from '../support/scenario-steps';
import { openTab } from '../support/tabs';

/**
 * Scenario S1 (requirement 162) – a new letting from the lease to the first rent payment: the manager lets a unit
 * and writes the access letter, the new tenant registers and sees the rent due, the accountant records the
 * payment, the tenant sees the account settled; the reader only reads, organization B sees nothing.
 *
 * Hand-calculated: cold rent 750.00 + advance payment 150.00 = 900.00 due on the 1st of the current
 * month (agreed in the lease); a payment of 900.00 settles it, balance 0.00.
 */
test.describe('S1 new letting', { tag: '@scenario' }, () => {
  test.describe.configure({ mode: 'serial' });

  const stamp = Date.now();
  const propertyName = `E2E-Szenario 1 ${stamp}`;
  const tenantName = { firstName: 'Lena', lastName: uniqueName('Szenario') };
  const tenantUser = `e2e-s1-${stamp}`;
  const month = currentMonth();

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  let manager: Actor;
  let property: ScenarioProperty | undefined;
  let contactId: string | undefined;
  const others: Actor[] = [];

  test.afterAll(async () => {
    // Clean-up as far as the application allows (requirement 162): the portal access ends, the Keycloak user is
    // deleted and the property archived; the lease keeps its charges and payment, as in real operation.
    if (manager) {
      if (contactId) {
        await endPortalAccess(manager.page, [contactId]);
      }
      if (property) {
        await archiveScenarioProperty(manager.page, property.id);
      }
    }
    await deleteKeycloakUsers([tenantUser]);
    for (const actor of [...others, manager]) {
      await actor?.close();
    }
  });

  test('from the lease to the first rent payment', async ({ browser }) => {
    manager = await openActor(browser, USERS.managerA, '/contacts');
    property = await createScenarioProperty(manager.page, propertyName, [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    let leaseUrl = '';
    let tenant: Actor;

    await test.step('manager creates the tenant and a lease of WE 01', async () => {
      const page = manager.page;
      contactId = await createPersonInUi(page, tenantName);
      // A fixed term within the month (status "Ending"): no further charges after the scenario.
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
      await expect(byTestId(page, 'lease-status')).toHaveText('Ending');
      await openTab(page, 'lease-tab-account');
      await expect(byTestId(page, 'account-balance-value')).toContainText('900.00');
    });

    await test.step('manager writes the access letter; it is filed with the tenant', async () => {
      const page = manager.page;
      await page.goto(`/contacts/${contactId}`);
      await openTab(page, 'contact-tab-portal');
      const download = page.waitForEvent('download');
      await byTestId(page, 'portal-code').click();
      expect((await download).suggestedFilename()).toMatch(/\.pdf$/);
      await expect(byTestId(page, 'portal-letter-written')).toBeVisible();
    });

    await test.step('the new tenant registers and sees the lease and 900.00 open', async () => {
      // The code stands only in the printed letter; the scenario takes a new one through the API.
      const code = await accessCode(manager.page, contactId!);
      tenant = await registerPortalUser(
        browser,
        { username: tenantUser, ...tenantName },
        code,
        'Demo Property Management A',
      );
      others.push(tenant);
      await expect(byTestId(tenant.page, 'portal-lease')).toContainText(propertyName);
      await expect(byTestId(tenant.page, 'portal-balance')).toHaveText('€900.00 open');
      await expect(byTestId(tenant.page, 'nav-properties')).toHaveCount(0);
    });

    await test.step('the accountant records the payment of 900.00', async () => {
      const accountant = await openActor(browser, USERS.accountantA, leaseUrl);
      others.push(accountant);
      const page = accountant.page;
      await recordCashPaymentInUi(page, leaseUrl, '900.00', `Miete ${tenantName.lastName}`);
      await expect(
        byTestId(page, 'lease-payment-table').getByRole('row', { name: /Miete/ }),
      ).toContainText('€900.00');
      await expect(byTestId(page, 'account-balance-value')).toContainText('0.00');
    });

    await test.step('the tenant sees the payment; the account is settled', async () => {
      const page = tenant.page;
      // The open portal shows the payment after a reload, without a new login.
      await page.reload();
      await expect(byTestId(page, 'portal-balance')).toHaveText('settled');
      await byTestId(page, 'portal-account-link').click();
      await expect(byTestId(page, 'portal-account-balance')).toContainText('0.00');
      await expect(
        byTestId(page, 'portal-account-row').filter({ hasText: '900.00' }),
      ).not.toHaveCount(0);
    });

    await test.step('the reader sees lease and payment without actions', async () => {
      const reader = await openActor(browser, USERS.readerA, leaseUrl);
      others.push(reader);
      const page = reader.page;
      await expect(byTestId(page, 'lease-status')).toHaveText('Ending');
      await expect(byTestId(page, 'lease-edit')).toHaveCount(0);
      await openTab(page, 'lease-tab-account');
      await expect(byTestId(page, 'lease-payment-table')).toContainText('€900.00');
      await expect(byTestId(page, 'payment-add')).toHaveCount(0);
    });

    await test.step('organization B finds nothing of it', async () => {
      const adminB = await openActor(browser, USERS.adminB, '/properties');
      others.push(adminB);
      const page = adminB.page;
      // The list starts as tiles (decision 540); the table shows every property as a row.
      await byTestId(page, 'property-view-list').click();
      await expect(byTestId(page, 'property-table')).toContainText('Einfamilienhaus Birkenweg');
      await expect(byTestId(page, 'property-table')).not.toContainText(propertyName);
      expect(await callApi(page, 'GET', `/api/v1/properties/${property!.id}`)).toBe(404);
      expect(await callApi(page, 'GET', `/api/v1/contacts/${contactId}`)).toBe(404);
    });
  });
});
