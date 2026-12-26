import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { moreAction } from './support/more';

/**
 * Requirement 178: a meter reading circular to the tenants of Lindenhof; the tenant sees it on the portal start page,
 * opens it, and the management sees it read.
 */
test.describe('circulars', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a circular reaches the portal and its read status comes back', async ({
    page,
    browser,
  }) => {
    const place = uniqueName('Keller');
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await (await moreAction(page, 'property-circular')).click();
    await expect(async () => {
      await byTestId(page, 'circular-template').click();
      await page
        .getByRole('option', { name: /meter reading|Ablesetermin/ })
        .first()
        .click({ timeout: 1000 });
    }).toPass();
    await byTestId(page, 'circular-event-date').fill('2030-01-12');
    await byTestId(page, 'circular-from').fill('08:00');
    await byTestId(page, 'circular-to').fill('12:00');
    await byTestId(page, 'circular-place').fill(place);
    // Only the portal: no emails or letters from the test.
    for (const channel of ['EMAIL', 'LETTER', 'NOTICE']) {
      await byTestId(page, `circular-channel-${channel}`).click();
    }
    await byTestId(page, 'circular-preview-button').click();
    await expect(byTestId(page, 'circular-households')).toContainText('Schulz, Jonas');
    await byTestId(page, 'circular-send').click();

    // The sent circular opens with the households.
    const recipients = byTestId(page, 'circular-recipients');
    await expect(recipients).toContainText('Schulz, Jonas');
    await expect(recipients).toContainText(/Not read|Nicht gelesen/);
    await page.keyboard.press('Escape');

    // The tenant reads it on the start page of the portal.
    const tenantContext = await browser.newContext();
    const tenant = await tenantContext.newPage();
    await login(tenant, USERS.tenantA, '/portal');
    const notice = tenant
      .getByTestId('portal-home-notices')
      .locator('[data-testid^="portal-notice-"]', { hasText: place });
    await notice.locator('mat-expansion-panel-header').click();
    await expect(notice).toContainText(place);
    await tenantContext.close();

    // The management sees it read.
    await page.goto('/correspondence');
    await page.getByRole('tab', { name: /Circulars|Rundschreiben/ }).click();
    await byTestId(page, 'circulars').locator('tr[data-testid^="circular-"]').first().click();
    await expect(byTestId(page, 'circular-recipients')).toContainText(/Read on|Gelesen am/);
  });
});
