import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { noTourState } from './support/no-tour';
import { withdrawOpenRequests } from './support/portal-requests';

/** A 1×1 PNG standing in for the photo of a meter. */
const PHOTO = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64',
);

/**
 * Requirement 060: tenant.a reports the cold water meter of WE 01 with a photo; an unusually high value must be
 * confirmed; the management sees the warning and approves with a corrected value; the reading shows up with the reader
 * type "Tenant (portal)". Requirement 220: the management enlarges and turns the photo, corrects to a value that is
 * still unusual and confirms it when approving. The approved value is today's, so the test runs once per fresh
 * database and day.
 */
test.describe('meter readings by tenants', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a tenant reports, the management approves with a correction', async ({
    page,
    browser,
    baseURL,
  }) => {
    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/requests');
    await withdrawOpenRequests(tenant, 'Meter readings');
    await tenant.goto('/portal/meter-readings');
    // A water meter whose last reading is before today (an earlier run may have approved one today).
    const cards = tenant.locator('mat-card').filter({ hasText: 'm³' });
    await expect(cards.first()).toBeVisible();
    let card = cards.first();
    let last = 0;
    let days = 0;
    for (const candidate of await cards.all()) {
      const subtitle = (await candidate.locator('mat-card-subtitle').textContent()) ?? '';
      const date = /(\d{2})\/(\d{2})\/(\d{4})/.exec(subtitle);
      const since = date
        ? Math.floor((Date.now() - Date.UTC(+date[3], +date[2] - 1, +date[1])) / 86_400_000)
        : 0;
      if (since >= 1) {
        card = candidate;
        last = Number((/(\d[\d,]*(?:\.\d+)?)\s*m³/.exec(subtitle)?.[1] ?? '0').replace(/,/g, ''));
        days = since;
        break;
      }
    }
    // Skipped when no water meter has a reading from an earlier day: the plausibility check needs elapsed days.
    test.skip(
      days === 0,
      'Every water meter of the demo tenant was read today (run again tomorrow or on a fresh database).',
    );
    const high = (last + 0.6 * days).toFixed(3);
    // Even higher than reported, so the correction is unusual as well and approving asks.
    const corrected = (last + 0.9 * days).toFixed(3);

    await card.locator('input[inputmode="decimal"]').fill(high);
    await card.locator('input[inputmode="decimal"]').blur();
    await expect(card.locator('ot-notice')).toBeVisible();
    await card.locator('input[type="file"]').setInputFiles({
      name: 'zaehler.png',
      mimeType: 'image/png',
      buffer: PHOTO,
    });
    await byTestId(tenant, 'portal-readings-send').click();
    await expect(byTestId(tenant, 'portal-readings-problem')).toBeVisible();
    await card.getByRole('checkbox').check();
    await byTestId(tenant, 'portal-readings-send').click();
    await tenant.waitForURL(/\/portal\/requests\/\d+/);
    await expect(byTestId(tenant, 'portal-request-title')).toHaveText('Meter readings');
    // The request of this test, not the first of the list: earlier runs leave requests in the database.
    const requestId = /\/portal\/requests\/(\d+)/.exec(tenant.url())![1];

    await login(page, USERS.managerA, `/requests/${requestId}`);
    await expect(byTestId(page, 'request-status')).toContainText('In review');
    await expect(page.locator('[data-testid^="review-level-"]').first()).toContainText(
      'Unusually high',
    );
    // Requirement 220 (L28): the photo in full size, turned by 90°.
    await page.locator('[data-testid^="review-photo-"]').first().click();
    await expect(byTestId(page, 'meter-photo')).toBeVisible();
    await byTestId(page, 'meter-photo-right').click();
    await expect(byTestId(page, 'meter-photo')).toHaveAttribute('style', /rotate\(90deg\)/);
    await byTestId(page, 'meter-photo-close').click();
    await expect(byTestId(page, 'meter-photo')).toBeHidden();

    await page.locator('[data-testid^="review-value-"]').first().fill(corrected);
    await page
      .locator('[data-testid^="review-note-"]')
      .first()
      .fill('Ziffer auf dem Foto falsch gelesen');
    await expect(page.locator('[data-testid^="review-corrected-level-"]').first()).toContainText(
      'Corrected value: Unusually high',
    );
    // Requirement 220 (L29): the unusual correction is confirmed before it is stored.
    await byTestId(page, 'request-approve').click();
    await expect(page.locator('ot-confirm-dialog')).toContainText('Approve anyway?');
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'request-status')).toContainText('Approved');

    await tenant.reload();
    await expect(byTestId(tenant, 'portal-request-status')).toContainText('Approved');
    await tenant.context().close();
  });
});
