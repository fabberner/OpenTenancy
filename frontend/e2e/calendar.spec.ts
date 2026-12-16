import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';

/** Requirement 177: appointments in the calendar, the personal feed and booking an offered slot in the portal. */
test.describe('calendar', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  function isoDate(offsetDays: number): string {
    const date = new Date();
    date.setDate(date.getDate() + offsetDays);
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
  }

  test('a manager plans an appointment and cancels it', async ({ page }) => {
    const title = uniqueName('Begehung');
    await login(page, USERS.managerA, '/calendar');
    await byTestId(page, 'calendar-week').click();
    await byTestId(page, 'appointment-create').click();
    await byTestId(page, 'appointment-title').fill(title);
    await byTestId(page, 'appointment-day').fill(isoDate(0));
    await byTestId(page, 'appointment-from').fill('16:00');
    await byTestId(page, 'appointment-to').fill('17:00');
    await byTestId(page, 'appointment-place').fill('Haus A');
    await byTestId(page, 'appointment-save').click();

    const entry = byTestId(page, 'calendar-grid').getByRole('button', { name: new RegExp(title) });
    await expect(entry).toContainText('16:00');
    await entry.click();
    await byTestId(page, 'appointment-cancel').click();
    await expect(entry).toHaveClass(/cancelled/);
  });

  test('an appointment planned from a lease names the contacts without email', async ({ page }) => {
    // Requirement 216: from the lease, with its tenants; "Beispiel, Kim" has no email address.
    const title = uniqueName('Wohnungsbegehung');
    await login(page, USERS.managerA, '/leases');
    await byTestId(page, 'lease-search').fill('Schulz');
    await page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ }).click();
    await byTestId(page, 'page-more').click();
    await byTestId(page, 'lease-plan-appointment').click();

    await expect(byTestId(page, 'appointment-place')).toHaveValue(/Lindenstraße 12/);
    await expect(page.locator('[data-testid^="appointment-contact-"]').first()).toContainText(
      'Schulz',
    );
    await byTestId(page, 'appointment-title').fill(title);
    await byTestId(page, 'appointment-day').fill(isoDate(1));
    await byTestId(page, 'appointment-contact-search').fill('Beispiel');
    await page.getByRole('option', { name: /Beispiel, Kim/ }).click();
    const saved = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/appointments') && r.request().method() === 'POST',
    );
    await byTestId(page, 'appointment-save').click();
    const body = await (await saved).json();
    expect(body.appointment.leaseId).toBeTruthy();
    await expect(page.locator('mat-snack-bar-container', { hasText: 'Not invited' })).toContainText(
      /Not invited \(no email\): .*Beispiel, Kim/,
    );
  });

  test('the personal feed can be subscribed', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('user-menu').click();
    await byTestId(page, 'calendar-feed-open').click();
    await byTestId(page, 'feed-renew').click();
    const url = await byTestId(page, 'feed-url').inputValue();
    expect(url).toMatch(/\/api\/v1\/calendar\/feed\/[A-Za-z0-9_-]+\.ics$/);
    const response = await page.request.get(url.substring(url.indexOf('/api/')));
    expect(response.status()).toBe(200);
    expect(await response.text()).toContain('BEGIN:VCALENDAR');
  });

  test('the tenant books an offered appointment in the portal and cancels it', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/appointments');
    const offer = page.locator('[data-testid^="portal-offer-"]').first();
    await expect(offer).toContainText('Reparatur Wasserhahn');
    await offer.locator('[data-testid^="portal-slot-"]').first().click();
    // Other tests invite the tenant too (requirement 216): find the booked one by its title.
    const booked = page.locator('[data-testid^="portal-appointment-"]', {
      hasText: 'Reparatur Wasserhahn',
    });
    await expect(booked).toBeVisible();
    await booked.getByRole('button', { name: 'Cancel' }).click();
    await expect(booked).toContainText('Cancelled');
    await expect(page.locator('[data-testid^="portal-offer-"]').first()).toBeVisible();
  });
});
