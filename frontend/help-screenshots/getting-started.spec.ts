import { expect, test } from '@playwright/test';

import { USERS } from '../e2e/support/login';
import { LOCALES, escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Screenshots of the chapter "Getting started" (requirement 033). */
forEachLanguage((language) => {
  test('getting-started', async ({ page, browser, viewport }) => {
    // The login by day (requirement 149), in a context of its own with the clock at noon (the clock belongs to the
    // whole context and would invalidate the tokens of the login below).
    const daytime = await browser.newContext({ locale: LOCALES[language], viewport });
    const login = await daytime.newPage();
    await login.addInitScript((value) => {
      try {
        localStorage.setItem('ot.language', value);
      } catch {
        // The login page of another origin may not allow storage.
      }
    }, language);
    await login.clock.setFixedTime(new Date('2026-06-15T12:00:00+02:00'));
    await login.goto(new URL('/', test.info().project.use.baseURL).href);
    await expect(login.locator('#username')).toBeVisible();
    await shoot(login, language, 'getting-started', 'login');
    await daytime.close();

    await page.goto('/');
    await expect(page.locator('#username')).toBeVisible();

    await page.locator('#username').fill(USERS.adminA.username);
    await page.locator('#password').fill(USERS.adminA.password);
    await page.locator('#kc-login').click();
    await expect(page.getByTestId('user-name')).toHaveText(USERS.adminA.displayName);
    await shoot(page, language, 'getting-started', 'dashboard');

    await page.getByTestId('nav-properties').click();
    // The list opens with the tiles (decision 540); the chapter shows the table of a list.
    await page.getByTestId('property-view-list').click();
    await expect(page.locator('table tbody tr').first()).toBeVisible();
    await shoot(page, language, 'getting-started', 'list', { area: page.locator('main.content') });

    // A date field with its calendar open.
    await page.getByTestId('nav-tasks').click();
    const dialog = await openDialog(page, page.getByTestId('task-add'));
    await dialog
      .getByTestId('task-title')
      .fill(language === 'de' ? 'Rauchmelder prüfen' : 'Check smoke detectors');
    await dialog.getByTestId('task-due').fill(language === 'de' ? '15.03.2030' : '15/03/2030');
    await dialog
      .getByRole('button', { name: language === 'de' ? 'Kalender öffnen' : 'Open calendar' })
      .click();
    const calendar = page.locator('mat-datepicker-content');
    await expect(calendar).toBeVisible();
    await settle(page);
    await shoot(page, language, 'getting-started', 'date-picker');
    await escape(page);
    await escape(page);
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    // The tour (requirement 052), started from the help (requirement 121): the step of the menu.
    await page.goto('/help');
    await page.getByTestId('help-start-tour').click();
    await expect(page.locator('.driver-popover')).toBeVisible();
    await page.locator('.driver-popover-next-btn').click();
    await expect(page.locator('[data-tour="navigation"]')).toHaveClass(/driver-active-element/);
    await shoot(page, language, 'getting-started', 'tour');
    await page.locator('.driver-popover-close-btn').click();
    await expect(page.locator('.driver-popover')).toHaveCount(0);

    // The tours of single pages on the help page (requirements 127, 140).
    await page.goto('/help');
    await page.getByTestId('help-page-tours').click();
    await expect(page.getByTestId('help-page-tour-accounting')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'getting-started', 'page-tour');
    await escape(page);

    // Dark mode chosen in the toolbar (requirement 105: every other screenshot is light).
    await page.goto('/');
    await expect(page.locator('canvas').first()).toBeVisible();
    await page.getByTestId('user-menu').click();
    await page.getByTestId('theme-dark').click();
    await expect(page.locator('html')).toHaveClass(/theme-dark/);
    await shoot(page, language, 'getting-started', 'appearance-dark');
    await page.getByTestId('user-menu').click();
    await page.getByTestId('theme-system').click();

    // Requirement 188, decision 551: two-factor sign-in in the user menu.
    await page.getByTestId('user-menu').click();
    await shoot(page, language, 'getting-started', 'two-factor', {
      highlight: page.getByTestId('two-factor'),
    });
    await page.keyboard.press('Escape');
  });
});
