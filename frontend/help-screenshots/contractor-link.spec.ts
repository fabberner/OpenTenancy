import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the section "Contractor link" of the chapter "Tickets" (requirement 184): the demo heating failure
 * ordered from Heizungsbau Krüger GmbH, the link sent, and the contractor's page on a phone.
 */
forEachLanguage((language) => {
  test('contractor-link', async ({ page }) => {
    await login(page, USERS.managerA, '/tickets');
    await page.getByRole('link', { name: /T-000002/ }).click();
    await page.waitForURL(/\/tickets\/\d+$/);
    const sent = page.waitForResponse(
      (r) => r.url().endsWith('/contractor-link') && r.request().method() === 'POST',
    );
    await page.getByTestId('contractor-send-link').click();
    const { link } = (await (await sent).json()) as { link: string };

    // The contractor's page on a phone, in the language of the help.
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto(new URL(link).pathname);
    await expect(page.getByTestId('public-order-title')).toContainText('Heizung');
    await settle(page);
    await shoot(page, language, 'tickets', 'contractor-page');
  });
});
