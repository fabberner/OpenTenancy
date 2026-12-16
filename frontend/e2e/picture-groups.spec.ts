import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { noTourState } from './support/no-tour';
import { demoPhoto } from './support/photos';
import { openTab } from './support/tabs';

/**
 * Requirement 095: a manager groups a before and an after picture of "Ahornweg 5", compares them and shows the group
 * to the owners; owner.a sees it in the owner portal; deleting the group keeps the pictures.
 */
test.describe('picture groups', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function upload(page: Page, name: string, kind: 'facade' | 'damage') {
    await byTestId(page, 'picture-file-input').setInputFiles([await demoPhoto(page, name, kind)]);
    await byTestId(page, 'picture-upload-save').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  }

  async function addToGroup(page: Page, groupId: string, fileName: string, phase: string) {
    await byTestId(page, `picture-group-pick-${groupId}`).click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('picture-pick-phase').click();
    await page.getByTestId(`picture-pick-phase-${phase}`).click();
    await dialog.locator('mat-checkbox', { hasText: fileName }).locator('input').check();
    await dialog.getByTestId('picture-pick-save').click();
    await expect(dialog).toHaveCount(0);
  }

  test('a manager groups before and after pictures and shows them to the owners', async ({
    page,
    browser,
    baseURL,
  }) => {
    const title = uniqueName('Treppenhaus');
    const before = `${uniqueName('vorher')}.jpg`;
    const after = `${uniqueName('nachher')}.jpg`;
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-view-list').click();
    await byTestId(page, 'property-search').fill('Ahornweg');
    await expect(async () => {
      await page.getByRole('row', { name: /Ahornweg 5/ }).click({ timeout: 2000 });
      await expect(page).toHaveURL(/\/properties\/\d+$/, { timeout: 2000 });
    }).toPass({ timeout: 20_000 });
    await openTab(page, 'property-tab-pictures');
    await upload(page, before, 'damage');
    await upload(page, after, 'facade');

    await byTestId(page, 'picture-view-BY_GROUP').click();
    await byTestId(page, 'picture-group-add').click();
    await byTestId(page, 'picture-group-title').fill(title);
    await byTestId(page, 'picture-group-from').fill('2026-11-02');
    await byTestId(page, 'picture-group-to').fill('2026-11-13');
    await byTestId(page, 'picture-group-description').fill('Wände gestrichen, Geländer erneuert');
    await byTestId(page, 'picture-group-portal').locator('input').check();
    await byTestId(page, 'picture-group-save').click();
    const section = page.locator('[data-testid^="picture-group-section-"]', { hasText: title });
    await expect(section).toContainText('02/11/2026 – 13/11/2026');
    const groupId = (await section.getAttribute('data-testid'))!.replace(
      'picture-group-section-',
      '',
    );

    try {
      await addToGroup(page, groupId, before, 'BEFORE');
      await addToGroup(page, groupId, after, 'AFTER');
      await expect(section.locator('.tile')).toHaveCount(2);
      await expect(section).toContainText('Before');
      await expect(section).toContainText('After');

      await byTestId(page, `picture-group-compare-${groupId}`).click();
      await expect(byTestId(page, 'picture-compare').locator('img')).toHaveCount(2);
      await page.keyboard.press('Escape');

      // The owner sees the group in the portal.
      const owner = await (
        await browser.newContext({ storageState: noTourState(baseURL!) })
      ).newPage();
      await login(owner, USERS.ownerA, '/portal/ownership');
      const portalGroup = byTestId(owner, 'portal-picture-groups').locator('article', {
        hasText: title,
      });
      await expect(portalGroup).toContainText('Wände gestrichen');
      await expect(portalGroup.locator('img')).toHaveCount(2);
      await owner.context().close();
    } finally {
      await byTestId(page, `picture-group-delete-${groupId}`).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(section).toHaveCount(0);
      // The pictures stay without group; then they are deleted too.
      await expect(byTestId(page, 'picture-group-section-none')).toContainText('(');
      await byTestId(page, 'picture-view-GRID').click();
      for (const name of [before, after]) {
        await page.getByTestId('picture-gallery').getByRole('button', { name }).first().click();
        await byTestId(page, 'picture-delete').click();
        await Promise.all([
          page.waitForResponse((r) => r.request().method() === 'DELETE' && r.ok()),
          byTestId(page, 'confirm-ok').click(),
        ]);
        if (await byTestId(page, 'picture-close').isVisible()) {
          await byTestId(page, 'picture-close').click();
        }
        await expect(page.locator('mat-dialog-container')).toHaveCount(0);
      }
    }
  });
});
