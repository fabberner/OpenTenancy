import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/**
 * Requirement 026: index increases for the demo index leases from the preview to effective rent terms. Neumann's
 * flat is subsidized housing, so only Café Linde is raised. Expects a fresh demo database: afterwards Café Linde has
 * no further index increase.
 */
test.describe('bulk runs', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);
  // The runner of the stack picks up queued runs every 10 seconds.
  const RUNNER = { timeout: 30_000 };

  async function selectIndexLeases(page: Page) {
    await page.goto('/leases/adjustments');
    const overview = byTestId(page, 'adjustments');
    for (const name of [/Neumann, Lena/, /Café Linde GmbH/]) {
      await overview.getByRole('row', { name }).getByRole('checkbox').check();
    }
    await expect(byTestId(page, 'bulk-bar')).toContainText('2 selected');
  }

  async function startAndWait(page: Page, skipped: number) {
    await expect(byTestId(page, 'bulk-preview-summary')).toContainText(
      `1 will be processed, ${skipped} skipped`,
    );
    await byTestId(page, 'bulk-start').click();
    await expect(page).toHaveURL(/\/bulk-runs\/\d+$/);
    await expect(byTestId(page, 'bulk-status')).toHaveText('Done', RUNNER);
    await expect(byTestId(page, 'bulk-counts')).toContainText(
      `1 done, ${skipped} skipped, 0 failed`,
    );
  }

  test('manager raises the index rents from the preview to effective rent terms', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/leases/adjustments');

    // Draft increases to the latest index value.
    await selectIndexLeases(page);
    await byTestId(page, 'bulk-index').click();
    const preview = byTestId(page, 'bulk-preview-items');
    await expect(preview).toContainText('M-000004');
    await expect(preview).toContainText(
      'No increase possible (not running, stepped or subsidized)',
    );
    await startAndWait(page, 1);

    // The tenants received the declarations today: the increases take effect from the month after next.
    await selectIndexLeases(page);
    await expect(
      byTestId(page, 'adjustments').getByRole('row', { name: /Café Linde GmbH/ }),
    ).toContainText('Draft');
    await byTestId(page, 'bulk-receipt').click();
    await byTestId(page, 'bulk-preview').click();
    await startAndWait(page, 0);

    await byTestId(page, 'bulk-items')
      .getByRole('link', { name: /M-000004/ })
      .click();
    await openTab(page, 'lease-tab-rent');
    await expect(byTestId(page, 'term-table')).toContainText('Index');

    await page.goto('/bulk-runs');
    await expect(byTestId(page, 'bulk-runs')).toContainText('Record receipt');
    await expect(byTestId(page, 'bulk-runs')).toContainText('Index increases');
  });

  test('accountants see bulk runs of statements but not of rent increases', async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting/statements');
    await expect(byTestId(page, 'bulk-bar')).toContainText('Create and calculate statements');
    await page.goto('/leases/adjustments');
    await expect(byTestId(page, 'adjustments')).toBeVisible();
    await expect(byTestId(page, 'bulk-bar')).toHaveCount(0);
  });
});
