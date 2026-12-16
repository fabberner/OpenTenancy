import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 043: one filter bar for all lists, state in the URL. */
test.describe('list filters', { tag: '@core' }, () => {
  test('filters leases, keeps the filters on reload and restores them with "back"', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/leases');
    const rows = page.getByTestId('lease-table').locator('tbody tr');

    await page.getByTestId('lease-status-filter').click();
    await page.getByTestId('lease-status-filter-ENDED').click();
    await page.keyboard.press('Escape');
    await expect(page).toHaveURL(/status=ENDED/);
    await expect(page.getByTestId('lease-status-filter')).toContainText('Status: Ended');
    await expect(rows.first()).toContainText('Ended');

    await page.getByTestId('lease-property-filter').click();
    await page.getByRole('menuitemradio', { name: 'Altbau Gartenstraße' }).click();
    await expect(page).toHaveURL(/propertyId=\d+/);
    await expect(rows).toHaveCount(1);
    await expect(rows.first()).toContainText('Becker, Anna');

    await page.reload();
    await expect(page.getByTestId('lease-property-filter')).toContainText('Altbau Gartenstraße');
    await expect(rows).toHaveCount(1);

    await page.goBack();
    await expect(page).not.toHaveURL(/propertyId/);
    await expect(page.getByTestId('lease-property-filter')).not.toContainText('Altbau');
    await expect(page.getByTestId('lease-status-filter')).toContainText('Ended');

    await page.getByTestId('list-reset-filters').click();
    await expect(page).not.toHaveURL(/status=/);
  });

  test('sorts by a column and searches with the compact search field', async ({ page }) => {
    await login(page, USERS.managerA, '/contacts');

    await page.getByRole('button', { name: 'City' }).click();
    await expect(page).toHaveURL(/sort=city/);
    await page.getByTestId('contact-search').fill('Schulz');
    await expect(page).toHaveURL(/q=Schulz/);
    await expect(page.getByTestId('contact-table').locator('tbody tr').first()).toContainText(
      'Schulz',
    );

    await page.reload();
    await expect(page.getByTestId('contact-search')).toHaveValue('Schulz');
  });
});
