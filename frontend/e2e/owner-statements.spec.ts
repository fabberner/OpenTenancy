import { APIRequestContext, Page, expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { importCamt } from './support/camt';
import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 023: management fee, owner statement, finalizing and the letter. */
test.describe('owner statements', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** The app's bearer token, taken from one of its API requests. */
  async function token(page: Page, path: string): Promise<string> {
    const request = page.waitForRequest(
      (r) => r.url().includes('/api/v1/') && !!r.headers()['authorization'],
    );
    await login(page, USERS.adminA, path);
    return (await request).headers()['authorization'];
  }

  async function create(api: APIRequestContext, auth: string, url: string, data: object) {
    const response = await api.post(url, { data, headers: { authorization: auth } });
    expect(response.status(), url).toBe(201);
    return (await response.json()) as { id: number; buildings?: { id: number }[] };
  }

  /** A property of its own with one apartment, owned by one person. */
  async function ownedProperty(page: Page, auth: string, name: string): Promise<number> {
    const api = page.request;
    const property = await create(api, auth, '/api/v1/properties', {
      name,
      address: { street: 'Testweg', houseNumber: '2', zipCode: '10115', city: 'Berlin' },
    });
    const details = await (
      await api.get(`/api/v1/properties/${property.id}`, { headers: { authorization: auth } })
    ).json();
    await create(api, auth, `/api/v1/properties/${property.id}/units`, {
      type: 'APARTMENT',
      name: 'WE 01',
      buildingId: details.buildings[0].id,
      areaSqm: 60,
    });
    const owner = await create(api, auth, '/api/v1/contacts', {
      kind: 'PERSON',
      salutation: 'MS',
      firstName: 'Olga',
      lastName: 'Eigentümerin',
    });
    await create(api, auth, `/api/v1/properties/${property.id}/ownerships`, {
      ownerContactId: owner.id,
      shareNumerator: 1,
      shareDenominator: 1,
    });
    return property.id;
  }

  test('admin sets the fee, creates and finalizes a month and downloads the letter', async ({
    page,
  }) => {
    const name = `E2E-Eigentümer-${Date.now()}`;
    const auth = await token(page, '/properties');
    const property = await ownedProperty(page, auth, name);

    // Management fee 25.00 net from January 2027.
    await page.goto(`/properties/${property}?tab=owners`);
    const section = byTestId(page, 'owner-accounting');
    await section.scrollIntoViewIfNeeded();
    await byTestId(page, 'fee-amount').fill('25');
    await byTestId(page, 'fee-month').fill('2027-01');
    const saved = page.waitForResponse((r) => r.url().endsWith('/management-fees'));
    await byTestId(page, 'fee-save').click();
    expect((await saved).status()).toBe(200);
    await expect(byTestId(page, 'fees')).toContainText('€25.00');

    // January 2027: no income, fee 25.00 + VAT 4.75.
    await page.goto('/accounting/owner-statements');
    await byTestId(page, 'owner-statement-add').click();
    await byTestId(page, 'owner-statement-property').click();
    await page.getByRole('option', { name }).click();
    await byTestId(page, 'owner-statement-kind').click();
    await page.getByRole('option', { name: 'Month' }).click();
    await byTestId(page, 'owner-statement-start').fill('2027-01');
    await byTestId(page, 'owner-statement-save').click();

    await expect(byTestId(page, 'owner-statement-title')).toContainText(name);
    await expect(byTestId(page, 'owner-statement-status')).toHaveText('Draft');
    await expect(byTestId(page, 'share-closing-0')).toHaveText('-€29.75');
    await expect(byTestId(page, 'lines-FEE')).toContainText('Apartments (1)');

    await byTestId(page, 'owner-statement-finalize').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'owner-statement-status')).toHaveText('Final');

    const download = page.waitForEvent('download');
    await byTestId(page, 'share-letter-0').click();
    expect((await download).suggestedFilename()).toMatch(/^Eigentuemerabrechnung-\d+\.pdf$/);
  });
  test('accountant links an imported outgoing payment as payout to an owner (requirement 149)', async ({
    page,
  }) => {
    const run = Date.now();
    const recipient = `E2E Auszahlung ${run}`;
    const amount = `${300 + (run % 600)}.${String(run % 100).padStart(2, '0')}`;
    await login(page, USERS.accountantA, '/accounting');
    // The property of the demo owner statements; requests run in the page (relative paths reach the app).
    const properties = await callApiJson<{ items: { id: number; name: string }[] }>(
      page,
      'GET',
      '/api/v1/properties?q=Lindenhof',
    );
    const lindenhof = properties.items.find((p) => p.name === 'Wohnanlage Lindenhof')!;
    await importCamt(page, /Mietkonto Musterbank/, [
      { amount, direction: 'DBIT', party: recipient, purpose: 'Auszahlung Überschuss' },
    ]);
    const candidates = await callApiJson<{ paymentId: number; counterpartyName?: string }[]>(
      page,
      'GET',
      `/api/v1/properties/${lindenhof.id}/owner-payout-candidates`,
    );
    const paymentId = candidates.find((c) => c.counterpartyName === recipient)!.paymentId;

    let linked = false;
    try {
      await page.goto(`/properties/${lindenhof.id}`);
      await openTab(page, 'property-tab-owners');
      // The section loads its candidates after the tab opens: open the select once they are there.
      const candidate = page.getByRole('option', { name: new RegExp(recipient) });
      await expect(async () => {
        await byTestId(page, 'payout-payment').click();
        await expect(candidate).toBeVisible({ timeout: 2_000 });
      }).toPass();
      await candidate.click();
      await byTestId(page, 'payout-owner').click();
      const owner = page.getByRole('option').first();
      const ownerName = (await owner.innerText()).trim();
      await owner.click();
      const created = page.waitForResponse(
        (r) => r.url().endsWith('/owner-payouts') && r.request().method() === 'POST',
      );
      await byTestId(page, 'payout-link').click();
      expect((await created).status()).toBe(201);
      linked = true;

      const payout = byTestId(page, 'payouts').getByRole('row', {
        name: new RegExp(amount.replace('.', '\\.')),
      });
      await expect(payout).toContainText(ownerName);

      // Clean-up through the page: unlink, so the payment is an open outgoing payment again.
      await payout.getByRole('button', { name: 'Unlink payout' }).click();
      const unlinked = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'confirm-ok').click();
      expect((await unlinked).status()).toBe(204);
      linked = false;
      await expect(payout).toHaveCount(0);
    } finally {
      if (linked) {
        const payouts = await callApiJson<{ id: number; paymentId: number }[]>(
          page,
          'GET',
          `/api/v1/properties/${lindenhof.id}/owner-payouts`,
        );
        const own = payouts.find((p) => p.paymentId === paymentId);
        if (own) {
          await callApi(page, 'DELETE', `/api/v1/owner-payouts/${own.id}`);
        }
      }
      // Imported payments cannot be deleted: "not rent-related" takes it out of the open payments.
      const payments = await callApiJson<{ items: { id: number; version: number }[] }>(
        page,
        'GET',
        `/api/v1/payments?q=${encodeURIComponent(recipient)}`,
      );
      const payment = payments.items.find((p) => p.id === paymentId);
      if (payment) {
        await callApi(page, 'POST', `/api/v1/payments/${paymentId}/ignore`, {
          version: payment.version,
        });
      }
    }
  });
});
