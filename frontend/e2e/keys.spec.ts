import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 176: key types with locks, issue with receipt, loss with ticket and the keys in the portal. */
test.describe('key register', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a key type is created, a key issued and another one lost', async ({ page }) => {
    const name = `E2E-Gemeinschaftsraum-${Date.now()}`;
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-keys');

    await byTestId(page, 'key-type-add').click();
    await byTestId(page, 'key-type-name').fill(name);
    await byTestId(page, 'key-lock-add').click();
    await byTestId(page, 'key-lock-name-0').fill('Tür Gemeinschaftsraum');
    await byTestId(page, 'key-lock-add').click();
    await byTestId(page, 'key-lock-name-1').fill('Fahrradkeller');
    await byTestId(page, 'key-type-save').click();
    const type = page.locator('section.key-type', { hasText: name });
    await expect(type.locator('tbody tr')).toHaveCount(2);

    // Issue key 1 to another person with a receipt.
    await type.getByRole('checkbox', { name: `${name} 1` }).check();
    await byTestId(page, 'key-issue').click();
    await byTestId(page, 'key-holder-kind').click();
    await page.getByRole('option', { name: 'Other person' }).click();
    await byTestId(page, 'key-holder-name').fill('Gärtner Weber');
    const issued = page.waitForResponse((r) => r.url().endsWith('/keys/issue'));
    await byTestId(page, 'key-move-save').click();
    expect((await issued).status()).toBe(200);
    await expect(type.locator('tbody tr').first()).toContainText('Gärtner Weber');
    await expect(type.locator('tbody tr').first()).toContainText('Issued');

    // Key 2 lost: the locks it opens, then the ticket.
    await type.locator('tbody tr').nth(1).getByRole('button', { name: 'Report loss' }).click();
    await byTestId(page, 'key-loss-save').click();
    await expect(byTestId(page, 'key-affected-locks')).toContainText('Fahrradkeller');
    await byTestId(page, 'key-loss-ticket').click();
    await expect(byTestId(page, 'ticket-title')).toHaveValue(`Replace cylinder: ${name} 2 lost`);
    await page.getByRole('button', { name: 'Cancel' }).click();
    await expect(type.locator('tbody tr').nth(1)).toContainText('Lost');
  });

  test('several keys are added at once and counted, a lock is linked to a building', async ({
    page,
  }) => {
    // Requirement 216: places of locks, "Add keys" with a number, counts per key type.
    const name = `E2E-Garage-${Date.now()}`;
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-keys');

    await byTestId(page, 'key-type-add').click();
    await byTestId(page, 'key-type-name').fill(name);
    await byTestId(page, 'key-lock-add').click();
    await byTestId(page, 'key-lock-name-0').fill('Garagentor');
    await byTestId(page, 'key-lock-place-0').click();
    await page.getByRole('option', { name: 'Haus A' }).click();
    await byTestId(page, 'key-type-count').fill('0');
    await byTestId(page, 'key-type-save').click();
    const type = page.locator('section.key-type', { hasText: name });
    await expect(type).toContainText('Opens: Garagentor (Haus A)');
    await expect(type.locator('tbody tr')).toHaveCount(1);

    await type.getByRole('button', { name: 'Add keys' }).click();
    await byTestId(page, 'add-keys-count').fill('3');
    await byTestId(page, 'add-keys-save').click();
    await expect(type.locator('tbody tr')).toHaveCount(3);
    await expect(type.locator('[data-testid^="key-counts-"]')).toHaveText('3 in stock');
  });

  test('the tenant sees the keys of the lease in the portal', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await expect(byTestId(page, 'portal-keys')).toContainText('WE 01');
  });

  test('readers see the register without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-keys');
    await expect(page.locator('section.key-type').first()).toBeVisible();
    await expect(byTestId(page, 'key-type-add')).toHaveCount(0);
  });
});
