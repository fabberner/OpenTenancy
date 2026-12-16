import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { storeReadableReport } from '../e2e/support/full-text';
import { escape, forEachLanguage, shoot } from './support/shoot';
import { MORE } from '../e2e/support/more';

/** Screenshots of the full-text search (requirement 167): the passage in the search, the recognized text. */
forEachLanguage((language) => {
  test('full-text', async ({ page }) => {
    test.setTimeout(240_000);
    await login(page, USERS.managerA, '/');
    const row = await storeReadableReport(page);

    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('Wasserschaden');
    await expect(page.locator('[data-testid^="search-passage-DOCUMENT-"]').first()).toBeVisible();
    await shoot(page, language, 'search', 'full-text');
    await escape(page);

    // Requirement 194: editing is in the "⋮" menu of the row.
    await row.getByRole('button', { name: MORE }).first().click();
    await page.getByRole('menu').locator('[data-testid^="document-edit-"]').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog).toBeVisible();
    await dialog.getByTestId('document-text-panel').click();
    await expect(dialog.getByTestId('document-text-content')).toBeVisible();
    await dialog.getByTestId('document-text-copy').scrollIntoViewIfNeeded();
    await shoot(page, language, 'documents', 'text', { area: dialog });
  });
});
