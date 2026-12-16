import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/**
 * Screenshots of the circulars (requirement 178): the dialog with its preview, a sent circular with the read status,
 * and the notice in the tenant portal.
 */
forEachLanguage((language) => {
  test('circulars', async ({ page }) => {
    await login(page, USERS.adminA, '/correspondence');
    await page.getByRole('tab', { name: /Circulars|Rundschreiben/ }).click();
    await expect(page.getByTestId('circulars')).toContainText(/Heizung/);
    await settle(page);
    await shoot(page, language, 'circulars', 'list');

    const detail = await openDialog(page, page.getByTestId('circulars').getByRole('row').nth(1));
    await expect(page.getByTestId('circular-recipients')).toBeVisible();
    await shoot(page, language, 'circulars', 'detail', { area: detail });
    await page.keyboard.press('Escape');

    const dialog = await openDialog(page, page.getByTestId('circular-new'));
    await expect(async () => {
      await page.getByTestId('circular-property').click();
      await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click({ timeout: 1000 });
    }).toPass();
    await expect(async () => {
      await page.getByTestId('circular-template').click();
      await page
        .getByRole('option', {
          name: language === 'de' ? /Wasserabsperrung/ : /water shut-off/,
        })
        .first()
        .click({ timeout: 1000 });
    }).toPass();
    const day = new Date();
    day.setDate(day.getDate() + 10);
    const iso = `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, '0')}-${String(day.getDate()).padStart(2, '0')}`;
    await page.getByTestId('circular-event-date').fill(iso);
    await page.getByTestId('circular-from').fill('08:00');
    await page.getByTestId('circular-to').fill('12:00');
    await page.getByTestId('circular-preview-button').click();
    await expect(page.getByTestId('circular-households')).toBeVisible();
    await page.getByTestId('circular-preview').scrollIntoViewIfNeeded();
    await shoot(page, language, 'circulars', 'dialog', { area: dialog });
  });

  test('portal-tenant-notices', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/notices');
    const notice = page.locator('[data-testid^="portal-notice-"]').first();
    await notice.locator('mat-expansion-panel-header').click();
    await expect(notice).toContainText(/Heizung/);
    await shoot(page, language, 'portal-tenant', 'notices', { mobile: true });
  });
});
