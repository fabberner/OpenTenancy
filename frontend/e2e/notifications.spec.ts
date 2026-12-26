import AxeBuilder from '@axe-core/playwright';
import { Browser, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { portalNav } from './support/portal-nav';

/** Requirement 143: the bell, the notifications page and the email preferences. */
const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

/** Reports damage as tenant.a; returns the ticket number, e.g. T-000012. */
async function reportDamage(browser: Browser, title: string): Promise<string> {
  const context = await browser.newContext();
  const tenant = await context.newPage();
  await login(tenant, USERS.tenantA, '/portal');
  await portalNav(tenant, 'tickets');
  await tenant.getByTestId('portal-report').click();
  // The place is filled in once the leases are loaded.
  await expect(tenant.getByRole('combobox', { name: 'Where?' })).not.toHaveText('');
  await tenant.getByTestId('portal-report-title').fill(title);
  await tenant.getByTestId('portal-report-submit').click();
  await expect(tenant.getByTestId('portal-ticket-title')).toHaveText(title, { timeout: 15_000 });
  const reference = /T-\d{6}/.exec((await tenant.locator('p.meta').textContent()) ?? '')![0];
  await context.close();
  return reference;
}

test.describe('notifications', () => {
  test('a damage report from the portal rings the bell and opens the ticket', async ({
    page,
    browser,
  }) => {
    // Start without unread notifications (earlier runs may have left some).
    await login(page, USERS.managerA, '/notifications');
    await page.getByTestId('notifications-read-all').click();
    await expect(page.getByTestId('notification-count')).toHaveCount(0);
    const reference = await reportDamage(browser, `E2E-Glocke-${Date.now()}`);

    // Other tests may report damage at the same time: look for this ticket.
    await page.goto('/');
    await expect(page.getByTestId('notification-count')).toBeVisible();
    await page.getByTestId('notification-bell').click();
    const first = page
      .locator('.ot-notification-panel [data-testid^="notification-"].item')
      .filter({ hasText: `New ticket ${reference}` });
    await expect(first).toBeVisible();
    const results = await new AxeBuilder({ page })
      .include('.ot-notification-panel')
      .withTags(TAGS)
      .analyze();
    expect(results.violations.map((v) => v.id)).toEqual([]);
    await first.click();
    await expect(page).toHaveURL(/\/tickets\/\d+$/);

    // The page lists all; "Unread only" filters, "Mark all as read" clears the bell.
    await page.goto('/notifications');
    await expect(page.getByTestId('notifications').locator('li').first()).toContainText(
      'New ticket',
    );
    await page.getByTestId('notifications-read-all').click();
    await expect(page.getByTestId('notification-count')).toHaveCount(0);
    await page.goto('/notifications?show=UNREAD');
    await expect(page.getByTestId('notifications').locator('li')).toHaveCount(0);
  });

  test('users choose the email per occasion, administrators the defaults', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('user-menu').click();
    await page.getByTestId('notification-preferences-open').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('pref-TICKET_NEW-IMMEDIATE')).toHaveClass(/checked/);
    await dialog.getByTestId('pref-TICKET_NEW-DAILY').click();
    await dialog.getByTestId('notification-preferences-save').click();
    await expect(dialog).toHaveCount(0);

    await page.getByTestId('user-menu').click();
    await page.getByTestId('notification-preferences-open').click();
    await expect(dialog.getByTestId('pref-TICKET_NEW-DAILY')).toHaveClass(/checked/);
    // Back to the default for the next runs.
    await dialog.getByTestId('pref-TICKET_NEW-IMMEDIATE').click();
    await dialog.getByTestId('notification-preferences-save').click();
    await expect(dialog).toHaveCount(0);
  });

  test('administrators open the defaults in the organization settings', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    await page.getByTestId('notification-defaults').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog).toContainText('Default notification emails');
    await expect(dialog.getByTestId('pref-TASK_DUE-DAILY')).toHaveClass(/checked/);
    await dialog.getByRole('button', { name: 'Cancel' }).click();
    await expect(dialog).toHaveCount(0);
  });

  test('tenants have a bell in the portal with the replies of the management', async ({
    page,
    browser,
  }) => {
    // Requirement 145. The bell shows only the newest notifications: other tests write to Jonas Schulz as well, so the
    // reply of the demo data (changeset 0121) may be further down and the management replies anew.
    const manager = await (await browser.newContext()).newPage();
    await login(manager, USERS.managerA, '/');
    const { items } = await callApiJson<{ items: { id: number; title: string }[] }>(
      manager,
      'GET',
      '/api/v1/tickets?size=100',
    );
    const ticket = items.find((t) => t.title === 'Wasserhahn in der Küche tropft')!;
    await callApiJson(manager, 'POST', `/api/v1/tickets/${ticket.id}/events`, {
      text: 'Der Handwerker kommt am Montag.',
      visibleToReporter: true,
    });
    await manager.context().close();

    await login(page, USERS.tenantA, '/portal');
    await page.getByTestId('notification-bell').click();
    const reply = page
      .locator('.ot-notification-panel .item')
      .filter({ hasText: 'New reply from the management' })
      .first();
    await expect(reply).toBeVisible();
    await expect(page.getByTestId('notification-all')).toHaveCount(0);
    await reply.click();
    await expect(page).toHaveURL(/\/portal\/(tickets|requests)\/\d+$/);
  });
});
