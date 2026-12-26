import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { MORE } from './support/more';

/** Requirement 047: new document types, validity and WBS details. */
test.describe('document types', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);
  const pdf = (name: string) => ({
    name,
    mimeType: 'application/pdf',
    buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
  });

  test('manager records a WBS with its details on a contact', async ({ page }) => {
    const fileName = `E2E-WBS-${Date.now()}.pdf`;
    await login(page, USERS.managerA, '/contacts');
    await byTestId(page, 'contact-search').fill('Neumann');
    await page.getByRole('row', { name: /Neumann, Lena/ }).click();
    await openTab(page, 'contact-tab-documents');

    await byTestId(page, 'document-add').click();
    await byTestId(page, 'document-file-input').setInputFiles([pdf(fileName)]);
    await byTestId(page, 'document-category').click();
    await byTestId(page, 'document-category-HOUSING_ENTITLEMENT').click();
    await byTestId(page, 'document-upload').click();
    const row = byTestId(page, 'document-table').getByRole('row', { name: new RegExp(fileName) });
    await expect(row).toContainText('Housing entitlement certificate (WBS)');

    try {
      await row.getByRole('button', { name: MORE }).first().click();
      await page.getByRole('menu').locator('[data-testid^="document-wbs-"]').click();
      await byTestId(page, 'wbs-authority').fill('Bezirksamt Mitte');
      await byTestId(page, 'wbs-valid').fill('31/12/2030');
      await byTestId(page, 'wbs-household').fill('2');
      await byTestId(page, 'wbs-rooms').fill('2.5');
      await byTestId(page, 'wbs-area').fill('60');
      await byTestId(page, 'wbs-type').fill('WBS 140');
      await byTestId(page, 'wbs-save').click();
      await expect(row).toContainText('valid until 31/12/2030');

      // The details are kept.
      await row.getByRole('button', { name: MORE }).first().click();
      await page.getByRole('menu').locator('[data-testid^="document-wbs-"]').click();
      await expect(byTestId(page, 'wbs-household')).toHaveValue('2');
      await page.keyboard.press('Escape');
    } finally {
      // Requirement 194: in the "⋮" menu of the row.
      await row.getByRole('button', { name: MORE }).first().click();
      await page.getByRole('menu').locator('[data-testid^="document-delete-"]').click();
      // The table is hidden from roles while the dialog closes, so the row alone does not show the deletion.
      const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'confirm-ok').click();
      expect((await deleted).status()).toBe(204);
      await expect(row).toHaveCount(0);
    }
  });

  test('a WBS cannot be uploaded on a property; an energy certificate shows its validity', async ({
    page,
  }) => {
    const fileName = `E2E-Energieausweis-${Date.now()}.pdf`;
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-documents');

    await byTestId(page, 'document-add').click();
    await byTestId(page, 'document-category').click();
    await expect(byTestId(page, 'document-category-HOUSING_ENTITLEMENT')).toHaveCount(0);
    await byTestId(page, 'document-category-ENERGY_CERTIFICATE').click();
    await byTestId(page, 'document-file-input').setInputFiles([pdf(fileName)]);
    await byTestId(page, 'document-valid-until').fill('30/06/2035');
    await byTestId(page, 'document-upload').click();
    const row = byTestId(page, 'document-table').getByRole('row', { name: new RegExp(fileName) });
    await expect(row).toContainText('Energy certificate');
    await expect(row).toContainText('valid until 30/06/2035');

    // Requirement 194: in the "⋮" menu of the row.
    await row.getByRole('button', { name: MORE }).first().click();
    await page.getByRole('menu').locator('[data-testid^="document-delete-"]').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(row).toHaveCount(0);
  });
});
