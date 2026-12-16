import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { noTourState } from './support/no-tour';
import { withdrawOpenRequests } from './support/portal-requests';

/**
 * Requirement 061: tenant.a asks for the landlord confirmation in the portal; the management approves; the
 * confirmation is archived and shared, so the tenant finds it under "Documents". Requirement 220: the review of a
 * co-resident shows the persons afterwards; the review of a sublease shows the lease facts, and after the approval
 * "Add subletting surcharge" opens the rent change with the component.
 */
test.describe('request types', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a landlord confirmation is requested, approved and shared', async ({
    page,
    browser,
    baseURL,
  }) => {
    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/requests');
    await withdrawOpenRequests(tenant, 'Landlord confirmation');
    await tenant.goto('/portal/requests/new');
    await byTestId(tenant, 'portal-request-type-LANDLORD_CONFIRMATION').locator('input').check();
    const person = byTestId(tenant, 'request-confirmation-person-0');
    const name = ((await person.textContent()) ?? '').trim();
    await person.locator('input').check();
    await byTestId(tenant, 'portal-request-submit').click();
    await tenant.waitForURL(/\/portal\/requests\/\d+/);
    await expect(byTestId(tenant, 'request-details')).toContainText(name);
    // The request of this test, not the first of the list: other tests and earlier runs leave requests behind.
    const requestId = /\/portal\/requests\/(\d+)/.exec(tenant.url())![1];

    await login(page, USERS.managerA, `/requests/${requestId}`);
    await expect(byTestId(page, 'request-details')).toContainText(name);
    // Opening puts the request in review (new version): approve only after that, or the decision conflicts.
    await expect(byTestId(page, 'request-status')).toContainText('In review');
    await byTestId(page, 'request-approve').click();
    // Requirement 151: the follow-up dialog; approved without tasks.
    await byTestId(page, 'follow-up-approve').click();
    await expect(byTestId(page, 'request-status')).toContainText('Approved');

    await tenant.goto('/portal/documents');
    await expect(
      tenant.getByText(/Landlord confirmation|Wohnungsgeberbestätigung/).first(),
    ).toBeVisible();
    await tenant.context().close();
  });

  test('the co-resident review shows the persons afterwards (requirement 220)', async ({
    page,
    browser,
    baseURL,
  }) => {
    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/requests');
    await withdrawOpenRequests(tenant, 'Co-resident');
    await tenant.goto('/portal/requests/new');
    await byTestId(tenant, 'portal-request-type-CO_RESIDENT').locator('input').check();
    await byTestId(tenant, 'request-co-first-name').fill('Lea');
    await byTestId(tenant, 'request-co-last-name').fill('Berg');
    await byTestId(tenant, 'request-co-relationship').click();
    await tenant.getByRole('option', { name: 'Partner', exact: true }).click();
    await byTestId(tenant, 'portal-request-submit').click();
    await tenant.waitForURL(/\/portal\/requests\/\d+/);
    const requestId = /\/portal\/requests\/(\d+)/.exec(tenant.url())![1];

    await login(page, USERS.managerA, `/requests/${requestId}`);
    const now = byTestId(page, 'review-persons-now');
    await expect(now).toContainText(/\d+ persons? since/);
    const persons = Number(/(\d+) persons? since/.exec((await now.textContent()) ?? '')![1]);
    await expect(byTestId(page, 'review-persons-after')).toContainText(
      new RegExp(`From \\d{2}/\\d{2}/\\d{4}: ${persons + 1} persons`),
    );
    await expect(byTestId(page, 'review-co-residents')).toBeVisible();

    // Leaves nothing behind: the tenant withdraws the request again (reloaded: the review changed its version).
    await tenant.reload();
    await tenant.getByTestId('portal-request-withdraw').click();
    await expect(tenant.getByTestId('portal-request-withdraw')).toHaveCount(0);
    await tenant.context().close();
  });

  test('a sublease is reviewed with the lease facts and the surcharge is added afterwards (requirement 220)', async ({
    page,
    browser,
    baseURL,
  }) => {
    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/requests');
    await withdrawOpenRequests(tenant, 'Sublease permission');
    await tenant.goto('/portal/requests/new');
    await byTestId(tenant, 'portal-request-type-SUBLEASE').locator('input').check();
    await byTestId(tenant, 'request-sublease-persons').fill('Ana Lima');
    await byTestId(tenant, 'request-sublease-from').fill('01/09/2027');
    await byTestId(tenant, 'request-sublease-reason').fill('Semester abroad, one room is free');
    await byTestId(tenant, 'portal-request-submit').click();
    await tenant.waitForURL(/\/portal\/requests\/\d+/);
    const requestId = /\/portal\/requests\/(\d+)/.exec(tenant.url())![1];
    await tenant.context().close();

    await login(page, USERS.managerA, `/requests/${requestId}`);
    await expect(byTestId(page, 'review-rent')).toContainText('a month');
    await expect(byTestId(page, 'review-area')).toContainText('m²');
    await expect(byTestId(page, 'review-persons-now')).toBeVisible();
    await expect(byTestId(page, 'review-permissions')).toBeVisible();
    await byTestId(page, 'request-surcharge-note').fill(
      'Subletting surcharge of 50.00 € a month from 01/09/2027 (§ 553 (2) BGB)',
    );
    await expect(byTestId(page, 'request-status')).toContainText('In review');
    await byTestId(page, 'request-approve').click();
    await byTestId(page, 'follow-up-approve').click();
    await expect(byTestId(page, 'request-status')).toContainText('Approved');
    await expect(page.locator('ot-request-review-facts')).toHaveCount(0);

    await byTestId(page, 'request-sublease-surcharge').click();
    const dialog = page.locator('ot-rent-term-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog.locator('[data-testid^="rent-component-type-"]').last()).toContainText(
      'Subletting surcharge',
    );
    await expect(byTestId(page, 'term-valid-from')).toHaveValue('01/09/2027');
    // Nothing is stored until the user saves.
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
  });
});
