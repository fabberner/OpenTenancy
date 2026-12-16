import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the chapter "Requests from the portal" (requirement 059), on the demo requests of Jonas Schulz. */
forEachLanguage((language) => {
  test('requests', async ({ page }) => {
    await login(page, USERS.managerA, '/requests');
    const list = page.getByTestId('requests');
    await expect(list.getByRole('link').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'requests', 'list', { area: page.locator('main.content') });

    // The approved "other request" of the demo data has messages and an answer (the demo data also hold an approved
    // meter reading); the list shows all statuses after "Reset".
    await page.goto('/requests?status=APPROVED&type=OTHER');
    await list.getByRole('link').first().click();
    await expect(page.getByTestId('request-answer')).toBeVisible();
    await shoot(page, language, 'requests', 'detail');

    // Requirement 151: approving the open "other request" of the demo data opens the follow-up tasks; cancelled, so
    // nothing changes.
    await page.goto('/requests?status=OPEN&type=OTHER');
    await list.getByRole('link').first().click();
    await expect(page.getByTestId('request-text')).toBeVisible();
    await page.getByTestId('request-approve').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('follow-up-approve')).toBeVisible();
    await dialog.getByTestId('follow-up-chosen-0').locator('input').check();
    await settle(page);
    await shoot(page, language, 'requests', 'follow-up', { area: dialog });
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
  });

  test('requests-portal-tenant', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/requests/new');
    await expect(page.getByTestId('portal-request-type-OTHER')).toBeVisible();
    await page.getByTestId('portal-request-type-OTHER').locator('input').check();
    await page
      .getByTestId('portal-request-text')
      .fill(
        language === 'de'
          ? 'Im Keller tropft es aus einem Rohr neben den Fahrrädern.'
          : 'A pipe next to the bicycles in the basement is dripping.',
      );
    await shoot(page, language, 'portal-tenant', 'requests', { mobile: true });
  });
});
