import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { noTourState } from './support/no-tour';
import { openTab } from './support/tabs';
import { MORE } from './support/more';

/**
 * Requirement 092: the management sends a document with a note to Jonas Schulz (tenant.a); the tenant sees it as
 * new in the portal, opens it and starts a request about it; the management sees the read time; a withdrawal hides it
 * in the portal.
 */
test.describe('dispatches', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a manager sends a document, the tenant reads it, the manager withdraws it', async ({
    page,
    browser,
    baseURL,
  }) => {
    const subject = uniqueName('Hinweis Heizung');
    await login(page, USERS.managerA, '/dispatches');

    await byTestId(page, 'dispatch-create').click();
    await byTestId(page, 'dispatch-contact-search').fill('Schulz');
    await page.getByRole('option', { name: 'Schulz, Jonas' }).click();
    await expect(byTestId(page, 'dispatch-recipient-count')).toContainText('1 recipient(s)');
    await byTestId(page, 'dispatch-file').setInputFiles({
      name: 'Heizung.pdf',
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4 dispatch'),
    });
    await expect(byTestId(page, 'dispatch-documents')).toContainText('Heizung.pdf');
    await byTestId(page, 'dispatch-subject').fill(subject);
    await byTestId(page, 'dispatch-note').fill('Am Montag wird die Heizung gewartet.');
    await byTestId(page, 'dispatch-tags').getByRole('option', { name: 'Wartung' }).click();
    await byTestId(page, 'dispatch-send').click();

    const row = byTestId(page, 'dispatch-table').getByRole('row', { name: new RegExp(subject) });
    await expect(row).toContainText('0 of 1');
    await expect(row).toContainText('Wartung');

    // The tenant sees it as new and opens it.
    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/documents');
    await expect(byTestId(tenant, 'portal-dispatch-badge')).toBeVisible();
    const panel = byTestId(tenant, 'portal-dispatches').locator('mat-expansion-panel', {
      hasText: subject,
    });
    await expect(panel.getByTestId('portal-dispatch-new')).toBeVisible();
    await panel.locator('mat-expansion-panel-header').click();
    await expect(panel).toContainText('Am Montag wird die Heizung gewartet.');
    await expect(panel).toContainText('Heizung.pdf');

    // Questions about it: "Send a request" starts an "Other request" naming the dispatch (decision 629).
    await panel.locator('[data-testid^="portal-dispatch-request-"]').click();
    await expect(tenant).toHaveURL(/\/portal\/requests\/new\?type=OTHER&about=\d+/);
    await expect(
      byTestId(tenant, 'portal-request-type-OTHER').locator('input[type="radio"]'),
    ).toBeChecked();
    await expect
      .poll(() => byTestId(tenant, 'portal-request-text').inputValue())
      .toContain(`Regarding “${subject}” of `);
    await tenant.goto('/portal/documents');

    // The management sees the read time.
    await expect(async () => {
      await page.reload();
      await expect(row).toContainText('1 of 1', { timeout: 2000 });
    }).toPass({ timeout: 20_000 });
    await row.click();
    await expect(byTestId(page, 'dispatch-title')).toHaveText(subject);
    await expect(byTestId(page, 'dispatch-recipient-table')).toContainText('Schulz, Jonas');
    await expect(byTestId(page, 'dispatch-recipient-table')).not.toContainText('Not read');

    // Withdrawn: gone from the portal, still listed.
    await byTestId(page, 'dispatch-withdraw').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'dispatch-withdrawn')).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(row).toContainText('Withdrawn');

    await tenant.reload();
    await expect(tenant.locator('h1')).toBeVisible();
    await expect(tenant.getByText(subject)).toHaveCount(0);
    await tenant.context().close();
  });

  test('documents of a lease can be chosen in the list and sent to its tenants', async ({
    page,
  }) => {
    const fileName = `${uniqueName('Mitteilung')}.pdf`;
    await login(page, USERS.managerA, '/leases');
    await byTestId(page, 'lease-search').fill('Schulz');
    const lease = page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ });
    await expect(async () => {
      await lease.click({ timeout: 2000 });
      await expect(page).toHaveURL(/\/leases\/\d+/, { timeout: 2000 });
    }).toPass({ timeout: 20_000 });
    await openTab(page, 'lease-tab-documents');
    await expect(byTestId(page, 'document-dispatch')).toBeDisabled();

    await byTestId(page, 'document-add').click();
    await byTestId(page, 'document-file-input').setInputFiles({
      name: fileName,
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4 lease dispatch'),
    });
    await byTestId(page, 'document-category').click();
    await byTestId(page, 'document-category-OTHER').click();
    await byTestId(page, 'document-upload').click();
    const row = byTestId(page, 'document-table').getByRole('row', { name: fileName });
    try {
      await row.locator('[data-testid^="document-select-"] input').check();
      await byTestId(page, 'document-dispatch').click();
      await expect(byTestId(page, 'dispatch-lease-tenants').locator('input')).toBeChecked();
      await expect(byTestId(page, 'dispatch-recipients')).toContainText('Schulz, Jonas');
      await expect(byTestId(page, 'dispatch-documents')).toContainText(fileName);
      await page.getByRole('button', { name: 'Cancel' }).click();
    } finally {
      // Requirement 194: in the "⋮" menu of the row.
      await row.getByRole('button', { name: MORE }).first().click();
      await page.getByRole('menu').locator('[data-testid^="document-delete-"]').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(row).toHaveCount(0);
    }
  });
});
