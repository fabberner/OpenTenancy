import { Page, expect, test } from '@playwright/test';

import { Actor, openActor, registerPortalUser } from '../support/actors';
import { deleteKeycloakUsers } from '../support/keycloak-admin';
import { USERS } from '../support/login';
import { uniqueName } from '../support/names';
import {
  ScenarioProperty,
  accessCode,
  archiveScenarioProperty,
  createScenarioProperty,
  endPortalAccess,
  previousTwoMonths,
} from '../support/scenario-data';
import { createLeaseInUi, createPersonInUi, today } from '../support/scenario-steps';
import { portalNav } from '../support/portal-nav';

/**
 * Scenario S3 (requirement 162) – a utility statement up to the tenant's question: the accountant records the
 * property tax, runs the statement assistant, finalizes and sends; the tenant sees the statement and the additional
 * payment in the portal and asks a question, the manager answers, the reader sees the deadline.
 *
 * The period is the two full months before the current one (the demo organization's accounting starts on
 * 2026-10-01, so prepayment charges of an earlier year do not exist). Hand-calculated (requirement 015):
 *   property tax 250.00 for the period, by area of 60 m² and 40 m²:
 *   WE 01: 250.00 × 60 / 100 = 150.00 − prepayments 2 × 50.00 = 100.00 → additional payment  50.00
 *   WE 02: 250.00 × 40 / 100 = 100.00 − prepayments 2 × 50.00 = 100.00 → balance              0.00
 */
test.describe('S3 utility statement', { tag: '@scenario' }, () => {
  test.describe.configure({ mode: 'serial' });

  const stamp = Date.now();
  const propertyName = `E2E-Szenario 3 ${stamp}`;
  const tenants = [
    { firstName: 'Ida', lastName: uniqueName('Erste') },
    { firstName: 'Ben', lastName: uniqueName('Zweiter') },
  ];
  const tenantUser = `e2e-s3-${stamp}`;
  const invoiceNumber = `E2E-S3-${stamp}`;
  const question = `Wie wird die Grundsteuer verteilt? ${stamp}`;
  const period = previousTwoMonths();

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  let manager: Actor;
  let property: ScenarioProperty | undefined;
  const contacts: string[] = [];
  const others: Actor[] = [];

  test.afterAll(async () => {
    // Clean-up (requirement 162): portal access ends, the Keycloak user is deleted, the property is archived; the
    // final run and the sent statements stay with it, as in real operation.
    if (manager) {
      await endPortalAccess(manager.page, contacts);
      if (property) {
        await archiveScenarioProperty(manager.page, property.id);
      }
    }
    await deleteKeycloakUsers([tenantUser]);
    for (const actor of [...others, manager]) {
      await actor?.close();
    }
  });

  test('from the property tax bill to the answer on the tenant question', async ({ browser }) => {
    manager = await openActor(browser, USERS.managerA, '/');
    property = await createScenarioProperty(manager.page, propertyName, [
      { name: 'WE 01', areaSqm: 60 },
      { name: 'WE 02', areaSqm: 40 },
    ]);
    let accountant: Actor;
    let tenant: Actor;

    await test.step('manager lets both units for the period with 50.00 prepayment', async () => {
      for (const [index, unit] of ['WE 01', 'WE 02'].entries()) {
        contacts.push(await createPersonInUi(manager.page, tenants[index]));
        await createLeaseInUi(manager.page, {
          property: propertyName,
          unit,
          tenantLastName: tenants[index].lastName,
          start: period.first,
          end: period.last,
          coldRent: '500',
          advance: '50',
          total: '550.00',
        });
      }
    });

    await test.step('the accountant records the property tax of the period', async () => {
      accountant = await openActor(browser, USERS.accountantA, '/accounting/bills');
      others.push(accountant);
      const page = accountant.page;
      await byTestId(page, 'bill-add').click();
      await byTestId(page, 'bill-property').click();
      await page.getByRole('option', { name: propertyName }).click();
      await byTestId(page, 'bill-vendor').fill('Bezirkskasse');
      await page
        .getByRole('option', { name: /Bezirkskasse/ })
        .first()
        .click();
      await byTestId(page, 'bill-cost-type').click();
      await byTestId(page, 'bill-cost-type-BETRKV_01_PUBLIC_CHARGES').click();
      await byTestId(page, 'bill-invoice-number').fill(invoiceNumber);
      await byTestId(page, 'bill-invoice-date').fill(period.first);
      await byTestId(page, 'bill-service-from').fill(period.first);
      await byTestId(page, 'bill-service-to').fill(period.last);
      await byTestId(page, 'bill-gross').fill('250');
      await page.getByLabel('Paid on').fill(period.first);
      const created = page.waitForResponse(
        (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
      );
      await byTestId(page, 'bill-save').click();
      expect((await created).status()).toBe(201);
    });

    await test.step('the accountant runs the statement and finalizes it', async () => {
      const page = accountant.page;
      await page.goto('/accounting/statements');
      await byTestId(page, 'run-add').click();
      await byTestId(page, 'run-property').click();
      await page.getByRole('option', { name: propertyName }).click();
      await byTestId(page, 'run-from').fill(period.first);
      await byTestId(page, 'run-to').fill(period.last);
      await byTestId(page, 'run-save').click();
      await expect(byTestId(page, 'run-title')).toContainText(propertyName);

      // Step 2: completeness; what a scenario property lacks (meters, heating) is accepted with a note.
      await expect(byTestId(page, 'flow-step-2')).toHaveAttribute('aria-current', 'step');
      const accept = page.getByTestId('finding-accept');
      for (let left = await accept.count(); left > 0; left--) {
        await accept.first().click();
        await byTestId(page, 'check-note').fill('E2E-Szenario: not needed');
        const accepted = page.waitForResponse((r) => r.url().includes('/checks/'));
        await byTestId(page, 'check-note-save').click();
        expect((await accepted).status()).toBe(200);
        await expect(accept).toHaveCount(left - 1);
      }
      await byTestId(page, 'flow-next').click();
      await expect(byTestId(page, 'run-costs')).toContainText('Grundsteuer und öffentliche Lasten');
      await expect(byTestId(page, 'run-costs')).toContainText('€250.00');

      await byTestId(page, 'flow-step-4').click();
      const calculated = page.waitForResponse((r) => r.url().endsWith('/calculation'));
      await byTestId(page, 'run-calculate').click();
      expect((await calculated).status()).toBe(200);

      await byTestId(page, 'flow-step-5').click();
      const statements = byTestId(page, 'run-statements');
      await expect(
        statements.getByRole('row', { name: new RegExp(tenants[0].lastName) }),
      ).toContainText('€50.00');
      await expect(
        statements.getByRole('row', { name: new RegExp(tenants[1].lastName) }),
      ).toContainText('€0.00');
      await statements.getByRole('row', { name: new RegExp(tenants[0].lastName) }).click();
      await expect(byTestId(page, 'statement-lines')).toContainText('€150.00');
      await expect(byTestId(page, 'statement-summary')).toContainText('€100.00');
      await page.getByRole('button', { name: 'Close' }).click();

      await byTestId(page, 'flow-step-6').click();
      await byTestId(page, 'run-finalize').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'run-status')).toHaveText('Final');
    });

    await test.step('the accountant records the sending of the statement of WE 01', async () => {
      const page = accountant.page;
      const row = byTestId(page, 'run-statements').getByRole('row', {
        name: new RegExp(tenants[0].lastName),
      });
      await row.locator('[data-testid^="statement-actions-"]').click();
      await byTestId(page, 'statement-send').click();
      await byTestId(page, 'send-date').fill(today());
      const sent = page.waitForResponse((r) => r.url().endsWith('/sending'));
      await byTestId(page, 'send-save').click();
      expect((await sent).status()).toBe(200);
      await expect(row).toContainText('Sent');
    });

    await test.step('the tenant of WE 01 sees the statement and the additional payment', async () => {
      tenant = await registerPortalUser(
        browser,
        { username: tenantUser, ...tenants[0] },
        await accessCode(manager.page, contacts[0]),
        'Demo Property Management A',
      );
      others.push(tenant);
      const page = tenant.page;
      await portalNav(page, 'documents');
      await expect(
        byTestId(page, 'portal-document').filter({ hasText: /Nebenkostenabrechnung|statement/i }),
      ).not.toHaveCount(0);
      await page.goto('/portal');
      await byTestId(page, 'portal-account-link').click();
      await expect(
        byTestId(page, 'portal-account-row').filter({ hasText: '50.00' }),
      ).not.toHaveCount(0);
    });

    let requestUrl = '';
    await test.step('the tenant asks a question about the statement', async () => {
      const page = tenant.page;
      await page.goto('/portal/requests');
      await byTestId(page, 'portal-request-new').click();
      await byTestId(page, 'portal-request-type-OTHER').locator('input').check();
      await byTestId(page, 'portal-request-text').fill(question);
      await byTestId(page, 'portal-request-submit').click();
      await page.waitForURL(/\/portal\/requests\/\d+/);
      requestUrl = page.url();
    });

    await test.step('the manager answers and approves', async () => {
      const page = manager.page;
      const id = requestUrl.split('/').pop()!.split('?')[0];
      await page.goto('/requests');
      await byTestId(page, 'request-search').fill(tenants[0].lastName);
      await byTestId(page, `request-link-${id}`).click();
      await expect(byTestId(page, 'request-text')).toHaveText(question);
      await byTestId(page, 'request-answer-text').fill(
        'Nach Wohnfläche: 60 von 100 m², also 150,00 €.',
      );
      await byTestId(page, 'request-approve').click();
      // Requirement 151: approving offers follow-up tasks; none is chosen, so the request is approved.
      await byTestId(page, 'follow-up-approve').click();
      await expect(byTestId(page, 'request-status')).toContainText('Approved');
    });

    await test.step('the tenant sees the answer', async () => {
      const page = tenant.page;
      await page.goto(requestUrl);
      await expect(byTestId(page, 'portal-request-status')).toContainText('Approved');
      await expect(byTestId(page, 'portal-request-answer')).toContainText('60 von 100 m²');
    });

    await test.step('the reader sees the statements and the deadline without actions', async () => {
      const reader = await openActor(browser, USERS.readerA, '/accounting/statements');
      others.push(reader);
      const page = reader.page;
      await expect(byTestId(page, 'run-add')).toHaveCount(0);
      await expect(byTestId(page, 'runs')).toContainText(propertyName);
      await byTestId(page, 'to-deadlines').click();
      await expect(byTestId(page, 'deadlines')).toContainText(propertyName);
    });
  });
});
