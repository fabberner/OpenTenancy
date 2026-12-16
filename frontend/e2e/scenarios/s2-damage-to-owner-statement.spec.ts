import { Page, expect, test } from '@playwright/test';

import { Actor, openActor, registerPortalUser } from '../support/actors';
import { callApi, callApiJson } from '../support/api';
import { deleteKeycloakUsers } from '../support/keycloak-admin';
import { USERS } from '../support/login';
import { uniqueName } from '../support/names';
import {
  ScenarioProperty,
  accessCode,
  archiveScenarioProperty,
  createPerson,
  createScenarioProperty,
  currentMonth,
  endPortalAccess,
  ownWholeProperty,
} from '../support/scenario-data';
import {
  createLeaseInUi,
  createPersonInUi,
  recordCashPaymentInUi,
  today,
} from '../support/scenario-steps';
import { portalNav } from '../support/portal-nav';

/**
 * Scenario S2 (requirement 162) – from a damage report to the owner statement: the tenant reports damage in the
 * portal, the manager is notified and orders a contractor, the tenant sees the progress, the accountant records the
 * contractor's bill on the ticket and the owner statement of the month, the owner sees it in the portal.
 *
 * Hand-calculated owner statement of the current month (cash basis, requirement 023), owner with 1/1:
 *   income    rent received 750.00 + 150.00                       =  900.00
 *   expenses  contractor bill, paid this month                    = −476.00
 *   fee       one apartment 25.00 net + 19 % VAT 4.75             =  −29.75
 *   closing balance (opening 0.00)        900.00 − 476.00 − 29.75 =  394.25
 */
test.describe('S2 damage to owner statement', { tag: '@scenario' }, () => {
  test.describe.configure({ mode: 'serial' });

  const stamp = Date.now();
  const propertyName = `E2E-Szenario 2 ${stamp}`;
  const tenantName = { firstName: 'Tom', lastName: uniqueName('Mieter') };
  const ownerName = { firstName: 'Olga', lastName: uniqueName('Eigentuemerin') };
  const tenantUser = `e2e-s2-tenant-${stamp}`;
  const ownerUser = `e2e-s2-owner-${stamp}`;
  const damage = `E2E-Szenario Wasserhahn ${stamp}`;
  const invoiceNumber = `E2E-S2-${stamp}`;
  const month = currentMonth();

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  let manager: Actor;
  let accountant: Actor | undefined;
  let billId: number | undefined;
  let property: ScenarioProperty | undefined;
  const contacts: (string | number)[] = [];
  const others: Actor[] = [];

  test.afterAll(async () => {
    // Clean-up (requirement 162): portal access ends, Keycloak users are deleted, the property is archived; ticket,
    // bill and the final owner statement stay with it, as in real operation.
    // The repair bill is voided after the final owner statement: its cost type has no DATEV account in the demo
    // data, and the DATEV suite exports the current month.
    if (accountant && billId) {
      const { version } = await callApiJson<{ version: number }>(
        accountant.page,
        'GET',
        `/api/v1/bills/${billId}`,
      );
      await callApi(accountant.page, 'POST', `/api/v1/bills/${billId}/void`, { version });
    }
    if (manager) {
      await endPortalAccess(manager.page, contacts);
      if (property) {
        await archiveScenarioProperty(manager.page, property.id);
      }
    }
    await deleteKeycloakUsers([tenantUser, ownerUser]);
    for (const actor of [...others, manager]) {
      await actor?.close();
    }
  });

  test('from the damage report to the owner statement in the portal', async ({ browser }) => {
    manager = await openActor(browser, USERS.managerA, '/');
    property = await createScenarioProperty(manager.page, propertyName, [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    const ownerId = await createPerson(manager.page, ownerName);
    contacts.push(ownerId);
    await ownWholeProperty(manager.page, property.id, ownerId);
    let tenantId = '';
    let leaseUrl = '';
    let ticketUrl = '';
    let tenant: Actor;

    await test.step('manager lets WE 01 for the current month', async () => {
      tenantId = await createPersonInUi(manager.page, tenantName);
      contacts.push(tenantId);
      leaseUrl = await createLeaseInUi(manager.page, {
        property: propertyName,
        unit: 'WE 01',
        tenantLastName: tenantName.lastName,
        start: month.first,
        end: month.last,
        coldRent: '750',
        advance: '150',
        total: '900.00',
      });
    });

    await test.step('accountant sets the management fee and records the rent', async () => {
      accountant = await openActor(
        browser,
        USERS.accountantA,
        `/properties/${property!.id}?tab=owners`,
      );
      others.push(accountant!);
      const page = accountant!.page;
      await byTestId(page, 'owner-accounting').scrollIntoViewIfNeeded();
      await byTestId(page, 'fee-amount').fill('25');
      await byTestId(page, 'fee-month').fill(month.first.slice(0, 7));
      const saved = page.waitForResponse((r) => r.url().endsWith('/management-fees'));
      await byTestId(page, 'fee-save').click();
      expect((await saved).status()).toBe(200);
      await expect(byTestId(page, 'fees')).toContainText('€25.00');
      await recordCashPaymentInUi(page, leaseUrl, '900.00', `Miete ${tenantName.lastName}`);
    });

    let reference = '';
    await test.step('the new tenant reports damage in the portal', async () => {
      tenant = await registerPortalUser(
        browser,
        { username: tenantUser, ...tenantName },
        await accessCode(manager.page, tenantId),
        'Demo Property Management A',
      );
      others.push(tenant);
      const page = tenant.page;
      await portalNav(page, 'tickets');
      await byTestId(page, 'portal-report').click();
      await expect(page.getByRole('combobox', { name: 'Where?' })).not.toHaveText('');
      await byTestId(page, 'portal-report-title').fill(damage);
      await byTestId(page, 'portal-report-description').fill('Der Wasserhahn in der Küche tropft.');
      await byTestId(page, 'portal-report-submit').click();
      await expect(byTestId(page, 'portal-ticket-title')).toHaveText(damage);
      await expect(byTestId(page, 'portal-ticket-status')).toContainText('Received');
      reference = /T-\d{6}/.exec((await page.locator('p.meta').textContent()) ?? '')![0];
      ticketUrl = page.url();
    });

    await test.step('the manager is notified and orders a contractor', async () => {
      const page = manager.page;
      await page.goto('/');
      await byTestId(page, 'notification-bell').click();
      await page
        .locator('.ot-notification-panel [data-testid^="notification-"].item')
        .filter({ hasText: `New ticket ${reference}` })
        .click();
      await expect(byTestId(page, 'ticket-heading')).toContainText(damage);
      await expect(byTestId(page, 'ticket-source-portal')).toBeVisible();

      await byTestId(page, 'ticket-order').click();
      await byTestId(page, 'order-vendor').fill('Krüger');
      await page.getByRole('option', { name: 'Heizungsbau Krüger GmbH' }).click();
      await byTestId(page, 'order-cost-limit').fill('500');
      const ordered = page.waitForResponse((r) => r.url().endsWith('/order'));
      await byTestId(page, 'order-save').click();
      expect((await ordered).status()).toBe(200);
      await expect(byTestId(page, 'ticket-status')).toHaveText('In progress');

      await byTestId(page, 'ticket-comment').fill('Der Installateur kommt am Donnerstag.');
      await byTestId(page, 'ticket-comment-visible').click();
      await byTestId(page, 'ticket-comment-save').click();
      await expect(byTestId(page, 'ticket-event-visible')).toBeVisible();
    });

    await test.step('the tenant sees the progress and the reply', async () => {
      const page = tenant.page;
      await page.goto(ticketUrl);
      await expect(byTestId(page, 'portal-ticket-status')).toContainText('In progress');
      await expect(page.getByText('Der Installateur kommt am Donnerstag.')).toBeVisible();
    });

    await test.step('the accountant records the contractor bill on the ticket', async () => {
      const page = accountant!.page;
      await page.goto(manager.page.url());
      await byTestId(page, 'ticket-bill-add').click();
      // The vendor of the order and the property of the ticket are taken over.
      await expect(byTestId(page, 'bill-vendor')).toHaveValue(/Heizungsbau Krüger GmbH/);
      await byTestId(page, 'bill-cost-type').click();
      await byTestId(page, 'bill-cost-type-MAINTENANCE').click();
      await byTestId(page, 'bill-invoice-number').fill(invoiceNumber);
      await byTestId(page, 'bill-invoice-date').fill(today());
      await byTestId(page, 'bill-gross').fill('476');
      await page.getByLabel('Paid on').fill(today());
      const created = page.waitForResponse(
        (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
      );
      await byTestId(page, 'bill-save').click();
      const response = await created;
      expect(response.status()).toBe(201);
      billId = ((await response.json()) as { id: number }).id;
      await expect(byTestId(page, 'ticket-bills')).toContainText(invoiceNumber);
      await expect(byTestId(page, 'ticket-bill-total')).toContainText('€476.00');
    });

    await test.step('the manager completes the ticket', async () => {
      const page = manager.page;
      await page.reload();
      await byTestId(page, 'ticket-status-menu').click();
      await byTestId(page, 'ticket-status-DONE').click();
      await byTestId(page, 'ticket-status-note').fill('Wasserhahn getauscht');
      await byTestId(page, 'ticket-status-save').click();
      await expect(byTestId(page, 'ticket-status')).toHaveText('Done');
    });

    await test.step('the accountant creates and finalizes the owner statement', async () => {
      const page = accountant!.page;
      await page.goto('/accounting/owner-statements');
      await byTestId(page, 'owner-statement-add').click();
      await byTestId(page, 'owner-statement-property').click();
      await page.getByRole('option', { name: propertyName }).click();
      await byTestId(page, 'owner-statement-kind').click();
      await page.getByRole('option', { name: 'Month' }).click();
      await byTestId(page, 'owner-statement-start').fill(month.first.slice(0, 7));
      await byTestId(page, 'owner-statement-save').click();

      await expect(byTestId(page, 'owner-statement-status')).toHaveText('Draft');
      // Income by rent component.
      await expect(byTestId(page, 'lines-INCOME')).toContainText('Base rent');
      await expect(byTestId(page, 'lines-INCOME')).toContainText('€750.00');
      await expect(byTestId(page, 'lines-INCOME')).toContainText('€150.00');
      await expect(byTestId(page, 'lines-EXPENSE')).toContainText(invoiceNumber);
      await expect(byTestId(page, 'lines-EXPENSE')).toContainText('476.00');
      await expect(byTestId(page, 'share-closing-0')).toHaveText('€394.25');
      await byTestId(page, 'owner-statement-finalize').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'owner-statement-status')).toHaveText('Final');
    });

    await test.step('the new owner sees the final statement in the portal', async () => {
      const owner = await registerPortalUser(
        browser,
        { username: ownerUser, ...ownerName },
        await accessCode(manager.page, ownerId),
        'Demo Property Management A',
      );
      others.push(owner);
      const page = owner.page;
      await page.goto('/portal/ownership');
      const statements = byTestId(page, 'portal-owner-statements');
      await expect(statements).toContainText(propertyName);
      await expect(statements).toContainText('394.25');
    });
  });
});
