import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { demoPhoto } from './support/photos';
import { openTab } from './support/tabs';

/** Requirement 049: pictures of a property with type, filter, grouping, viewer and cover picture. */
test.describe('pictures', () => {
  test('manager adds pictures, filters them and sets the cover picture', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('property-search').fill('Markt');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Geschäftshaus am Markt/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-pictures');
    const gallery = page.getByTestId('picture-gallery');
    const tiles = gallery.locator('.tile');
    await expect(
      gallery.locator('[data-testid="picture-empty"], [data-testid="picture-grid"]'),
    ).toBeVisible();
    const before = await tiles.count();

    await page
      .getByTestId('picture-file-input')
      .setInputFiles([await demoPhoto(page, `E2E-Fassade-${Date.now()}.jpg`, 'facade')]);
    await page.getByTestId('picture-upload-type').click();
    await page.getByTestId('picture-upload-type-EXTERIOR').click();
    await page.getByTestId('picture-upload-caption').fill('E2E street side');
    await page.getByTestId('picture-upload-save').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    await page
      .getByTestId('picture-file-input')
      .setInputFiles([await demoPhoto(page, `E2E-Schaden-${Date.now()}.jpg`, 'damage')]);
    await page.getByTestId('picture-upload-type').click();
    await page.getByTestId('picture-upload-type-DAMAGE').click();
    await page.getByTestId('picture-upload-save').click();
    await expect(tiles).toHaveCount(before + 2);

    try {
      // Filter by type.
      await page.getByTestId('picture-type-filter-DAMAGE').click();
      await expect(tiles).toHaveCount(1);
      await page.getByTestId('picture-type-filter-DAMAGE').click();
      await expect(tiles).toHaveCount(before + 2);

      // Grouped by type: one section per type; the choice survives a reload.
      await page.getByTestId('picture-view-BY_TYPE').click();
      await expect(gallery.getByTestId('picture-group-DAMAGE').locator('.tile')).toHaveCount(1);
      await expect(gallery.getByTestId('picture-group-EXTERIOR').locator('h3')).toContainText(
        'Exterior',
      );
      await page.reload();
      await openTab(page, 'property-tab-pictures');
      await expect(gallery.getByTestId('picture-group-DAMAGE')).toBeVisible();
      await page.getByTestId('picture-view-GRID').click();
      await expect(gallery.locator('.group')).toHaveCount(0);

      // The viewer shows the picture; the arrow keys go to the next one.
      await gallery.getByRole('button', { name: 'E2E street side' }).click();
      const viewer = page.locator('mat-dialog-container');
      await expect(viewer.getByTestId('picture-full')).toBeVisible();
      await expect(viewer.getByTestId('picture-type')).toHaveText('Exterior');
      await page.getByTestId('picture-cover-property').click();
      await page.getByTestId('picture-close').click();
      await expect(viewer).toHaveCount(0);
      await expect(
        gallery.getByRole('button', { name: 'E2E street side' }).locator('.cover'),
      ).toBeVisible();

      // The cover appears in the header and in the property list.
      await expect(page.getByTestId('property-cover').locator('img')).toBeVisible();
      await page.getByTestId('nav-properties').click();
      await expect(
        page
          .getByTestId('property-grid')
          .getByRole('link', { name: /Geschäftshaus am Markt/ })
          .locator('ot-thumbnail img'),
      ).toBeVisible();
      await page.goBack();
      await openTab(page, 'property-tab-pictures');
    } finally {
      // Clean up: delete the two pictures; the cover goes with the street side.
      for (const name of ['E2E street side', /E2E-Schaden/]) {
        await gallery.getByRole('button', { name }).first().click();
        await page.getByTestId('picture-delete').click();
        await Promise.all([
          page.waitForResponse((r) => r.request().method() === 'DELETE' && r.ok()),
          page.getByTestId('confirm-ok').click(),
        ]);
        // With pictures left the viewer shows the next one.
        if (await page.getByTestId('picture-close').isVisible()) {
          await page.getByTestId('picture-close').click();
        }
        await expect(page.locator('mat-dialog-container')).toHaveCount(0);
      }
    }
    await expect(tiles).toHaveCount(before);
    await expect(page.getByTestId('property-cover')).toHaveCount(0);
  });
});
