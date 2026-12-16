import { Page, expect } from '@playwright/test';

/**
 * Withdraws the open requests of a type of the logged-in portal user that an earlier, interrupted run left behind: a
 * lease has at most one open request of a type (409 otherwise). Expects the page on /portal/requests.
 */
export async function withdrawOpenRequests(tenant: Page, typeLabel: string): Promise<void> {
  const open = tenant
    .locator('[data-testid^="portal-request-"]')
    .filter({ hasText: typeLabel })
    .filter({ has: tenant.locator('mat-icon', { hasText: 'forum' }) });
  await tenant.waitForLoadState('networkidle');
  while ((await open.count()) > 0) {
    await open.first().click();
    await tenant.getByTestId('portal-request-withdraw').click();
    await expect(tenant.getByTestId('portal-request-withdraw')).toHaveCount(0);
    await tenant.goto('/portal/requests');
    await tenant.waitForLoadState('networkidle');
  }
}
