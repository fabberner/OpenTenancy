import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 068: reports with the demo history (changeset 0086). */
test.describe('reports', () => {
  test('a manager sees letting, rents, costs and finances and filters by property', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/reports');
    await expect(page).toHaveURL(/\/reports\/letting/);
    await expect(page.getByTestId('chart-vacancy-rate')).toBeVisible();
    // WE 03 of Lindenhof is vacant since the autumn of last year: the lost rent chart has data.
    await expect(page.getByTestId('chart-lost-rent-empty')).toHaveCount(0);
    await page.getByTestId('chart-vacancy-rate-table-toggle').click();
    await expect(page.getByTestId('chart-vacancy-rate-table')).toBeVisible();
    // Gartenstraße Wohnung 1 was re-let 31 days after the move-out of 30 June 2024.
    await expect(page.getByTestId('turnover-table')).toContainText('31');

    await page.getByTestId('report-property').click();
    await page.getByRole('menuitemradio', { name: 'Wohnanlage Lindenhof' }).click();
    await expect(page).toHaveURL(/propertyId=\d+/);
    await expect(page.getByTestId('report-property')).toContainText('Wohnanlage Lindenhof');
    // Requirement 088: key figures on top of each tab.
    await expect(page.getByTestId('kpi-vacancy')).toContainText('%');

    await page.getByTestId('report-tab-rents').click();
    await expect(page).toHaveURL(/\/reports\/rents\?propertyId=\d+/);
    await expect(page.getByTestId('rent-roll')).toContainText('WE 03');
    await expect(page.getByTestId('rent-roll')).toContainText('Total Wohnanlage Lindenhof');

    // Requirement 069: the rent roll as Excel file.
    await page.getByTestId('export-RENT_ROLL').click();
    const download = page.waitForEvent('download');
    await page.getByTestId('export-RENT_ROLL-xlsx').click();
    expect((await download).suggestedFilename()).toMatch(/^rent-roll_\d{4}-\d{2}-\d{2}\.xlsx$/);

    await page.getByTestId('report-tab-costs').click();
    await expect(page.getByTestId('per-unit-table')).toContainText('WE 11');
    await expect(page.getByTestId('largest-repairs')).toContainText('Dachrinne');

    await page.getByTestId('report-tab-finances').click();
    await expect(page.getByTestId('finances-income')).toBeVisible();

    // Requirement 088: the period chip with quick choices, kept in the URL, and back to the default period.
    await page.getByTestId('report-period').click();
    await page.getByTestId('report-period-lastYear').click();
    const lastYear = new Date().getFullYear() - 1;
    await expect(page).toHaveURL(
      new RegExp(`from=${lastYear}-01&to=${lastYear}-12|to=${lastYear}-12.*from=${lastYear}-01`),
    );
    await expect(page.getByTestId('report-period')).toContainText(String(lastYear).slice(2));
    await page.getByTestId('report-period-reset').click();
    await expect(page).not.toHaveURL(/from=/);
  });

  test('the comparison with an earlier year stays in the URL across tabs (decision 609)', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/reports/letting');
    await page.getByTestId('report-compare').click();
    await expect(page.getByTestId('report-compare-hint')).toContainText(
      'Compares the monthly charts',
    );
    await page.getByTestId('report-compare-1').click();
    await expect(page).toHaveURL(/compare=1/);
    await expect(page.getByTestId('report-compare')).toContainText('1 year earlier');
    // The earlier year as a further column of the table view and under the key figure.
    await expect(page.getByTestId('kpi-vacancy-comparison')).toContainText(
      String(new Date().getFullYear() - 1),
    );
    await page.getByTestId('chart-vacancy-rate-table-toggle').click();
    await expect(page.getByTestId('chart-vacancy-rate-table').locator('thead th')).toHaveCount(3);

    await page.getByTestId('report-tab-rents').click();
    await expect(page).toHaveURL(/\/reports\/rents\?.*compare=1/);
    await expect(page.getByTestId('report-compare')).toContainText('1 year earlier');
    await expect(page.getByTestId('kpi-in-time-comparison')).toBeVisible();

    await page.getByTestId('report-compare-remove').click();
    await expect(page).not.toHaveURL(/compare=/);
  });

  test('a clerk sees no finances', async ({ page }) => {
    await login(page, USERS.clerkA, '/reports/finances');
    await expect(page.getByTestId('report-tab-finances')).toHaveCount(0);
    // Clerks do not export (decision 224).
    await expect(page.getByTestId('export-VACANCY')).toHaveCount(0);
    await expect(page.getByTestId('chart-vacancy-rate')).toBeVisible();
    await page.goto('/');
    await expect(page.getByTestId('tile-money-chart')).toContainText('Expected and received rent');
  });
});
