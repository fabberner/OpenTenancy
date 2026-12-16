import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, shoot } from './support/shoot';

/** Screenshots of the chapters "Search" (requirement 141): panel, result page, phone, portal. */
forEachLanguage((language) => {
  test('search', async ({ browser, page }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('lind');
    await expect(page.locator('[role="option"]').first()).toBeVisible();
    await shoot(page, language, 'search', 'panel');

    await page.getByTestId('search-show-all').click();
    await expect(page.getByTestId('search-page-group-PROPERTY')).toBeVisible();
    await shoot(page, language, 'search', 'results', { area: page.locator('main.content') });

    // The phone: the search on the full screen.
    const phone = await browser.newContext({
      viewport: { width: 390, height: 844 },
      isMobile: true,
      hasTouch: true,
      locale: language,
    });
    const mobile = await phone.newPage();
    await mobile.addInitScript((lang) => localStorage.setItem('ot.language', lang), language);
    await login(mobile, USERS.managerA, '/');
    await mobile.getByTestId('search-open').click();
    await mobile.getByTestId('search-input').fill('lind');
    await expect(mobile.locator('[role="option"]').first()).toBeVisible();
    await shoot(mobile, language, 'search', 'phone');
    await phone.close();

    // The portal: the own documents, requests and damage reports.
    await escape(page);
    const portal = await browser.newContext({ locale: language, viewport: page.viewportSize() });
    const tenant = await portal.newPage();
    await tenant.addInitScript((lang) => localStorage.setItem('ot.language', lang), language);
    await login(tenant, USERS.tenantA, '/portal');
    await tenant.getByTestId('search-open').click();
    await tenant.getByTestId('search-input').fill('linden');
    await expect(tenant.locator('[role="option"]').first()).toBeVisible();
    await shoot(tenant, language, 'portal-search', 'panel');
    await portal.close();
  });
});
