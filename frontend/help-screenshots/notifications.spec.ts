import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, shoot } from './support/shoot';
import { portalNav } from '../e2e/support/portal-nav';

/** Screenshots of the chapter "Notifications" (requirement 143). */
forEachLanguage((language) => {
  test('notifications', async ({ browser, page }) => {
    // A damage report from the portal, so that the bell has something to show.
    const portal = await browser.newContext({ locale: language });
    const tenant = await portal.newPage();
    await tenant.addInitScript((lang) => localStorage.setItem('ot.language', lang), language);
    await login(tenant, USERS.tenantA, '/portal');
    await portalNav(tenant, 'tickets');
    await tenant.getByTestId('portal-report').click();
    await tenant
      .getByTestId('portal-report-title')
      .fill(language === 'de' ? 'Heizung im Bad kalt' : 'Bathroom heating cold');
    await tenant.getByTestId('portal-report-submit').click();
    await expect(tenant.getByTestId('portal-ticket-title')).toBeVisible();
    await portal.close();

    await login(page, USERS.managerA, '/');
    await page.getByTestId('notification-bell').click();
    await expect(page.locator('.ot-notification-panel .item').first()).toBeVisible();
    await shoot(page, language, 'notifications', 'bell');
    await escape(page);

    await page.getByTestId('user-menu').click();
    await page.getByTestId('notification-preferences-open').click();
    await expect(page.getByTestId('notification-preferences')).toBeVisible();
    await shoot(page, language, 'notifications', 'preferences');
    await escape(page);
  });
});
