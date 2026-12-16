import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 137: properties as picture tiles by default; the chosen view is remembered in the browser. */
test.describe('property grid', () => {
  test('a manager sees tiles, opens a property from its tile and keeps the list once chosen', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    const grid = page.getByTestId('property-grid');
    await expect(grid).toBeVisible();
    const tile = grid.locator('a', { hasText: 'Wohnanlage Lindenhof' });
    await expect(tile).toContainText('of 7 let');

    await page.reload();
    await expect(page.getByTestId('property-grid')).toBeVisible();

    await tile.click();
    await expect(page.getByTestId('property-title')).toHaveText('Wohnanlage Lindenhof');
    await page.goBack();
    await page.getByTestId('property-view-list').click();
    await expect(page.getByTestId('property-table')).toBeVisible();
    await page.reload();
    await expect(page.getByTestId('property-table')).toBeVisible();
  });
});
