import { Page, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 018: damage reports with contractor order and history. */
test.describe('tickets', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager records a damage report, orders a contractor and finishes it', async ({ page }) => {
    const title = `E2E-Schaden-${Date.now()}`;
    await login(page, USERS.managerA, '/tickets');
    // The urgent demo ticket comes first.
    await expect(byTestId(page, 'tickets').getByRole('row').nth(1)).toContainText(
      'Heizung in Haus A ausgefallen',
    );

    await byTestId(page, 'ticket-add').click();
    await byTestId(page, 'ticket-title').fill(title);
    // The dialog loads the properties; an empty select does not open.
    const property = page.getByRole('option', { name: 'Wohnanlage Lindenhof' });
    await expect(async () => {
      await byTestId(page, 'ticket-property').click();
      await expect(property).toBeVisible({ timeout: 1_000 });
    }).toPass();
    await property.click();
    await byTestId(page, 'ticket-place').click();
    await page.getByRole('option', { name: 'WE 01', exact: true }).click();
    await byTestId(page, 'ticket-priority').click();
    await byTestId(page, 'ticket-priority-HIGH').click();
    await byTestId(page, 'ticket-description').fill('Fenster im Schlafzimmer schließt nicht.');
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/tickets') && r.request().method() === 'POST',
    );
    await byTestId(page, 'ticket-save').click();
    expect((await created).status()).toBe(201);
    await expect(byTestId(page, 'ticket-heading')).toContainText(title);
    await expect(byTestId(page, 'ticket-status')).toHaveText('New');

    // Order the contractor: the ticket is in progress afterwards.
    await byTestId(page, 'ticket-order').click();
    await byTestId(page, 'order-vendor').fill('Krüger');
    await page.getByRole('option', { name: 'Heizungsbau Krüger GmbH' }).click();
    await byTestId(page, 'order-cost-limit').fill('300');
    await byTestId(page, 'order-note').fill('Zugang über den Hausmeister');
    const ordered = page.waitForResponse((r) => r.url().endsWith('/order'));
    await byTestId(page, 'order-save').click();
    expect((await ordered).status()).toBe(200);
    await expect(byTestId(page, 'ticket-status')).toHaveText('In progress');
    await expect(byTestId(page, 'ticket-vendor-name')).toContainText('Heizungsbau Krüger GmbH');
    await expect(byTestId(page, 'ticket-events')).toContainText('Contractor ordered, cost limit');

    await byTestId(page, 'ticket-comment').fill('Termin am Montag vereinbart');
    const commented = page.waitForResponse(
      (r) => r.url().endsWith('/events') && r.request().method() === 'POST',
    );
    await byTestId(page, 'ticket-comment-save').click();
    expect((await commented).status()).toBe(200);
    await expect(byTestId(page, 'ticket-events')).toContainText('Termin am Montag vereinbart');

    await byTestId(page, 'ticket-status-menu').click();
    await byTestId(page, 'ticket-status-DONE').click();
    await byTestId(page, 'ticket-status-note').fill('Fenster neu eingestellt');
    const done = page.waitForResponse((r) => r.url().endsWith('/status'));
    await byTestId(page, 'ticket-status-save').click();
    expect((await done).status()).toBe(200);
    await expect(byTestId(page, 'ticket-status')).toHaveText('Done');
    await expect(byTestId(page, 'ticket-events')).toContainText(
      'Status changed from In progress to Done',
    );
    await expect(byTestId(page, 'ticket-order')).toHaveCount(0);

    await byTestId(page, 'back-to-list').click();
    await byTestId(page, 'ticket-status-filter').click();
    await byTestId(page, 'ticket-status-filter-CLOSED').click();
    await expect(byTestId(page, 'tickets')).toContainText(title);
  });

  test('a row opens its ticket; the cost limit is checked and "–" without one (requirement 121)', async ({
    page,
  }) => {
    const title = `E2E-Zeile-${Date.now()}`;
    await login(page, USERS.managerA, '/tickets');
    const properties = await callApiJson<{ items: { id: number; name: string }[] }>(
      page,
      'GET',
      '/api/v1/properties?q=Lindenhof',
    );
    const lindenhof = properties.items.find((p) => p.name === 'Wohnanlage Lindenhof')!;
    const ticket = await callApiJson<{ id: number }>(page, 'POST', '/api/v1/tickets', {
      propertyId: lindenhof.id,
      title,
      priority: 'NORMAL',
      reportedAt: new Date().toISOString().slice(0, 10),
    });

    // A click on the date cell, not on the link, opens the ticket.
    await byTestId(page, 'ticket-search').fill(title);
    const row = byTestId(page, `ticket-${ticket.id}`);
    await row.locator('td').last().click();
    await page.waitForURL(new RegExp(`/tickets/${ticket.id}$`));
    await expect(byTestId(page, 'ticket-heading')).toContainText(title);

    // Twelve digits before the decimal point are refused in the form; nothing is sent.
    await byTestId(page, 'ticket-order').click();
    await byTestId(page, 'order-vendor').fill('Krüger');
    await page.getByRole('option', { name: 'Heizungsbau Krüger GmbH' }).click();
    await byTestId(page, 'order-cost-limit').fill('12345678901');
    let sent = false;
    page.on('request', (r) => {
      if (r.url().endsWith('/order')) {
        sent = true;
      }
    });
    await byTestId(page, 'order-save').click();
    await expect(page.getByText('At most 10 digits before the decimal point.')).toBeVisible();
    await expect(page.locator('mat-dialog-container')).toBeVisible();
    expect(sent).toBe(false);

    // Without a limit the ticket shows "–".
    await byTestId(page, 'order-cost-limit').fill('');
    const ordered = page.waitForResponse((r) => r.url().endsWith('/order'));
    await byTestId(page, 'order-save').click();
    expect((await ordered).status()).toBe(200);
    await expect(byTestId(page, 'ticket-cost-limit')).toHaveText('–');

    // Clean-up: the ticket is closed, so it leaves the open list of the other tests.
    await byTestId(page, 'ticket-status-menu').click();
    await byTestId(page, 'ticket-status-DONE').click();
    await byTestId(page, 'ticket-status-note').fill('E2E');
    const done = page.waitForResponse((r) => r.url().endsWith('/status'));
    await byTestId(page, 'ticket-status-save').click();
    expect((await done).status()).toBe(200);
  });

  test('filters by "Responsible: Me" and keeps it after a reload (requirement 221)', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/tickets');
    const list = byTestId(page, 'tickets');
    await expect(list).toContainText('Wasserhahn in der Küche tropft');

    await byTestId(page, 'ticket-assignee-filter').click();
    await byTestId(page, 'ticket-assignee-filter-me').click();
    await page.keyboard.press('Escape');
    await expect(page).toHaveURL(/assignee=me/);
    await expect(list).toContainText('Heizung in Haus A ausgefallen');
    await expect(list).not.toContainText('Wasserhahn in der Küche tropft');
    await expect(list.locator('[data-testid^="ticket-assignee-"] ot-avatar').first()).toBeVisible();

    await page.reload();
    await expect(byTestId(page, 'ticket-assignee-filter')).toContainText('Me');
    await expect(list).toContainText('Heizung in Haus A ausgefallen');
    await expect(list).not.toContainText('Wasserhahn in der Küche tropft');
  });

  test('tickets appear on the property page; readers only read', async ({ page }) => {
    await login(page, USERS.readerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-tickets');
    const section = byTestId(page, 'section-tickets');
    await expect(section).toContainText('Wasserhahn in der Küche tropft');
    await expect(byTestId(page, 'section-ticket-add')).toHaveCount(0);

    await section.getByRole('link', { name: 'T-000002' }).click();
    await expect(byTestId(page, 'ticket-heading')).toContainText('Heizung in Haus A ausgefallen');
    await expect(byTestId(page, 'ticket-events')).toContainText('Monteur kommt morgen');
    await expect(byTestId(page, 'ticket-status-menu')).toHaveCount(0);
    await expect(byTestId(page, 'ticket-comment')).toHaveCount(0);
  });
});
