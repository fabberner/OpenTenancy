import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** The previous month as "YYYY-MM". */
function previousMonth(): string {
  const today = new Date();
  const month = new Date(Date.UTC(today.getFullYear(), today.getMonth() - 1, 1));
  return month.toISOString().slice(0, 7);
}

/**
 * Requirement 183: a manager imports a consumption file of the demo metering company with its saved columns and
 * creates the information; the tenant of WE 01 (Jonas Schulz, portal user) sees the value in the portal.
 */
test.describe('Consumption information', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a file is imported and the tenant sees the month in the portal', async ({
    page,
    browser,
  }) => {
    const month = previousMonth();
    // A value that differs from the demo data, so the portal shows this import.
    const heating = String(300 + new Date().getSeconds()) + ',5';
    await login(page, USERS.managerA, '/settings/metering');
    const service = page
      .locator('[data-testid^="metering-service-"]')
      .filter({ hasText: 'Muster-Messdienst' });
    const id = (await service.getAttribute('data-testid'))!.replace('metering-service-', '');
    await byTestId(page, `metering-import-${id}`).click();
    await byTestId(page, 'metering-file').setInputFiles({
      name: 'verbrauch.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        'Liegenschaft;Nutzeinheit;Monat;Dienst;Verbrauch;Einheit;Durchschnitt\n' +
          `4711;0001;${month};Heizung;${heating};kWh;500\n` +
          `4711;0001;${month};Unbekannt;1;kWh;\n`,
      ),
    });
    await expect(byTestId(page, 'metering-preview')).toContainText('Liegenschaft');
    // The columns of the last file of this company are taken over.
    await expect(byTestId(page, 'metering-column-amount')).toContainText('Verbrauch');
    await byTestId(page, 'metering-import-start').click();
    await expect(byTestId(page, 'metering-import-result')).toContainText('1 values');
    await expect(byTestId(page, 'metering-import-problems')).toContainText('Row 2');
    await page.getByRole('button', { name: 'Close' }).click();

    const generated = page.waitForResponse(
      (r) =>
        r.url().includes('/consumption-information/generate') && r.request().method() === 'POST',
    );
    await byTestId(page, 'metering-generate').click();
    expect((await generated).status()).toBe(200);

    const tenant = await browser.newPage();
    await login(tenant, USERS.tenantA, '/portal/consumption');
    const current = tenant.getByTestId(`portal-consumption-${month}`);
    await expect(current.getByTestId('portal-consumption-amount-HEATING')).toContainText(
      heating.replace(',', '.'),
    );
    await expect(current).toContainText('%');
    await tenant.close();
  });
});
