import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { uniqueName } from './support/names';
import { moreAction, rowAction } from './support/more';

/** Requirement 004: owners of properties and units with share and period. */
test.describe('ownerships', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function addOwnership(page: Page, owner: string, numerator: string, denominator: string) {
    await byTestId(page, 'ownership-add').click();
    await byTestId(page, 'ownership-owner').fill(owner);
    await page.getByRole('option', { name: owner }).click();
    await byTestId(page, 'ownership-share-numerator').fill(numerator);
    await byTestId(page, 'ownership-share-denominator').fill(denominator);
    await byTestId(page, 'ownership-save').click();
  }

  test('manager records an owner, sees the share warning and cannot delete an owner in use', async ({
    page,
  }) => {
    const stamp = Date.now();
    const owner = uniqueName('Eigentümer');
    const propertyName = `E2E Ownership ${stamp}`;
    await login(page, USERS.managerA, '/contacts');

    await byTestId(page, 'contact-create').click();
    await byTestId(page, 'contact-last-name').fill(owner);
    await byTestId(page, 'contact-save').click();
    await expect(byTestId(page, 'contact-title')).toHaveText(owner);
    const contactUrl = page.url();

    await page.goto('/properties');
    await page.getByTestId('property-view-list').click();
    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(propertyName);
    await byTestId(page, 'address-street').fill('Teststraße');
    await byTestId(page, 'address-house-number').fill('3');
    await byTestId(page, 'address-zip-code').fill('10115');
    await byTestId(page, 'address-city').fill('Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'property-title')).toHaveText(propertyName);
    await openTab(page, 'property-tab-owners');
    const propertyUrl = page.url();
    const ownerRow = () => byTestId(page, 'ownership-table').getByRole('row', { name: owner });

    try {
      // Half of the property: the shares do not add up to 1/1.
      await addOwnership(page, owner, '1', '2');
      await expect(ownerRow()).toContainText('Whole property');
      await expect(ownerRow()).toContainText('1/2');
      await expect(byTestId(page, 'share-warning-property')).toContainText('add up to 1/2');

      // The same owner and scope in an overlapping period is rejected.
      await addOwnership(page, owner, '1', '2');
      await expect(byTestId(page, 'ownership-valid-from-error')).toContainText(
        'overlapping period',
      );
      await page.getByRole('button', { name: 'Cancel' }).click();
      // The changed dialog asks before it closes (requirement 138).
      await page.getByTestId('confirm-ok').click();

      // The whole property: the warning disappears.
      await ownerRow().getByRole('button', { name: 'Edit' }).click();
      await byTestId(page, 'ownership-share-denominator').fill('1');
      await byTestId(page, 'ownership-save').click();
      await expect(ownerRow()).toContainText('1/1');
      await expect(byTestId(page, 'share-warning-property')).toHaveCount(0);

      // The contact shows what it owns and cannot be deleted while it owns something.
      await ownerRow().getByRole('link', { name: owner }).click();
      await openTab(page, 'contact-tab-relations');
      await expect(byTestId(page, 'ownership-section')).toContainText(propertyName);
      await (await moreAction(page, 'contact-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page.getByText('still in use')).toBeVisible();
    } finally {
      await page.goto(propertyUrl);
      await expect(byTestId(page, 'property-title')).toHaveText(propertyName);
      if ((await ownerRow().count()) > 0) {
        await rowAction(page, ownerRow(), 'Delete');
        const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
        await byTestId(page, 'confirm-ok').click();
        expect((await deleted).status()).toBe(204);
        await expect(ownerRow()).toHaveCount(0);
      }
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/properties$/);

      await page.goto(contactUrl);
      await (await moreAction(page, 'contact-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/contacts$/);
    }
  });

  test('accountant sees the demo owners without actions', async ({ page }) => {
    await login(page, USERS.accountantA, '/properties');

    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-owners');
    const owners = byTestId(page, 'ownership-table');
    await expect(owners).toContainText('Mustermann, Max');
    await expect(owners).toContainText('Musterfrau, Erika');
    await expect(byTestId(page, 'share-warning-property')).toHaveCount(0);
    await expect(byTestId(page, 'ownership-add')).toHaveCount(0);

    // Units with different owners, the former owner after the current ones.
    await byTestId(page, 'back-to-list').click();
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Altbau Gartenstraße/ })
      .click();
    await openTab(page, 'property-tab-owners');
    await expect(owners.getByRole('row').nth(1)).toContainText('Beispiel, Kim');
    await expect(owners.getByRole('row').last()).toContainText('Former');

    await owners.getByRole('link', { name: 'Musterfrau, Erika' }).click();
    await openTab(page, 'contact-tab-relations');
    await expect(byTestId(page, 'ownership-section')).toContainText('Altbau Gartenstraße');
  });
});
