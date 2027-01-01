import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 012: bills with service period, document and payment link. */
test.describe('bills', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** Searches and waits for the filtered list, so rows are not replaced while a menu is open. */
  async function search(page: Page, text: string) {
    const listed = page.waitForResponse(
      (r) =>
        r.url().includes('/api/v1/bills?') && r.url().includes(`q=${encodeURIComponent(text)}`),
    );
    await byTestId(page, 'bill-search').fill(text);
    await listed;
  }

  test('accountant records a bill with PDF and voids it', async ({ page }) => {
    const invoiceNumber = `E2E-${Date.now()}`;
    await login(page, USERS.accountantA, '/accounting');
    // Requirement 193: bills are in the area "Expenses".
    await byTestId(page, 'accounting-group-expenses').click();

    await byTestId(page, 'bill-add').click();
    await byTestId(page, 'bill-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await byTestId(page, 'bill-vendor').fill('Hausmeister');
    await page.getByRole('option', { name: 'Hausmeisterservice Schmidt GmbH' }).click();
    await byTestId(page, 'bill-cost-type').click();
    await byTestId(page, 'bill-cost-type-BETRKV_10_GARDEN').click();
    await byTestId(page, 'bill-invoice-number').fill(invoiceNumber);
    await byTestId(page, 'bill-invoice-date').fill('2026-10-15');
    await byTestId(page, 'bill-service-from').fill('2026-07-01');
    await byTestId(page, 'bill-service-to').fill('2027-06-30');
    await byTestId(page, 'bill-gross').fill('1460');
    await expect(byTestId(page, 'bill-apportionable')).toHaveValue('1460');

    // The apportionable amount cannot exceed the gross amount.
    await byTestId(page, 'bill-apportionable').fill('1500');
    await byTestId(page, 'bill-save').click();
    await expect(byTestId(page, 'bill-apportionable-error')).toContainText('gross amount');
    await byTestId(page, 'bill-apportionable').fill('1400');
    await byTestId(page, 'bill-labor').fill('900');
    await byTestId(page, 'bill-file').setInputFiles({
      name: `${invoiceNumber}.pdf`,
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
    });
    await expect(byTestId(page, 'bill-file-name')).toContainText(`${invoiceNumber}.pdf`);
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
    );
    await byTestId(page, 'bill-save').click();
    expect((await created).status()).toBe(201);

    await search(page, invoiceNumber);
    const row = byTestId(page, 'bills').getByRole('row', { name: new RegExp(invoiceNumber) });
    await expect(row).toContainText('Hausmeisterservice Schmidt GmbH');
    await expect(row).toContainText('€1,460.00');
    await expect(row).toContainText('of which labour €900.00');
    await expect(row.getByRole('button', { name: 'Open document' })).toBeVisible();

    await row.getByRole('button', { name: 'Actions' }).click();
    await byTestId(page, 'bill-void').click();
    const voided = page.waitForResponse((r) => r.url().endsWith('/void'));
    await byTestId(page, 'confirm-ok').click();
    expect((await voided).status()).toBe(200);
    await expect(row).toHaveCount(0);
  });

  test('a repair is a cost of the landlord and cannot be apportioned', async ({ page }) => {
    // Requirement 067: the cost types are grouped; maintenance keeps 0 as apportionable amount.
    await login(page, USERS.accountantA, '/accounting');
    // Requirement 193: bills are in the area "Expenses".
    await byTestId(page, 'accounting-group-expenses').click();
    await byTestId(page, 'bill-add').click();
    await byTestId(page, 'bill-cost-type').click();
    await expect(page.getByRole('group', { name: 'Maintenance' })).toBeVisible();
    await byTestId(page, 'bill-cost-type-MAINTENANCE').click();
    await byTestId(page, 'bill-gross').fill('1200');
    await expect(byTestId(page, 'bill-apportionable')).toHaveValue('0');
    await expect(byTestId(page, 'bill-apportionable')).toBeDisabled();
    await expect(byTestId(page, 'bill-not-apportionable')).toBeVisible();
  });

  test('accountant links the demo payment to the caretaker bill and removes it again', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting/bills');
    await search(page, 'HS-2025-12');
    const row = byTestId(page, 'bills').getByRole('row', { name: /HS-2025-12/ });
    await expect(row).toContainText('of which labour €3,900.00');

    await row.getByRole('button', { name: 'Actions' }).click();
    await byTestId(page, 'bill-link').click();
    await expect(page.getByRole('dialog')).toContainText('IBAN of the vendor');
    const linked = page.waitForResponse((r) => r.url().endsWith('/payment'));
    await page
      .getByRole('dialog')
      .getByRole('button', { name: /€4,800.00/ })
      .click();
    expect((await linked).status()).toBe(200);
    await expect(row.locator('[data-testid^="bill-linked-"]')).toBeVisible();

    await row.getByRole('button', { name: 'Actions' }).click();
    const unlinked = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'bill-unlink').click();
    expect((await unlinked).status()).toBe(200);
    await expect(row.locator('[data-testid^="bill-linked-"]')).toHaveCount(0);
  });

  test('reader sees the demo bills without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/bills');

    await byTestId(page, 'bill-filter-year').click();
    await byTestId(page, `bill-filter-year-${new Date().getFullYear() - 1}`).click();
    await expect(byTestId(page, 'bills')).toContainText('Sach- und Haftpflichtversicherung');
    // Last year has more than one page of demo bills; the search finds the property tax bill.
    await byTestId(page, 'bill-search').fill('Bezirkskasse');
    await expect(byTestId(page, 'bills')).toContainText('Bezirkskasse Musterstadt');
    await expect(byTestId(page, 'bill-add')).toHaveCount(0);
  });
});
