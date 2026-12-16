import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 196, decision 570: the accounting lists show cards on phones like the main lists – a title, a few facts
 * with their labels, no header row and nothing that scrolls sideways.
 */
async function expectCards(page: Page, table: string): Promise<void> {
  const list = page.getByTestId(table);
  await expect(list).toHaveClass(/ot-phone-cards/);
  await expect(list.locator('thead')).toBeHidden();
  const card = list.locator('tbody tr').first();
  await expect(card.locator('td.ot-card-title')).not.toBeEmpty();
  // The other cells carry the name of their column.
  await expect(card.locator('td[data-label]:not([data-label=""])').first()).toBeVisible();
  const sideways = await page.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
  );
  expect(sideways).toBe(false);
}

test.describe('accounting on the phone', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('bills are cards with the cost type as title', { tag: '@mobile' }, async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting/bills');
    await expectCards(page, 'bills');
  });

  test('payments are cards with the sender as title', { tag: '@mobile' }, async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting');
    await expectCards(page, 'open-payments');
  });

  test('deposits are cards with their sums', { tag: '@mobile' }, async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting/deposits');
    await expectCards(page, 'deposits');
    await expect(
      page.locator('[data-testid^="deposit-sum-"] td.ot-card-title').first(),
    ).toBeVisible();
  });
});
