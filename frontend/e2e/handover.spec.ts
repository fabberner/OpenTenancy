import { APIRequestContext, Locator, Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 020: a move-out protocol with a defect, a meter reading and signatures. */
test.describe('handover protocols', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** The app's bearer token, taken from one of its API requests. */
  async function token(page: Page, path: string): Promise<string> {
    const request = page.waitForRequest(
      (r) => r.url().includes('/api/v1/') && !!r.headers()['authorization'],
    );
    await login(page, USERS.managerA, path);
    return (await request).headers()['authorization'];
  }

  async function create(api: APIRequestContext, auth: string, url: string, data: object) {
    const response = await api.post(url, { data, headers: { authorization: auth } });
    expect(response.status(), url).toBe(201);
    return (await response.json()) as { id: number; buildings?: { id: number }[] };
  }

  /** A lease of its own (a lease has one completed protocol per kind), with a meter. */
  async function leaseWithMeter(page: Page, auth: string): Promise<number> {
    const api = page.request;
    const property = await create(api, auth, '/api/v1/properties', {
      name: `E2E-Übergabe-${Date.now()}`,
      address: { street: 'Testweg', houseNumber: '1', zipCode: '10115', city: 'Berlin' },
    });
    const details = await (
      await api.get(`/api/v1/properties/${property.id}`, { headers: { authorization: auth } })
    ).json();
    const unit = await create(api, auth, `/api/v1/properties/${property.id}/units`, {
      type: 'APARTMENT',
      name: 'WE 01',
      buildingId: details.buildings[0].id,
      areaSqm: 50,
    });
    const meter = await create(api, auth, `/api/v1/properties/${property.id}/meters`, {
      unitId: unit.id,
      officialId: 'E2E-KW',
      type: 'COLD_WATER',
      measurementUnit: 'M3',
    });
    await create(api, auth, `/api/v1/meters/${meter.id}/readings`, {
      readingDate: '2025-12-31',
      value: 10,
      reason: 'REGULAR',
    });
    const tenant = await create(api, auth, '/api/v1/contacts', {
      kind: 'PERSON',
      salutation: 'MS',
      firstName: 'Erika',
      lastName: 'Übergabe',
    });
    const lease = await create(api, auth, '/api/v1/leases', {
      propertyId: property.id,
      unitIds: [unit.id],
      usage: 'RESIDENTIAL',
      startDate: '2026-01-01',
      endDate: '2026-06-30',
      rentType: 'STANDARD',
      parties: [{ contactId: tenant.id, role: 'TENANT' }],
      rentComponents: [{ type: 'BASE_RENT', amount: 400 }],
      activate: true,
    });
    return lease.id;
  }

  async function sign(page: Page, pad: Locator): Promise<void> {
    const canvas = pad.locator('canvas');
    await canvas.scrollIntoViewIfNeeded();
    const box = (await canvas.boundingBox())!;
    await page.mouse.move(box.x + 20, box.y + box.height / 2);
    await page.mouse.down();
    await page.mouse.move(box.x + box.width / 2, box.y + 15, { steps: 5 });
    await page.mouse.move(box.x + box.width - 20, box.y + box.height - 15, { steps: 5 });
    await page.mouse.up();
  }

  test('manager records a move-out with a defect, a reading and signatures', async ({ page }) => {
    const auth = await token(page, '/leases');
    const lease = await leaseWithMeter(page, auth);
    await page.goto(`/leases/${lease}?tab=meters`);

    await byTestId(page, 'handover-move-out').click();
    await expect(byTestId(page, 'handover-title')).toContainText('Move-out protocol');

    // Hallway, walls: a defect with a note.
    await byTestId(page, 'room-0').click();
    await byTestId(page, 'condition-0-0-DEFECT').click();
    await byTestId(page, 'note-0-0').fill('Dübellöcher im Flur');
    await page.getByTestId('handover-meters').getByRole('spinbutton').fill('25.5');
    await byTestId(page, 'forwarding-street').fill('Gartenstraße');
    await byTestId(page, 'forwarding-house-number').fill('5');
    await byTestId(page, 'forwarding-zip').fill('04107');
    await byTestId(page, 'forwarding-city').fill('Leipzig');
    await sign(page, byTestId(page, 'signature-0'));
    await sign(page, byTestId(page, 'signature-1'));

    const saved = page.waitForResponse((r) => r.request().method() === 'PUT');
    await byTestId(page, 'handover-save').click();
    expect((await saved).status()).toBe(200);
    await expect(byTestId(page, 'handover-problems')).not.toContainText('Before completing');

    const completed = page.waitForResponse((r) => r.url().endsWith('/completion'));
    await byTestId(page, 'handover-complete').click();
    await byTestId(page, 'confirm-ok').click();
    expect((await completed).status()).toBe(200);
    await expect(byTestId(page, 'handover-status')).toHaveText('Completed');
    await expect(byTestId(page, 'handover-pdf')).toBeVisible();

    const tickets = page.waitForResponse((r) => r.url().endsWith('/tickets'));
    await byTestId(page, 'handover-tickets').click();
    expect((await tickets).status()).toBe(200);
    await expect(page.getByText('1 tickets created.')).toBeVisible();
    await expect(byTestId(page, 'handover-tickets')).toHaveCount(0);

    // The lease shows the completed protocol and its PDF among the documents.
    await byTestId(page, 'back-to-lease').click();
    await expect(byTestId(page, 'handover-protocols')).toContainText('Completed');
    await expect(byTestId(page, 'handover-protocols')).toContainText('1 defects');
  });
});
