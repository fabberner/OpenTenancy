import { Page, expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { USERS, login } from './support/login';

/** An ordered ticket of Lindenhof for Heizungsbau Krüger GmbH, created for this run. */
async function orderedTicket(page: Page, title: string): Promise<number> {
  const properties = await callApiJson<{ items: { id: number; name: string }[] }>(
    page,
    'GET',
    '/api/v1/properties?q=Lindenhof&size=5',
  );
  const propertyId = properties.items.find((p) => p.name === 'Wohnanlage Lindenhof')!.id;
  const contacts = await callApiJson<{ items: { id: number }[] }>(
    page,
    'GET',
    '/api/v1/contacts?q=Krüger&size=5',
  );
  const today = new Date().toISOString().slice(0, 10);
  const ticket = await callApiJson<{ id: number; version: number }>(
    page,
    'POST',
    '/api/v1/tickets',
    {
      propertyId,
      title,
      priority: 'NORMAL',
      reportedAt: today,
    },
  );
  expect(
    await callApi(page, 'POST', `/api/v1/tickets/${ticket.id}/order`, {
      vendorContactId: contacts.items[0].id,
      costLimit: 300,
      note: 'Schlüssel beim Hausmeister',
      version: ticket.version,
    }),
  ).toBe(200);
  return ticket.id;
}

/** Requirement 184: order with link, the contractor proposes a date and reports done, staff close. */
test.describe('Contractor link', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('the contractor works through the link and staff close the ticket', async ({
    page,
    browser,
  }) => {
    const title = `Rauchmelder piept ${Date.now()}`;
    await login(page, USERS.managerA, '/tickets');
    const ticketId = await orderedTicket(page, title);
    await page.goto(`/tickets/${ticketId}`);

    const sent = page.waitForResponse(
      (r) => r.url().endsWith('/contractor-link') && r.request().method() === 'POST',
    );
    await byTestId(page, 'contractor-send-link').click();
    const { link } = (await (await sent).json()) as { link: string };
    await expect(byTestId(page, 'contractor-order-status')).toContainText('has not answered');

    // The contractor, without login.
    const contractor = await browser.newPage();
    await contractor.goto(new URL(link).pathname);
    await expect(byTestId(contractor, 'public-order-title')).toHaveText(title);
    await expect(byTestId(contractor, 'public-order-contact')).not.toContainText('Schulz');
    await byTestId(contractor, 'public-order-accept').click();
    await expect(byTestId(contractor, 'public-order-status')).toHaveText('Accepted');

    const day = new Date(Date.now() + 3 * 86_400_000).toISOString().slice(0, 10);
    await byTestId(contractor, 'public-order-day-0').fill(day);
    await byTestId(contractor, 'public-order-propose').click();
    await expect(byTestId(contractor, 'public-order-message')).toContainText('dates were sent');
    await byTestId(contractor, 'public-order-text').fill('Komme mit Ersatzteil.');
    await byTestId(contractor, 'public-order-send').click();
    await expect(byTestId(contractor, 'public-order-messages')).toContainText(
      'Komme mit Ersatzteil.',
    );

    // Staff confirm the date.
    await page.reload();
    const slot = page.locator('[data-testid^="contractor-confirm-"]').first();
    await slot.click();
    await expect(byTestId(page, 'contractor-slots')).toContainText('Confirmed');
    await expect(byTestId(page, 'contractor-messages')).toContainText('Komme mit Ersatzteil.');

    // Done: the ticket waits; staff close it.
    await contractor.reload();
    await byTestId(contractor, 'public-order-done-note').fill('Batterie getauscht.');
    await byTestId(contractor, 'public-order-report-done').click();
    await expect(byTestId(contractor, 'public-order-message')).toContainText('reported done');
    await contractor.close();

    await page.reload();
    await expect(byTestId(page, 'ticket-event-CONTRACTOR_DONE')).toBeVisible();
    const ticket = await callApiJson<{ status: string; version: number }>(
      page,
      'GET',
      `/api/v1/tickets/${ticketId}`,
    );
    expect(ticket.status).toBe('WAITING');
    expect(
      await callApi(page, 'POST', `/api/v1/tickets/${ticketId}/status`, {
        status: 'DONE',
        version: ticket.version,
      }),
    ).toBe(200);
  });
});
