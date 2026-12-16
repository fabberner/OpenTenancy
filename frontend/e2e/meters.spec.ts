import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';

/** Requirement 013: meters, readings and move-out readings from the lease page. */
test.describe('meters', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant records the move-out reading of a lease and deletes it again', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/leases');
    await page.getByRole('row', { name: /M-000003/ }).click();
    await openTab(page, 'lease-tab-meters');
    const section = byTestId(page, 'lease-meter-section');
    await expect(section).toContainText('Cold water');

    // The lease ends on 31 Dec 2026: move-out on that day is suggested.
    await byTestId(page, 'lease-readings-add').click();
    await expect(byTestId(page, 'lease-readings-date')).toHaveValue('31/12/2026');
    const input = page.locator('[data-testid^="lease-reading-KW-"]').first();
    const officialId = (await input.getAttribute('data-testid'))!.replace('lease-reading-', '');
    await input.fill('900.5');
    const saved = page.waitForResponse((r) => r.url().endsWith('/meter-readings'));
    await byTestId(page, 'lease-readings-save').click();
    expect((await saved).status()).toBe(200);
    await expect(section).toContainText('900.5');

    // The reading appears on the property page and is deleted there.
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-meters');
    await byTestId(page, `meter-${officialId}`).getByRole('button', { name: 'Readings' }).click();
    const reading = byTestId(page, 'reading-table').getByRole('row', { name: /900\.5/ });
    await expect(reading).toContainText('Move-out');
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await rowAction(page, reading, 'Delete');
    expect((await deleted).status()).toBe(204);
    await expect(reading).toHaveCount(0);
  });

  test('a lower reading is rejected', async ({ page }) => {
    await login(page, USERS.accountantA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-meters');
    const meter = page.locator('[data-testid^="meter-KW-"]').first();
    await meter.getByRole('button', { name: 'Readings' }).click();

    await byTestId(page, 'reading-date').fill('2026-01-15');
    await byTestId(page, 'reading-value').fill('1');
    await byTestId(page, 'reading-save').click();
    await expect(byTestId(page, 'reading-value-error')).toContainText('cannot decrease');
  });

  test('manager adds a building meter and deletes it; the expired calibration is marked', async ({
    page,
  }) => {
    const officialId = `E2E-${Date.now()}`;
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-meters');
    await expect(page.locator('[data-testid^="meter-expired-"]')).toHaveCount(1);

    await byTestId(page, 'meter-add').click();
    await byTestId(page, 'meter-place').click();
    await page.getByRole('option', { name: 'Haus A', exact: true }).click();
    await byTestId(page, 'meter-official-id').fill(officialId);
    await byTestId(page, 'meter-type').click();
    await byTestId(page, 'meter-type-HEATING').click();
    await byTestId(page, 'meter-save').click();
    const row = byTestId(page, `meter-${officialId}`);
    await expect(row).toContainText('Heat meter');

    await row.getByRole('button', { name: 'Meter actions' }).click();
    await byTestId(page, 'meter-delete').click();
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await deleted).status()).toBe(204);
    await expect(row).toHaveCount(0);
  });
});
