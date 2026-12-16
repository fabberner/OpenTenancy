import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the chapter "Reports" (requirement 068) with the demo history (changeset 0086). */
forEachLanguage((language) => {
  test('reports', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1000 });
    await login(page, USERS.managerA, '/reports/letting');
    await expect(page.getByTestId('chart-vacancy-rate').locator('canvas')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'reports', 'letting', { area: page.getByTestId('report-vacancy') });

    await page.getByTestId('report-property').click();
    await page.getByRole('menuitemradio', { name: 'Wohnanlage Lindenhof' }).click();
    await page.getByTestId('report-tab-rents').click();
    await expect(page.getByTestId('rent-roll')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'reports', 'rents', { area: page.getByTestId('report-rent-roll') });

    // Requirement 069: the export menu of a section.
    await page.getByTestId('export-RENT_ROLL').click();
    await expect(page.getByTestId('export-RENT_ROLL-xlsx')).toBeVisible();
    await shoot(page, language, 'reports', 'export', {
      area: page.getByTestId('report-rent-roll'),
    });
    await escape(page);

    await page.getByTestId('report-tab-costs').click();
    await expect(page.getByTestId('chart-operating').locator('canvas')).toBeVisible();
    await expect(page.getByTestId('per-unit-table')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'reports', 'costs', { area: page.getByTestId('report-operating') });
  });
});
