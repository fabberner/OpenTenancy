import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { noTourState } from '../e2e/support/no-tour';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

const PDF = Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n');

/**
 * Requirement 092: the dispatch dialog, the list of dispatches and the dispatch in the tenant portal. The dispatch
 * is withdrawn at the end, so it does not stay in the portal of the demo tenant.
 */
forEachLanguage((language) => {
  test('documents-dispatch', async ({ page, browser, baseURL }) => {
    const subject =
      language === 'de' ? 'Wartung der Heizungsanlage' : 'Maintenance of the heating system';
    await login(page, USERS.managerA, '/dispatches');
    await settle(page);

    const dialog = await openDialog(page, page.getByTestId('dispatch-create'));
    await page.getByTestId('dispatch-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await page.getByTestId('dispatch-all-tenants').locator('input').check();
    await expect(page.getByTestId('dispatch-recipient-count')).toBeVisible();
    await page.getByTestId('dispatch-file').setInputFiles({
      name: language === 'de' ? 'Ankuendigung-Wartung.pdf' : 'Maintenance-notice.pdf',
      mimeType: 'application/pdf',
      buffer: PDF,
    });
    await expect(page.getByTestId('dispatch-documents')).toContainText('.pdf');
    await page.getByTestId('dispatch-subject').fill(subject);
    await page
      .getByTestId('dispatch-note')
      .fill(
        language === 'de'
          ? 'Am Montag zwischen 8 und 12 Uhr wird die Heizung gewartet. Bitte ermöglichen Sie den Zugang zum Heizkörper.'
          : 'On Monday between 8 and 12 the heating is serviced. Please give access to the radiators.',
      );
    await page.getByTestId('dispatch-tags').getByRole('option', { name: 'Wartung' }).click();
    // A taller window shows the whole dialog at once.
    await page.setViewportSize({ width: 1280, height: 1500 });
    await dialog.locator('mat-dialog-content').evaluate((element) => element.scrollTo(0, 0));
    await shoot(page, language, 'documents', 'dispatch', { area: dialog });
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.getByTestId('dispatch-send').click();
    await expect(dialog).toHaveCount(0);

    const row = page.getByTestId('dispatch-table').getByRole('row', { name: new RegExp(subject) });
    await expect(row).toBeVisible();

    // The tenant opens it in the portal.
    const context = await browser.newContext({
      locale: language === 'de' ? 'de-DE' : 'en-US',
      storageState: noTourState(baseURL!),
    });
    await context.addInitScript((value) => {
      try {
        localStorage.setItem('ot.language', value);
      } catch {
        // The login page of another origin may not allow storage.
      }
    }, language);
    const tenant = await context.newPage();
    await login(tenant, USERS.tenantA, '/portal/documents');
    const panel = tenant.getByTestId('portal-dispatches').locator('mat-expansion-panel', {
      hasText: subject,
    });
    await panel.locator('mat-expansion-panel-header').click();
    await expect(panel).toContainText('.pdf');
    await shoot(tenant, language, 'portal-tenant', 'dispatches', {
      area: tenant.getByTestId('portal-dispatches'),
      mobile: true,
    });
    await context.close();

    // Only the visible dispatches: the other language's run left a withdrawn one in English.
    await page.goto('/dispatches?status=ACTIVE');
    await expect(row).toBeVisible();
    await shoot(page, language, 'documents', 'dispatches');

    const details = await openDialog(page, row);
    await expect(page.getByTestId('dispatch-recipient-table')).toBeVisible();
    await page.setViewportSize({ width: 1280, height: 1000 });
    await shoot(page, language, 'documents', 'dispatch-details', { area: details });
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.getByTestId('dispatch-withdraw').click();
    await page.getByTestId('confirm-ok').click();
    await expect(page.getByTestId('dispatch-withdrawn')).toBeVisible();
  });
});
