import { readFileSync } from 'node:fs';
import { join } from 'node:path';

import { Page, expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { USERS, login } from './support/login';

/** The demo XRechnung of Hausmeisterservice Schmidt GmbH for Lindenhof, with its own invoice number. */
function demoInvoice(invoiceNumber: string): Buffer {
  const xml = readFileSync(join(__dirname, 'fixtures', 'xrechnung-hausmeister.xml'), 'utf8');
  return Buffer.from(
    xml.replace('<ram:ID>HS-2026-1130</ram:ID>', `<ram:ID>${invoiceNumber}</ram:ID>`),
  );
}

/** Requirement 182: an XRechnung is read, the proposal checked and the bill saved with a readable view. */
test.describe('E-invoices', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant reads an XRechnung, checks the proposal and saves the bill', async ({
    page,
  }) => {
    const invoiceNumber = `XR-${Date.now()}`;
    await login(page, USERS.accountantA, '/accounting/bills');

    await byTestId(page, 'bill-e-invoice-file').setInputFiles({
      name: `${invoiceNumber}.xml`,
      mimeType: 'application/xml',
      buffer: demoInvoice(invoiceNumber),
    });
    const summary = byTestId(page, 'bill-e-invoice-summary');
    await expect(summary).toContainText('Hausmeisterservice Schmidt GmbH');
    await expect(summary).toContainText('€321.30');
    // Vendor by its IBAN or VAT ID, property by the place of service, cost type by the cleaning contract.
    await expect(byTestId(page, 'bill-vendor')).toHaveValue('Hausmeisterservice Schmidt GmbH');
    await expect(byTestId(page, 'bill-property')).toContainText('Wohnanlage Lindenhof');
    await expect(byTestId(page, 'bill-cost-type')).toContainText(/cleaning|reinigung/i);
    await expect(byTestId(page, 'bill-invoice-number')).toHaveValue(invoiceNumber);
    await expect(byTestId(page, 'bill-gross')).toHaveValue('321.3');
    await expect(byTestId(page, 'bill-labor')).toHaveValue('107.1');
    await expect(byTestId(page, 'bill-file-name')).toContainText(`${invoiceNumber}.xml`);
    await expect(page.locator('[data-testid^="bill-e-invoice-warning-"]')).toHaveCount(0);

    const attached = page.waitForResponse(
      (r) => r.url().includes('/document') && r.request().method() === 'POST',
    );
    await byTestId(page, 'bill-save').click();
    const saved = await attached;
    expect(saved.status()).toBe(200);

    // The XML stays the original; the bill links the readable PDF view.
    const listed = page.waitForResponse(
      (r) => r.url().includes('/api/v1/bills?') && r.url().includes(invoiceNumber),
    );
    await byTestId(page, 'bill-search').fill(invoiceNumber);
    await listed;
    const row = byTestId(page, 'bills').getByRole('row', { name: new RegExp(invoiceNumber) });
    await expect(row).toContainText('€321.30');
    await expect(row).toContainText('of which labour €107.10');

    // Reading the same file again finds the recorded bill.
    await byTestId(page, 'bill-e-invoice-file').setInputFiles({
      name: `${invoiceNumber}.xml`,
      mimeType: 'application/xml',
      buffer: demoInvoice(invoiceNumber),
    });
    await expect(byTestId(page, 'bill-e-invoice-duplicate')).toBeVisible();

    // Voided again: the last bill of the vendor proposes the cost type elsewhere (paperless.spec.ts).
    const bill = `/api/v1/bills/${/\/bills\/(\d+)\/document/.exec(saved.url())![1]}`;
    const { version } = await callApiJson<{ version: number }>(page, 'GET', bill);
    expect(await callApi(page, 'POST', `${bill}/void`, { version })).toBe(200);
  });

  test('a file that is no e-invoice is named', async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting/bills');
    await byTestId(page, 'bill-e-invoice-file').setInputFiles({
      name: 'scan.pdf',
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
    });
    await expect(page.locator('mat-snack-bar-container')).toContainText('not a readable e-invoice');
  });
});
