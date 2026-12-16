import { devices, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, shoot } from './support/shoot';

/** Screenshots of the chapters "On phone and tablet" (requirement 117): the install steps on an iPhone. */
forEachLanguage((language) => {
  test('phone-and-tablet', async ({ browser }) => {
    // An iPhone's screen and browser name: the install note is for iPhone and iPad only.
    // One pixel per point, like the other phone pictures of the help.
    const { viewport, userAgent, isMobile, hasTouch } = devices['iPhone 14'];
    const iPhone = { viewport, userAgent, isMobile, hasTouch, deviceScaleFactor: 1 };
    for (const [user, path, chapter] of [
      [USERS.managerA, '/', 'phone-and-tablet'],
      [USERS.tenantA, '/portal', 'portal-phone-and-tablet'],
    ] as const) {
      const context = await browser.newContext({ ...iPhone, locale: language });
      const page = await context.newPage();
      await page.addInitScript((lang) => localStorage.setItem('ot.language', lang), language);
      await login(page, user, path);
      await page.getByTestId('user-menu').click();
      await page.getByTestId('install-hint').click();
      await expect(page.getByTestId('install-hint-steps')).toBeVisible();
      await shoot(page, language, chapter, 'install-hint');
      if (user === USERS.managerA) {
        // Requirement 118: the tasks as cards on the phone.
        await escape(page);
        await page.goto('/tasks');
        await expect(page.locator('table.ot-phone-cards tr.mat-mdc-row').first()).toBeVisible();
        await shoot(page, language, chapter, 'tasks');
      }
      await context.close();
    }
  });
});
