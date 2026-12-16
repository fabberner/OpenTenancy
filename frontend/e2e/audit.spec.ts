import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { moreAction } from './support/more';

/** Requirement 025: the history of a record and the audit log, for administrators only. */
test.describe('audit log', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('admin sees old and new value of a change in the history and the log', async ({ page }) => {
    const name = `E2E Audit ${Date.now()}`;
    await login(page, USERS.adminA, '/properties');
    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(name);
    await byTestId(page, 'address-street').fill('Teststraße');
    await byTestId(page, 'address-house-number').fill('3');
    await byTestId(page, 'address-zip-code').fill('10115');
    await byTestId(page, 'address-city').fill('Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'property-title')).toHaveText(name);
    const propertyUrl = page.url();

    try {
      await byTestId(page, 'property-edit').click();
      await byTestId(page, 'property-name').fill(`${name} Nord`);
      await byTestId(page, 'property-save').click();
      await expect(byTestId(page, 'property-title')).toHaveText(`${name} Nord`);

      // Requirement 123: the history opens from the change info line as a panel.
      await byTestId(page, 'history-open').click();
      const history = byTestId(page, 'history');
      await expect(history).toContainText('changed');
      await expect(history).toContainText(name);
      await expect(history).toContainText(`${name} Nord`);
      await expect(history).toContainText('created');

      // Requirement 124: the field in words, and undo of the rename.
      await expect(history).toContainText('Name');
      await expect(history).not.toContainText('property id');
      await history.locator('[data-testid^="audit-undo-"]').first().click();
      await byTestId(page, 'confirm-ok').click();
      await expect(history).toContainText('undone');
      // Requirement 132: the rename says it was undone and offers no second undo.
      const undone = history.locator('[data-testid^="audit-undone-"]');
      await expect(undone).toHaveCount(1);
      await expect(undone).toContainText('Undone by Alice Admin');
      await expect(history.locator('[data-testid^="audit-undo-"]')).toHaveCount(1);
      await byTestId(page, 'history-close').click();
      await expect(byTestId(page, 'property-title')).toHaveText(name);

      await page.goto('/settings/audit-log');
      await expect(byTestId(page, 'audit-entries')).toContainText(name);
    } finally {
      await page.goto(propertyUrl);
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/properties$/);
    }
  });

  test('managers read the history; other staff see only who changed a record last', async ({
    page,
    browser,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await expect(byTestId(page, 'change-info')).toBeVisible();
    await byTestId(page, 'history-open').click();
    await expect(byTestId(page, 'history')).toContainText('created');
    await byTestId(page, 'history-close').click();
    await page.goto('/settings');
    await expect(byTestId(page, 'settings-tab-operation')).toBeVisible();

    const reader = await (await browser.newContext()).newPage();
    await login(reader, USERS.readerA, '/properties');
    await reader
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await expect(byTestId(reader, 'change-info')).toContainText(/changed by/i);
    await expect(byTestId(reader, 'history-open')).toHaveCount(0);
    await reader.goto('/settings');
    await expect(byTestId(reader, 'settings-tab-operation')).toHaveCount(0);
    await reader.context().close();
  });
});
