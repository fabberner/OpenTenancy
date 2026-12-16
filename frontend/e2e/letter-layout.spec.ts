import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 055: the letter layout with image library, own HTML and preview. */
test.describe('letter layout', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** Clicks "Save" and waits for the saved layout (the "Saved" message of an earlier save may still show). */
  async function save(page: Page, status = 200) {
    const saved = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/letter-layout') && r.request().method() === 'PUT',
    );
    await byTestId(page, 'layout-save').click();
    expect((await saved).status()).toBe(status);
  }

  /** Back to the shipped layout of organization B, without the test image (also after a failed run). */
  async function cleanUp(page: Page) {
    await page.getByRole('tab', { name: 'Layout', exact: true }).click();
    if (await byTestId(page, 'layout-reset').isVisible()) {
      await byTestId(page, 'layout-reset').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'layout-reset')).toHaveCount(0);
    }
    await page.getByRole('tab', { name: 'Image library' }).click();
    if (await byTestId(page, 'image-delete-brand').isVisible()) {
      await byTestId(page, 'image-delete-brand').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'template-image-brand')).toHaveCount(0);
    }
    await page.getByRole('tab', { name: 'Layout', exact: true }).click();
  }

  test('managers see the layout of the demo organization read-only', async ({ page }) => {
    await login(page, USERS.managerA, '/settings');
    await byTestId(page, 'settings-tab-templates').click();
    await expect(byTestId(page, 'layout-read-only')).toBeVisible();
    await expect(byTestId(page, 'layout-footer-0')).toHaveValue(/Demo Hausverwaltung A GmbH/);
    await expect(byTestId(page, 'layout-footer-0')).toBeDisabled();
    await expect(byTestId(page, 'layout-save')).toHaveCount(0);
    await page.getByRole('tab', { name: 'Image library' }).click();
    await expect(byTestId(page, 'template-image-logo')).toContainText('${images.logo}');
    await expect(byTestId(page, 'image-delete-logo')).toHaveCount(0);
  });

  test('an administrator adds a logo, designs the footer, previews, checks own HTML and resets', async ({
    page,
  }) => {
    await login(page, USERS.adminB, '/settings/letter-layout');
    await expect(byTestId(page, 'layout-preview-page-0')).toBeVisible();
    await cleanUp(page);

    // Image library: a PNG is added under a name.
    await page.getByRole('tab', { name: 'Image library' }).click();
    await byTestId(page, 'image-upload-name').fill('brand');
    await byTestId(page, 'image-upload-file').setInputFiles({
      name: 'brand.png',
      mimeType: 'image/png',
      buffer: Buffer.from(
        'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
        'base64',
      ),
    });
    await expect(byTestId(page, 'template-image-brand')).toContainText('${images.brand}');

    await page.getByRole('tab', { name: 'Layout', exact: true }).click();
    await byTestId(page, 'layout-logo').click();
    await page.getByRole('option', { name: 'brand' }).click();
    await byTestId(page, 'layout-footer-0').fill('Demo Landlord B\nBirkenweg 1\n20095 Hamburg');
    await byTestId(page, 'layout-fold-marks').getByRole('checkbox').check();
    await save(page);
    await expect(byTestId(page, 'layout-reset')).toBeVisible();
    await expect(byTestId(page, 'layout-preview-page-0')).toBeVisible();

    // Advanced: own letterhead HTML is checked while typing.
    await page.getByRole('tab', { name: 'Advanced (HTML and CSS)' }).click();
    await byTestId(page, 'layout-customize-letterhead').click();
    const editor = byTestId(page, 'layout-letterhead-html');
    await expect(editor).toContainText('layout.logo');
    await editor.fill('<div class="head">\n  <p th:utext="${layout.name}">x</p>\n</div>');
    await expect(byTestId(page, 'layout-errors')).toContainText('1 error');
    await expect(page.locator('.cm-lintRange-error').first()).toBeVisible();
    await save(page, 400);
    await expect(byTestId(page, 'layout-errors')).toBeVisible();
    await byTestId(page, 'layout-use-form-letterhead').click();
    await expect(byTestId(page, 'layout-errors')).toHaveCount(0);
    await save(page);
    await cleanUp(page);
  });
});
