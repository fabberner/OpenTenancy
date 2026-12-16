import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { moreAction, rowAction } from './support/more';

/** Requirement 005: documents of properties, units and contacts. */
test.describe('documents', { tag: '@core' }, () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);
  const pdf = (name: string) => ({
    name,
    mimeType: 'application/pdf',
    buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
  });

  test('manager uploads, opens and deletes a document; a property with documents cannot be deleted', async ({
    page,
  }) => {
    const stamp = Date.now();
    const propertyName = `E2E Documents ${stamp}`;
    const fileName = `E2E-Grundriss-${stamp}.pdf`;
    await login(page, USERS.managerA, '/properties');

    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(propertyName);
    await byTestId(page, 'address-street').fill('Teststraße');
    await byTestId(page, 'address-house-number').fill('5');
    await byTestId(page, 'address-zip-code').fill('10115');
    await byTestId(page, 'address-city').fill('Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'property-title')).toHaveText(propertyName);
    await openTab(page, 'property-tab-documents');
    await expect(page).toHaveURL(/tab=documents/);
    const propertyUrl = page.url();
    const documentRow = () => byTestId(page, 'document-table').getByRole('row', { name: fileName });
    let uploaded = false;

    try {
      await byTestId(page, 'document-add').click();
      await byTestId(page, 'document-file-input').setInputFiles([
        pdf(fileName),
        { name: 'tool.exe', mimeType: 'application/octet-stream', buffer: Buffer.from('MZ') },
      ]);
      await expect(byTestId(page, 'document-file-error-1')).toContainText('not allowed');
      await byTestId(page, 'document-file-1').getByRole('button', { name: 'Remove file' }).click();
      await byTestId(page, 'document-category').click();
      await byTestId(page, 'document-category-PLAN').click();
      await byTestId(page, 'document-upload').click();

      await expect(documentRow()).toContainText('Plan');
      uploaded = true;
      await expect(documentRow()).toContainText('Whole property');

      // PDFs open in a new tab; the content is loaded with the user's token. Headless Chromium
      // downloads PDFs instead of showing them, so the tab itself is not inspected.
      const popup = page.waitForEvent('popup');
      const content = page.waitForResponse((r) =>
        /\/api\/v1\/documents\/\d+\/content$/.test(r.url()),
      );
      await documentRow().getByRole('button', { name: fileName }).click();
      expect((await content).status()).toBe(200);
      expect(await (await content).body()).toEqual(pdf(fileName).buffer);
      await (await popup).close();

      // The document list of the menu finds it and leads back to the property.
      await byTestId(page, 'nav-documents').click();
      await byTestId(page, 'document-search').fill(fileName);
      const listed = byTestId(page, 'document-table').getByRole('row', { name: fileName });
      await expect(listed).toHaveCount(1);
      await listed.getByRole('link', { name: propertyName }).click();
      await expect(byTestId(page, 'property-title')).toHaveText(propertyName);

      // A property with documents cannot be deleted.
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page.getByText('still has documents')).toBeVisible();
    } finally {
      await page.goto(propertyUrl);
      await expect(byTestId(page, 'property-title')).toHaveText(propertyName);
      if (uploaded) {
        await rowAction(page, documentRow(), 'Delete');
        const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
        await byTestId(page, 'confirm-ok').click();
        expect((await deleted).status()).toBe(204);
        await expect(documentRow()).toHaveCount(0);
      }
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/properties$/);
    }
  });

  test('accountant sees property documents without actions and no contact documents', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/properties');

    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-documents');
    await expect(byTestId(page, 'document-section')).toBeVisible();
    await expect(byTestId(page, 'document-add')).toHaveCount(0);

    await openTab(page, 'property-tab-owners');
    await byTestId(page, 'ownership-table')
      .getByRole('link', { name: 'Musterfrau, Erika' })
      .click();
    await openTab(page, 'contact-tab-relations');
    await expect(byTestId(page, 'ownership-section')).toBeVisible();
    await expect(page.locator('[data-tab-classes~="contact-tab-documents"]')).toHaveCount(0);
  });
});
