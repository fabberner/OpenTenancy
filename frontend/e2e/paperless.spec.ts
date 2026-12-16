import { expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { PAPERLESS_STAND_IN, paperlessTags, resetPaperless } from './support/paperless';
import { openTab } from './support/tabs';
import { textPdf } from './support/text-pdf';

// The stand-in has one state for all suites of this file.
test.describe.configure({ mode: 'serial' });

/** Requirement 163: the optional Paperless-ngx connection (demo: organization A uses the stand-in, B has none). */
test.describe('paperless connection', () => {
  test('the administrator checks the demo connection', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    const section = page.getByTestId('paperless-settings');
    await section.getByTestId('paperless-check').click();
    await expect(section.getByTestId('paperless-state')).toContainText('Paperless-ngx 3.5.1');

    await section.getByTestId('paperless-edit').click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('paperless-test').click();
    await expect(dialog.getByTestId('paperless-check-result')).toContainText(
      'documents are waiting in the inbox',
    );
    await dialog.getByRole('button', { name: 'Cancel' }).click();
    await expect(dialog).toHaveCount(0);
  });

  test('organization B has no connection and is offered to connect', async ({ page }) => {
    await login(page, USERS.adminB, '/settings');
    await expect(page.getByTestId('paperless-connect')).toBeVisible();
    await expect(page.getByTestId('paperless-state')).toHaveCount(0);
  });
});

/** Requirement 164: the document inbox with the sample documents of the stand-in. */
test.describe('paperless document inbox', () => {
  test.describe.configure({ mode: 'serial' });
  test.beforeAll(resetPaperless);
  test.afterAll(resetPaperless);

  test('a clerk files the invoice with the suggested property and ignores a letter', async ({
    page,
    request,
  }) => {
    await login(page, USERS.clerkA, '/');
    await expect(page.getByTestId('document-inbox-badge')).toHaveText('5');
    // The inbox is a tab of "Documents" (requirement 166).
    await page.getByTestId('nav-documents').click();
    await page.getByTestId('documents-tab-inbox').click();
    await expect(page).toHaveURL(/\/documents\?.*tab=inbox/);
    // Old links of the inbox (bookmarks, notification emails) lead to the tab.
    await page.goto('/document-inbox');
    await expect(page).toHaveURL(/\/documents\?tab=inbox$/);

    const invoice = page.getByTestId('document-inbox-item-11');
    await expect(invoice).toContainText('Hausmeisterservice Schmidt GmbH');
    await invoice.click();
    const detail = page.getByTestId('document-inbox-detail');
    await expect(detail).toContainText('Rechnung Hausmeisterdienst November 2026');
    // The Paperless tag "Wohnanlage Lindenhof" names the property (a contact learned on an earlier run would be
    // preselected instead, so the property is chosen as target).
    await page.getByTestId('document-inbox-target-property').click();
    await expect(page.getByTestId('document-inbox-property')).toContainText('Wohnanlage Lindenhof');
    await page.getByTestId('document-inbox-category').click();
    await page.getByRole('option', { name: 'Invoice', exact: true }).click();
    await page.getByTestId('document-inbox-file').click();
    // On a database used before, the same Paperless document was filed already: confirm filing it again.
    const again = page.getByRole('dialog', { name: 'File again?' });
    const filed = page.locator('mat-snack-bar-container');
    await expect(again.or(filed)).toBeVisible();
    if (await again.isVisible()) {
      await again.getByRole('button', { name: 'File anyway' }).click();
    }
    await expect(filed).toContainText('Document filed.');
    await expect(page.getByTestId('document-inbox-item-11')).toHaveCount(0);
    expect(await paperlessTags(request, 11)).toEqual([
      'Wohnanlage Lindenhof',
      'opentenancy-übernommen',
    ]);

    await page.getByTestId('document-inbox-item-12').click();
    await page.getByTestId('document-inbox-ignore').click();
    await expect(page.getByTestId('document-inbox-item-12')).toHaveCount(0);
    expect(await paperlessTags(request, 12)).toEqual([
      'Wohnanlage Lindenhof',
      'opentenancy-ignoriert',
    ]);
  });

  test('an accountant sees the inbox without filing; a reader and organization B see none', async ({
    browser,
  }) => {
    const accountant = await browser.newPage();
    await login(accountant, USERS.accountantA, '/documents?tab=inbox');
    await expect(accountant.getByTestId('document-inbox-detail')).toBeVisible();
    await expect(accountant.getByTestId('document-inbox-no-filing')).toBeVisible();
    await expect(accountant.getByTestId('document-inbox-file')).toHaveCount(0);
    await accountant.close();

    const reader = await browser.newPage();
    await login(reader, USERS.readerA, '/documents');
    await expect(reader.getByTestId('document-search')).toBeVisible();
    await expect(reader.getByTestId('documents-tab-inbox')).toHaveCount(0);
    await reader.close();

    const other = await browser.newPage();
    await login(other, USERS.adminB, '/documents');
    await expect(other.getByTestId('document-search')).toBeVisible();
    await expect(other.getByTestId('documents-tab-inbox')).toHaveCount(0);
    await other.close();
  });
});

/**
 * Requirement 165, hand example: the invoice of "Hausmeisterservice Schmidt GmbH" in the stand-in carries the custom
 * fields Rechnungsnummer "HS-2026-117" and Betrag "EUR357.00" and is dated 28 November 2026; the vendor's last bill
 * (caretaker, Wohnanlage Lindenhof) gives cost type and property.
 */
test.describe('paperless bills', () => {
  test.beforeAll(resetPaperless);
  test.afterAll(resetPaperless);

  test('an accountant records the invoice as bill with the values of Paperless', async ({
    page,
    request,
  }) => {
    await login(page, USERS.accountantA, '/documents?tab=inbox');
    await page.getByTestId('document-inbox-item-11').click();
    await page.getByTestId('document-inbox-record-bill').click();

    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('bill-prefill-hint')).toBeVisible();
    await expect(dialog.getByTestId('bill-invoice-number')).toHaveValue('HS-2026-117');
    await expect(dialog.getByTestId('bill-gross')).toHaveValue('357');
    await expect(dialog.getByTestId('bill-vendor')).toHaveValue('Hausmeisterservice Schmidt GmbH');
    await expect(dialog.getByTestId('bill-property')).toContainText('Wohnanlage Lindenhof');
    await expect(dialog.getByTestId('bill-cost-type')).toContainText('Hauswart');

    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/bills') && r.request().method() === 'POST',
    );
    await dialog.getByTestId('bill-save').click();
    const bill = ((await (await created).json()) as { id: number }).id;
    await expect(
      page.locator('mat-snack-bar-container').filter({ hasText: 'Bill recorded' }),
    ).toBeVisible();
    await expect(page.getByTestId('document-inbox-item-11')).toHaveCount(0);
    expect(await paperlessTags(request, 11)).toEqual([
      'Wohnanlage Lindenhof',
      'opentenancy-übernommen',
    ]);

    // The recorded bill is voided again, so other suites do not see it.
    const { version } = await callApiJson<{ version: number }>(
      page,
      'GET',
      `/api/v1/bills/${bill}`,
    );
    expect(await callApi(page, 'POST', `/api/v1/bills/${bill}/void`, { version })).toBe(200);
  });

  test('an invoice without the amount field explains how to set it up (requirement 218)', async ({
    page,
    request,
  }) => {
    // The heating invoice loses its custom field "Betrag"; the suite resets the stand-in afterwards.
    const patched = await request.patch(`${PAPERLESS_STAND_IN}/api/documents/14/`, {
      headers: { Authorization: 'Token demo-paperless-token' },
      data: { custom_fields: [{ field: 1, value: 'HK-2026-311' }] },
    });
    expect(patched.ok()).toBe(true);
    await login(page, USERS.accountantA, '/documents?tab=inbox');
    await page.getByTestId('document-inbox-item-14').click();
    await page.getByTestId('document-inbox-record-bill').click();
    const dialog = page.locator('mat-dialog-container');
    const hint = dialog.getByTestId('bill-paperless-missing-fields');
    await expect(hint).toContainText('Set up the custom field “Betrag” in Paperless-ngx');
    await expect(hint.getByTestId('help-link-paperless')).toHaveAttribute(
      'href',
      /paperless#bills/,
    );
    await expect(dialog.getByTestId('bill-invoice-number')).toHaveValue('HK-2026-311');
    await dialog.getByRole('button', { name: 'Cancel' }).click();
  });

  test('the invoice in another currency names its amount', async ({ page }) => {
    await login(page, USERS.accountantA, '/documents?tab=inbox');
    await page.getByTestId('document-inbox-item-15').click();
    await page.getByTestId('document-inbox-record-bill').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('bill-prefill-amount')).toContainText('USD120.00');
    await expect(dialog.getByTestId('bill-gross')).toHaveValue('');
    await dialog.getByRole('button', { name: 'Cancel' }).click();
  });
});

/** Requirement 169: documents of OpenTenancy are sent to Paperless-ngx and link back to it. */
test.describe('paperless export', () => {
  test.describe.configure({ mode: 'serial' });

  test('a clerk sends a document to Paperless and it opens there afterwards', async ({ page }) => {
    test.setTimeout(240_000);
    await resetPaperless();
    await login(page, USERS.clerkA, '/');
    // A new document each run: a sent one is never sent again.
    const name = `Aushang-${Date.now()}.pdf`;
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-documents');
    await page.getByTestId('document-add').click();
    await page
      .getByTestId('document-file-input')
      .setInputFiles([textPdf(name, ['Aushang', 'Treppenhausreinigung ab Januar dienstags'])]);
    await page.getByTestId('document-category').click();
    await page.getByTestId('document-category-LETTER').click();
    await page.getByTestId('document-upload').click();
    const row = page.getByTestId('document-section').getByRole('row', { name: new RegExp(name) });
    await expect(row).toHaveCount(1);
    const id = Number(
      (await row.locator('[data-testid^="document-open-"]').getAttribute('data-testid'))?.replace(
        'document-open-',
        '',
      ),
    );

    await page.goto('/documents');
    await page.getByTestId('document-search').fill(name);
    await page.getByTestId(`documents-select-${id}`).click();
    await page.getByTestId('documents-send-to-paperless').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('paperless-export-count')).toContainText('1 of 1');
    await dialog.getByTestId('paperless-export-confirm').click();
    await expect(dialog).toHaveCount(0);

    // The job sends once a minute; the banner shows the result, the document links to Paperless.
    await expect(page.getByTestId('paperless-export-result')).toContainText('1 sent', {
      timeout: 150_000,
    });
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-documents');
    await expect(page.getByTestId(`document-paperless-${id}`)).toBeVisible();
    await expect(page.getByTestId(`document-to-paperless-${id}`)).toHaveCount(0);
  });
});
