import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { MORE } from '../e2e/support/more';
import { noTourState } from '../e2e/support/no-tour';
import { demoPhoto } from '../e2e/support/photos';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Requirement 095: a group of "Ahornweg 5" with a before and an after picture, shown to the owners, and linked to a
 * ticket whose photo shows under "From the ticket". The group and the pictures are deleted again at the end; the
 * ticket (the demo data have none for "Ahornweg 5", and tickets cannot be deleted) is closed as done.
 */
forEachLanguage((language) => {
  test('picture-groups', async ({ page, browser, baseURL }) => {
    const de = language === 'de';
    const title = de ? 'Anstrich Treppenhaus' : 'Staircase painting';
    const names = [`treppenhaus-vorher-${language}.jpg`, `treppenhaus-nachher-${language}.jpg`];
    const ticketTitle = de ? 'Wasserfleck im Treppenhaus' : 'Water stain in the staircase';
    const ticketPhoto = `wasserfleck-${language}.jpg`;
    await login(page, USERS.managerA, '/tickets');
    await page.getByTestId('ticket-add').click();
    await page.getByTestId('ticket-title').fill(ticketTitle);
    // The dialog may still be opening: open the list until "Ahornweg 5" can be chosen.
    await expect(async () => {
      if ((await page.getByRole('listbox').count()) === 0) {
        await page.getByTestId('ticket-property').click({ timeout: 2000 });
      }
      await page.getByRole('option', { name: 'Ahornweg 5' }).click({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await page.getByTestId('ticket-save').click();
    await expect(page.getByTestId('ticket-heading')).toContainText(ticketTitle);
    const ticketUrl = page.url();
    await page.getByTestId('document-add').click();
    await page
      .getByTestId('document-file-input')
      .setInputFiles([await demoPhoto(page, ticketPhoto, 'damage', 30)]);
    await page.getByTestId('document-upload').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    await page.goto('/properties');
    await page.getByTestId('property-search').fill('Ahornweg');
    // The list renders again after the search; click until the property opens.
    await expect(async () => {
      await page
        .getByTestId('property-grid')
        .getByRole('link', { name: /Ahornweg 5/ })
        .click({ timeout: 2000 });
      await expect(page).toHaveURL(/\/properties\/\d+$/, { timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await openTab(page, 'property-tab-pictures');
    for (const [index, name] of names.entries()) {
      await page
        .getByTestId('picture-file-input')
        .setInputFiles([await demoPhoto(page, name, index === 0 ? 'damage' : 'facade')]);
      await page.getByTestId('picture-upload-save').click();
      await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    }

    await page.getByTestId('picture-view-BY_GROUP').click();
    await page.getByTestId('picture-group-add').click();
    await page.getByTestId('picture-group-title').fill(title);
    await page.getByTestId('picture-group-from').fill('2026-11-02');
    await page.getByTestId('picture-group-to').fill('2026-11-13');
    await page
      .getByTestId('picture-group-description')
      .fill(de ? 'Wände gestrichen, Geländer erneuert.' : 'Walls painted, handrail renewed.');
    await page.getByTestId('picture-group-ticket').click();
    await page.getByRole('option', { name: new RegExp(ticketTitle) }).click();
    await page.getByTestId('picture-group-portal').locator('input').check();
    await page.getByTestId('picture-group-save').click();
    const section = page.locator('[data-testid^="picture-group-section-"]', { hasText: title });
    await expect(section).toBeVisible();
    const groupId = (await section.getAttribute('data-testid'))!.replace(
      'picture-group-section-',
      '',
    );
    for (const [index, name] of names.entries()) {
      await page.getByTestId(`picture-group-pick-${groupId}`).click();
      const dialog = page.locator('mat-dialog-container');
      await dialog.getByTestId('picture-pick-phase').click();
      await page.getByTestId(`picture-pick-phase-${index === 0 ? 'BEFORE' : 'AFTER'}`).click();
      await dialog.locator('mat-checkbox', { hasText: name }).locator('input').check();
      await dialog.getByTestId('picture-pick-save').click();
      await expect(dialog).toHaveCount(0);
    }
    // Two own pictures and the photo "From the ticket".
    await expect(section.locator('img')).toHaveCount(3);
    await expect(
      section.locator(`[data-testid="picture-group-ticket-pictures-${groupId}"]`),
    ).toBeVisible();
    await settle(page);
    await shoot(page, language, 'properties', 'picture-groups', { area: section });

    try {
      const context = await browser.newContext({
        locale: de ? 'de-DE' : 'en-US',
        storageState: noTourState(baseURL!),
      });
      await context.addInitScript((value) => {
        try {
          localStorage.setItem('ot.language', value);
        } catch {
          // The login page of another origin may not allow storage.
        }
      }, language);
      const owner = await context.newPage();
      await login(owner, USERS.ownerA, '/portal/ownership');
      const groups = owner.getByTestId('portal-picture-groups');
      await expect(groups.locator('article', { hasText: title }).locator('img')).toHaveCount(2);
      await shoot(owner, language, 'portal-owner', 'picture-groups', {
        area: groups.locator('article', { hasText: title }),
        mobile: true,
      });
      await context.close();
    } finally {
      await page.getByTestId(`picture-group-delete-${groupId}`).click();
      await page.getByTestId('confirm-ok').click();
      await expect(section).toHaveCount(0);
      await page.getByTestId('picture-view-GRID').click();
      for (const name of names) {
        await page.getByTestId('picture-gallery').getByRole('button', { name }).first().click();
        await page.getByTestId('picture-delete').click();
        await Promise.all([
          page.waitForResponse((r) => r.request().method() === 'DELETE' && r.ok()),
          page.getByTestId('confirm-ok').click(),
        ]);
        if (await page.getByTestId('picture-close').isVisible()) {
          await page.getByTestId('picture-close').click();
        }
        await expect(page.locator('mat-dialog-container')).toHaveCount(0);
      }
      await page.goto(ticketUrl);
      const photoRow = page
        .getByTestId('document-section')
        .getByRole('row', { name: new RegExp(ticketPhoto) });
      await photoRow.getByRole('button', { name: MORE }).first().click();
      await page.getByRole('menu').locator('[data-testid^="document-delete-"]').click();
      await page.getByTestId('confirm-ok').click();
      await expect(photoRow).toHaveCount(0);
      await page.getByTestId('ticket-status-menu').click();
      await page.getByTestId('ticket-status-DONE').click();
      await page.getByTestId('ticket-status-save').click();
      await expect(page.getByTestId('ticket-status')).toHaveText(de ? 'Erledigt' : 'Done');
    }
  });
});
