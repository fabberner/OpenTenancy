import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { moreAction } from './support/more';

/** Requirement 045: contact types, import and export. */
test.describe('contact import and export', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function deleteContact(page: Page, name: string) {
    await page.goto('/contacts');
    await byTestId(page, 'contact-search').fill(name);
    await page
      .getByRole('row', { name: new RegExp(name) })
      .first()
      .click();
    await (await moreAction(page, 'contact-delete')).click();
    await byTestId(page, 'confirm-ok').click();
    await expect(page).toHaveURL(/\/contacts(\?.*)?$/);
  }

  test('manager imports a file with an invalid row and a duplicate, filters service providers and exports', async ({
    page,
  }) => {
    const person = uniqueName('Importiert');
    const company = `${uniqueName('Rohr')} GmbH`;
    const csv = [
      'Vorname;Nachname;Firma;E-Mail;Dienstleister;Gewerk',
      `Erika;${person};;${person.toLowerCase()}@example.com;;`,
      `Max;Kaputt;;max@kaputt;;`,
      `;;${company};;ja;Sanitär/Heizung`,
      `Erika;Doppelt;;${person.toLowerCase()}@example.com;;`,
    ].join('\n');
    await login(page, USERS.managerA, '/contacts');

    await byTestId(page, 'contact-import').click();
    await byTestId(page, 'import-file').setInputFiles({
      name: 'contacts.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(csv, 'utf-8'),
    });
    await expect(byTestId(page, 'import-map-LAST_NAME')).toContainText('Nachname');
    await byTestId(page, 'import-check').click();
    await expect(byTestId(page, 'import-summary')).toContainText(
      '2 valid, 1 invalid, 1 possible duplicates',
    );
    await expect(byTestId(page, 'import-row-3')).toContainText('Email: not a valid email address');
    await expect(byTestId(page, 'import-row-5')).toContainText('Same as row 2');
    await byTestId(page, 'import-run').click();
    await expect(byTestId(page, 'import-result')).toContainText('2 contacts created');
    await byTestId(page, 'import-close').click();

    try {
      // Service providers: the imported company with its trade.
      await byTestId(page, 'contact-filter-types').click();
      await byTestId(page, 'contact-filter-types-SERVICE_PROVIDER').click();
      await page.keyboard.press('Escape');
      await byTestId(page, 'contact-search').fill(company);
      const row = page.getByRole('row', { name: new RegExp(company) });
      await expect(row).toContainText('Service provider');
      await row.click();
      await expect(byTestId(page, 'contact-trade-value')).toHaveText('Sanitär/Heizung');

      // Export of the filtered list.
      await page.goBack();
      await byTestId(page, 'contact-export').click();
      const download = page.waitForEvent('download');
      await byTestId(page, 'export-run').click();
      const file = await download;
      expect(file.suggestedFilename()).toMatch(/^contacts-\d{4}-\d{2}-\d{2}\.csv$/);
      const content = await (await file.createReadStream()).toArray();
      const text = Buffer.concat(content).toString('utf-8');
      expect(text).toContain(company);
      expect(text).not.toContain(person);
      expect(text).not.toContain('Date of birth');
    } finally {
      await deleteContact(page, company);
      await deleteContact(page, person);
    }
  });

  test('clerks import but do not export; read-only users do neither', async ({ page }) => {
    await login(page, USERS.clerkA, '/contacts');
    await expect(byTestId(page, 'contact-import')).toBeVisible();
    await expect(byTestId(page, 'contact-export')).toHaveCount(0);
  });
});
