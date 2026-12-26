import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uploadToLindenhof } from './support/documents';
import { storeNoticeOfJonas } from './support/termination';

/**
 * Requirement 170: a letter becomes a ticket; the document is listed with the ticket and stays with the property. A
 * document recorded as bill leads to its bill (decision 627).
 */
test.describe('actions from documents', () => {
  test('a clerk makes a ticket of a defect report', async ({ page }) => {
    await login(page, USERS.clerkA, '/');
    const name = `Maengelanzeige-${Date.now()}.pdf`;
    const { row, id } = await uploadToLindenhof(
      page,
      name,
      'LETTER',
      ['Mängelanzeige', 'Das Schloss des Fahrradkellers klemmt.'],
      'Mängelanzeige Fahrradkeller',
    );

    await row.getByTestId(`document-actions-${id}`).click();
    await page.getByTestId(`document-create-ticket-${id}`).click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('ticket-from-document')).toContainText(name);
    await expect(dialog.getByTestId('ticket-title')).toHaveValue('Mängelanzeige Fahrradkeller');
    await dialog.getByTestId('ticket-save').click();
    await expect(dialog).toHaveCount(0);
    const created = page.locator('mat-snack-bar-container').filter({ hasText: /Ticket T-\d+/ });
    await expect(created).toContainText(/Ticket T-\d+ created/);

    // The document is listed with the new ticket as well.
    const reference = (await created.textContent())?.match(/T-\d+/)?.[0];
    await page.goto('/tickets');
    await page.getByRole('row', { name: new RegExp(reference ?? 'none') }).click();
    await expect(page.getByTestId(`document-open-${id}`)).toBeVisible();
  });

  test('a clerk gets the end of the lease suggested for a tenant notice', async ({ page }) => {
    // Requirement 171: only the proposal – recording it would end a demo lease (covered by the backend tests).
    await login(page, USERS.clerkA, '/');
    const row = await storeNoticeOfJonas(page);
    await row.locator('[data-testid^="document-actions-"]').click();
    await page.locator('[data-testid^="document-record-termination-"]').click();

    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('termination-explanation')).toContainText('§ 573c BGB');
    await expect(dialog.getByTestId('termination-end')).not.toHaveValue('');
    await expect(dialog.getByTestId('termination-process')).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
  });

  test('a manager records a bill from a document and the document leads to it', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/');
    const invoiceNumber = `E2E-DOC-${Date.now()}`;
    const name = `Rechnung-${invoiceNumber}.pdf`;
    const { row, id } = await uploadToLindenhof(page, name, 'BILL', ['Rechnung', invoiceNumber]);

    await row.getByTestId(`document-actions-${id}`).click();
    await page.getByTestId(`document-record-bill-${id}`).click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('bill-vendor').fill('Hausmeister');
    await page.getByRole('option', { name: 'Hausmeisterservice Schmidt GmbH' }).click();
    await dialog.getByTestId('bill-cost-type').click();
    await page.getByTestId('bill-cost-type-BETRKV_10_GARDEN').click();
    await dialog.getByTestId('bill-invoice-number').fill(invoiceNumber);
    await dialog.getByTestId('bill-invoice-date').fill('2026-10-15');
    await dialog.getByTestId('bill-gross').fill('120');
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
    );
    // The list is loaded again with the bill; its rows are new then, which closes a menu opened before.
    const reloaded = page.waitForResponse(
      (r) => r.url().includes('/documents?') && r.request().method() === 'GET',
    );
    await dialog.getByTestId('bill-save').click();
    expect((await created).status()).toBe(201);
    await expect(dialog).toHaveCount(0);
    await (await reloaded).finished();

    // The menu of the document leads to the bill instead of recording it again.
    await row.getByTestId(`document-actions-${id}`).click();
    await expect(page.getByTestId(`document-record-bill-${id}`)).toHaveCount(0);
    const link = page.getByTestId(`document-bill-${id}`);
    await expect(link).toContainText(`Belongs to bill ${invoiceNumber} of 15/10/2026`);
    await link.click();
    await expect(page).toHaveURL(/\/accounting\/bills\?(.*&)?bill=\d+/);
    await expect(dialog.getByTestId('bill-invoice-number')).toHaveValue(invoiceNumber);
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
    await expect(page).not.toHaveURL(/bill=/);

    // Voided again, so the demo statements stay as they were.
    const listed = page.waitForResponse(
      (r) =>
        r.url().includes('/api/v1/bills?') &&
        r.url().includes(`q=${encodeURIComponent(invoiceNumber)}`),
    );
    await page.getByTestId('bill-search').fill(invoiceNumber);
    await listed;
    const billRow = page.getByTestId('bills').getByRole('row', { name: new RegExp(invoiceNumber) });
    await billRow.getByRole('button', { name: 'Actions' }).click();
    await page.getByTestId('bill-void').click();
    const voided = page.waitForResponse((r) => r.url().endsWith('/void'));
    await page.getByTestId('confirm-ok').click();
    expect((await voided).status()).toBe(200);
  });
});
