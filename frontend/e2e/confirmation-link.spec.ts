import { APIRequestContext, Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { textPdf } from './support/text-pdf';

/**
 * Requirement 185: a completed handover protocol is sent for confirmation, the tenant confirms it by link with name
 * and signature, staff see the confirmed PDF; a document of Jonas Schulz's lease shows up in his portal.
 */
test.describe('Confirmation by link', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** The app's bearer token, taken from one of its API requests. */
  async function token(page: Page, path: string): Promise<string> {
    const request = page.waitForRequest(
      (r) => r.url().includes('/api/v1/') && !!r.headers()['authorization'],
    );
    await login(page, USERS.managerA, path);
    return (await request).headers()['authorization'];
  }

  async function post<T>(api: APIRequestContext, auth: string, url: string, data: object) {
    const response = await api.post(url, { data, headers: { authorization: auth } });
    expect(response.status(), url).toBeLessThan(300);
    return (await response.json()) as T;
  }

  /** A lease of its own with a completed move-in protocol (signed on paper, so no signatures needed). */
  async function leaseWithProtocol(page: Page, auth: string) {
    const api = page.request;
    const property = await post<{ id: number }>(api, auth, '/api/v1/properties', {
      name: `E2E-Bestätigung-${Date.now()}`,
      address: { street: 'Testweg', houseNumber: '2', zipCode: '10115', city: 'Berlin' },
    });
    const details = await (
      await api.get(`/api/v1/properties/${property.id}`, { headers: { authorization: auth } })
    ).json();
    const unit = await post<{ id: number }>(api, auth, `/api/v1/properties/${property.id}/units`, {
      type: 'APARTMENT',
      name: 'WE 01',
      buildingId: details.buildings[0].id,
      areaSqm: 50,
    });
    const tenant = await post<{ id: number }>(api, auth, '/api/v1/contacts', {
      kind: 'PERSON',
      salutation: 'MS',
      firstName: 'Erika',
      lastName: 'Bestätigung',
      email: 'erika.bestaetigung@example.com',
    });
    const lease = await post<{ id: number }>(api, auth, '/api/v1/leases', {
      propertyId: property.id,
      unitIds: [unit.id],
      usage: 'RESIDENTIAL',
      startDate: new Date().toISOString().slice(0, 10),
      rentType: 'STANDARD',
      parties: [{ contactId: tenant.id, role: 'TENANT' }],
      rentComponents: [{ type: 'BASE_RENT', amount: 400 }],
      activate: true,
    });
    const protocol = await post<{ id: number; version: number }>(
      api,
      auth,
      `/api/v1/leases/${lease.id}/handover-protocols`,
      { kind: 'MOVE_IN' },
    );
    await post(api, auth, `/api/v1/handover-protocols/${protocol.id}/completion`, {
      version: protocol.version,
      withoutSignatures: true,
    });
    return { lease: lease.id, protocol: protocol.id };
  }

  test('a handover protocol is confirmed by link and filed with its proof', async ({
    page,
    browser,
  }) => {
    const auth = await token(page, '/leases');
    const { lease, protocol } = await leaseWithProtocol(page, auth);
    await page.goto(`/leases/${lease}?tab=meters`);

    await byTestId(page, `handover-confirm-${protocol}`).click();
    await expect(byTestId(page, 'confirmation-kind')).toContainText('Handover protocol');
    await byTestId(page, 'confirmation-message').fill('Bitte bestätigen Sie das Protokoll.');
    const sent = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/confirmations') && r.request().method() === 'POST',
    );
    await byTestId(page, 'confirmation-send').click();
    const created = (await (await sent).json()) as {
      recipients: { id: number; link: string; emailed: boolean }[];
    };
    expect(created.recipients[0].emailed).toBe(true);
    await expect(page.getByText('Sent by email to 1 recipient(s).')).toBeVisible();

    // The tenant, without login, on a phone.
    const tenant = await browser.newPage({ viewport: { width: 390, height: 844 } });
    await tenant.goto(new URL(created.recipients[0].link).pathname);
    await expect(byTestId(tenant, 'public-confirmation-title')).toContainText('Handover protocol');
    await expect(byTestId(tenant, 'public-confirmation-note')).toHaveText(
      'Bitte bestätigen Sie das Protokoll.',
    );
    // The text is in the tenant's correspondence language (German in the demo organization).
    await expect(byTestId(tenant, 'public-confirmation-statement')).toContainText(
      /records the handover|Übergabe richtig wiedergibt/,
    );
    await expect(byTestId(tenant, 'public-confirmation-confirm')).toBeDisabled();
    await byTestId(tenant, 'public-confirmation-name').fill('Erika Bestätigung');
    await byTestId(tenant, 'public-confirmation-accept').locator('input').check();
    const canvas = byTestId(tenant, 'signature-canvas');
    await canvas.scrollIntoViewIfNeeded();
    const box = (await canvas.boundingBox())!;
    await tenant.mouse.move(box.x + 20, box.y + box.height / 2);
    await tenant.mouse.down();
    await tenant.mouse.move(box.x + box.width - 20, box.y + 15, { steps: 5 });
    await tenant.mouse.up();
    const confirmed = tenant.waitForResponse((r) => r.url().endsWith('/confirm'));
    await byTestId(tenant, 'public-confirmation-confirm').click();
    expect((await confirmed).status()).toBe(204);
    await expect(byTestId(tenant, 'public-confirmation-closed')).toContainText('you confirmed');
    await tenant.close();

    // Staff see the answer and the confirmed PDF among the documents.
    await page.goto(`/leases/${lease}?tab=documents`);
    const recipient = byTestId(page, `confirmation-recipient-${created.recipients[0].id}`);
    await expect(recipient).toContainText('Confirmed');
    await expect(recipient).toContainText('Erika Bestätigung');
    await expect(byTestId(page, `confirmation-result-${created.recipients[0].id}`)).toBeVisible();
    await expect(byTestId(page, 'document-section')).toContainText(/confirmed|bestätigt/);
  });

  test('the tenant finds the document in the portal', async ({ page, browser }) => {
    const auth = await token(page, '/leases');
    const leases = await (
      await page.request.get('/api/v1/leases?q=Schulz&size=20', {
        headers: { authorization: auth },
      })
    ).json();
    const jonasLease = (
      leases.items as { id: number; status: string; tenantNames?: string }[]
    ).find((l) => l.status === 'ACTIVE')!;
    const details = await (
      await page.request.get(`/api/v1/leases/${jonasLease.id}`, {
        headers: { authorization: auth },
      })
    ).json();
    const jonas = (details.parties as { contactId: number; contactName: string }[]).find((p) =>
      p.contactName.includes('Schulz'),
    )!;
    const title = `Hausordnung-Hinweis-${Date.now()}`;
    const upload = await page.request.post(`/api/v1/leases/${jonasLease.id}/documents`, {
      headers: { authorization: auth },
      multipart: {
        file: textPdf(`${title}.pdf`, ['Hinweis zur Hausordnung']),
        category: 'OTHER',
      },
    });
    expect(upload.status()).toBe(201);
    const document = (await upload.json()) as { id: number };
    await post(page.request, auth, '/api/v1/confirmations', {
      kind: 'DOCUMENT',
      documentId: document.id,
      leaseId: jonasLease.id,
      recipientContactIds: [jonas.contactId],
    });

    const portal = await browser.newPage();
    await login(portal, USERS.tenantA, '/portal/confirmations');
    const item = portal.getByTestId('portal-confirmations').getByText(title);
    await expect(item).toBeVisible();
    await portal
      .locator('li', { has: portal.getByText(title) })
      .getByTestId('portal-confirmation-open')
      .click();
    await expect(byTestId(portal, 'public-confirmation-title')).toContainText(title);
    await portal.close();
  });
});
