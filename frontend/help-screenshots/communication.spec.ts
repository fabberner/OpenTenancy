import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/**
 * Requirement 093: the note dialog and the timeline of Jonas Schulz (demo note of changeset 0105). The note of the
 * screenshot is deleted again at the end.
 */
forEachLanguage((language) => {
  test('communication', async ({ page }) => {
    const subject = language === 'de' ? 'Rückruf wegen Heizung' : 'Call back about the heating';
    await login(page, USERS.managerA, '/contacts');
    await settle(page);
    await page.getByTestId('contact-search').fill('Schulz, Jonas');
    await expect(async () => {
      await page
        .getByRole('row', { name: /Schulz, Jonas/ })
        .first()
        .click({ timeout: 2000 });
      await expect(page.getByTestId('contact-title')).toHaveText('Schulz, Jonas', {
        timeout: 2000,
      });
    }).toPass({ timeout: 20_000 });
    await openTab(page, 'contact-tab-communication');
    const section = page.getByTestId('communication-section');
    await expect(section).toContainText('Heizung in der Wohnung bleibt kalt');

    const dialog = await openDialog(page, page.getByTestId('note-add'));
    await page.getByTestId('note-kind').click();
    await page.getByTestId('note-kind-CALL').click();
    await dialog.getByRole('radio', { name: language === 'de' ? 'ausgehend' : 'outgoing' }).click();
    await page.getByTestId('note-subject').fill(subject);
    await page
      .getByTestId('note-body')
      .fill(
        language === 'de'
          ? 'Herrn Schulz zurückgerufen: Der Heizungsbauer kommt am Donnerstag zwischen 8 und 10 Uhr.'
          : 'Called Mr Schulz back: the heating engineer comes on Thursday between 8 and 10.',
      );
    await expect(page.getByTestId('note-proposals')).toContainText('Wohnanlage Lindenhof');
    await page.getByTestId('note-proposals').locator('mat-chip').first().click();
    await page.setViewportSize({ width: 1280, height: 1200 });
    await dialog.locator('mat-dialog-content').evaluate((element) => element.scrollTo(0, 0));
    await shoot(page, language, 'communication', 'note', { area: dialog });
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.getByTestId('note-save').click();
    await expect(dialog).toHaveCount(0);
    await expect(section).toContainText(subject);

    await shoot(page, language, 'communication', 'timeline', { area: section });

    // Requirement 125: the note pinned, on the card of the overview.
    const entry = section.locator('li', { hasText: subject });
    await entry.locator('[data-testid^="note-pin-"]').click();
    await expect(entry.locator('[data-testid^="note-pin-"]')).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    await openTab(page, 'contact-tab-overview');
    const card = page.getByTestId('notes-card');
    await expect(card.locator('li.pinned')).toContainText(subject);
    await card.scrollIntoViewIfNeeded();
    await shoot(page, language, 'communication', 'notes-card', { area: card });
    await openTab(page, 'contact-tab-communication');

    await entry.locator('[data-testid^="note-delete-"]').click();
    await page.getByTestId('confirm-ok').click();
    await expect(section).not.toContainText(subject);
  });
});
