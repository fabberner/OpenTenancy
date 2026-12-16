import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 127: short tours of the main pages, started from the help page (requirement 140: no longer from the "?"). */
test.describe('page tours', () => {
  const popover = (page: Page) => page.locator('.driver-popover');

  /** Clicks through the tour to its end and returns the titles of its steps. */
  async function takeTour(page: Page): Promise<string[]> {
    const titles: string[] = [];
    await expect(popover(page)).toBeVisible();
    for (let i = 0; i < 10 && (await popover(page).isVisible()); i++) {
      const title = (await popover(page).locator('.driver-popover-title').textContent())!.trim();
      if (titles.at(-1) !== title) {
        titles.push(title);
      }
      await popover(page).locator('.driver-popover-next-btn').click();
      // The next step may switch the tab first.
      await expect(popover(page).locator('.driver-popover-title'))
        .not.toHaveText(title, {
          timeout: 5000,
        })
        .catch(() => undefined);
    }
    await expect(popover(page)).toHaveCount(0);
    return titles;
  }

  test('every page tour runs from the help page to its end', async ({ page }) => {
    test.setTimeout(180_000);
    await login(page, USERS.adminA, '/help');
    const expected: Record<string, RegExp> = {
      property: /\/properties\/\d+/,
      lease: /\/leases\/\d+/,
      accounting: /\/accounting$/,
      statement: /\/accounting\/statements\/\d+/,
      tickets: /\/tickets$/,
      letters: /\/correspondence$/,
      settings: /\/settings/,
    };
    for (const [name, url] of Object.entries(expected)) {
      await page.goto('/help');
      await page.getByTestId('help-page-tours').click();
      await page.getByTestId(`help-page-tour-${name}`).click();
      await expect(page).toHaveURL(url, { timeout: 15_000 });
      const titles = await takeTour(page);
      expect(titles.length, name).toBeGreaterThanOrEqual(3);
      expect(titles.length, name).toBeLessThanOrEqual(5);
    }
  });

  test('the "?" of a page opens its help directly; the page tour starts from the help page', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await page.getByTestId('help-link-properties').first().click();
    await page.waitForURL(/\/help\/properties/);
    await page.getByTestId('help-page-tours').click();
    await page.getByTestId('help-page-tour-property').click();
    await expect(popover(page).locator('.driver-popover-title')).toHaveText('Areas and tabs');
    expect(await takeTour(page)).toEqual([
      'Areas and tabs',
      'Notes',
      'Letter to all tenants',
      'History',
    ]);
  });

  test('leaves out steps beyond the permissions of the user', async ({ page }) => {
    await login(page, USERS.readerA, '/help');
    await page.getByTestId('help-page-tours').click();
    await page.getByTestId('help-page-tour-lease').click();
    const titles = await takeTour(page);
    expect(titles).toContain('Account and payments');
    expect(titles).not.toContain('Write letter');
  });
});
