import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 053: light and dark mode. */
test.describe('appearance', { tag: '@core' }, () => {
  /** Relative luminance (WCAG) of the page background. */
  async function backgroundLuminance(page: Page): Promise<number> {
    const color = await page.locator('body').evaluate((el) => getComputedStyle(el).backgroundColor);
    const [r, g, b] = color
      .match(/\d+(\.\d+)?/g)!
      .slice(0, 3)
      .map((c) => {
        const v = Number(c) / 255;
        return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
      });
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  }

  test('follows the system setting and keeps the chosen appearance', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'dark' });
    await login(page, USERS.managerA, '/');
    expect(await backgroundLuminance(page)).toBeLessThan(0.1);

    // Requirement 111: the appearance is a group of radio items in the user menu.
    await page.getByTestId('user-menu').click();
    await expect(page.getByTestId('theme-system')).toHaveAttribute('aria-checked', 'true');
    await expect(page.getByRole('menuitemradio')).toHaveCount(3);
    await page.getByTestId('theme-light').click();
    expect(await backgroundLuminance(page)).toBeGreaterThan(0.8);

    await page.reload();
    await expect(page.getByTestId('user-name')).toBeVisible();
    expect(await backgroundLuminance(page)).toBeGreaterThan(0.8);

    await page.getByTestId('user-menu').click();
    await page.getByTestId('theme-dark').click();
    await page.emulateMedia({ colorScheme: 'light' });
    expect(await backgroundLuminance(page)).toBeLessThan(0.1);

    await page.getByTestId('user-menu').click();
    await page.getByTestId('theme-system').click();
    expect(await backgroundLuminance(page)).toBeGreaterThan(0.8);
  });

  test('portal users choose the appearance too', { tag: '@mobile' }, async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await page.getByTestId('user-menu').click();
    await page.getByTestId('theme-dark').click();
    expect(await backgroundLuminance(page)).toBeLessThan(0.1);
  });
});
