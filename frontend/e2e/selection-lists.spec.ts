import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Decision 130: selection lists of the contact form in the settings. */
test.describe('selection lists', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager adds a title that the contact form then offers', async ({ page }) => {
    const title = 'Dr. rer. nat.';
    await login(page, USERS.managerA, '/settings');
    await byTestId(page, 'settings-tab-lists').click();
    await expect(byTestId(page, 'entries-COUNTRY')).toContainText('Germany (DE)');

    await byTestId(page, 'title-new').fill(title);
    // Saved at once, without a separate "Save" (requirement 131).
    await byTestId(page, 'title-add').click();
    await expect(byTestId(page, 'entries-ACADEMIC_TITLE')).toContainText(title);
    await expect(page.locator('mat-snack-bar-container')).toContainText('Changes saved');

    try {
      await page.goto('/contacts');
      await byTestId(page, 'contact-create').click();
      await byTestId(page, 'contact-academic-title').click();
      await expect(page.getByRole('option', { name: title })).toBeVisible();
      await page.keyboard.press('Escape');
      await byTestId(page, 'contact-salutation').click();
      await expect(page.getByRole('option', { name: 'Diverse' })).toBeVisible();
      await page.keyboard.press('Escape');
      await byTestId(page, 'contact-nationality').click();
      // The frequent countries come first.
      await expect(page.getByRole('option').nth(1)).toHaveText('Germany');
      await page.keyboard.press('Escape');
    } finally {
      await page.goto('/settings/selection-lists');
      await byTestId(page, 'entries-ACADEMIC_TITLE')
        .locator('mat-list-item', { hasText: title })
        .getByRole('button', { name: 'Remove' })
        .click();
      await expect(byTestId(page, 'entries-ACADEMIC_TITLE')).not.toContainText(title);
      await page.reload();
      await expect(byTestId(page, 'entries-ACADEMIC_TITLE')).not.toContainText(title);
    }
  });

  test('read-only users see the lists without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/settings/selection-lists');

    await expect(byTestId(page, 'entries-ACADEMIC_TITLE')).toContainText('Dr.');
    await expect(byTestId(page, 'title-add')).toHaveCount(0);
    await expect(byTestId(page, 'title-new')).toHaveCount(0);
  });
});
