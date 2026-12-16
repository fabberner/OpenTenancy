import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the section "E-invoices" of the chapter "Bills" (requirement 182): the bill dialog prefilled from
 * the demo XRechnung of Hausmeisterservice Schmidt GmbH for Lindenhof. Nothing is saved.
 */
forEachLanguage((language) => {
  test('e-invoice', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 1000 });
    await login(page, USERS.accountantA, '/accounting/bills');
    await settle(page);

    await page.getByTestId('bill-e-invoice-file').setInputFiles({
      name: 'HS-2026-1130.xml',
      mimeType: 'application/xml',
      buffer: readFileSync(join(__dirname, '..', 'e2e', 'fixtures', 'xrechnung-hausmeister.xml')),
    });
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('bill-e-invoice-summary')).toContainText('Hausmeisterservice');
    await expect(dialog.getByTestId('bill-vendor')).toHaveValue('Hausmeisterservice Schmidt GmbH');
    await expect(dialog).not.toHaveClass(/mdc-dialog--opening/);
    await dialog.locator('.e-invoice-lines summary').click();
    await shoot(page, language, 'bills', 'e-invoice', { area: dialog });
    await escape(page);
  });
});
