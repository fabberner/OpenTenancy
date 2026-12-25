import AxeBuilder from '@axe-core/playwright';
import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 141: the global search in the header and the small search of the portal. */
const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

async function violations(page: Page): Promise<string[]> {
  const results = await new AxeBuilder({ page })
    .include('mat-dialog-container')
    .withTags(TAGS)
    .analyze();
  return results.violations.map(
    (v) => `${v.id}: ${v.nodes.map((n) => n.target.join(' ')).join(' | ')}`,
  );
}

test.describe('global search', () => {
  test('"/" opens the panel; the keyboard selects and opens a hit', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const input = page.getByTestId('search-input');
    // Under load the start page may bind its shortcut, or the lazily loaded panel focus its field, only after the
    // first key press; the panel opens once (search-field.ts), so the key is pressed again until the field has focus.
    await expect(async () => {
      if (!(await input.isVisible())) {
        await page.locator('body').press('/');
      }
      await expect(input).toBeFocused({ timeout: 2000 });
    }).toPass({ timeout: 20_000 });

    await input.fill('lindenstrasse');
    const first = page.locator('[role="option"]').first();
    await expect(first).toContainText('Lindenstraße');
    await expect(page.getByTestId('search-count')).toContainText(/\d+ results/);
    expect(await violations(page)).toEqual([]);

    // The best hit is a property: the action "New ticket for …" follows the hits.
    await expect(page.getByTestId('search-row-action-ticket')).toContainText('New ticket for');

    await input.press('Enter');
    await expect(page).toHaveURL(/\/properties\/\d+$/);
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    // The property is now among the recently opened records.
    const title = (await page.getByRole('heading', { level: 1 }).first().textContent())!.trim();
    await page.getByTestId('search-open').click();
    await expect(page.locator('[role="option"]').first()).toContainText(title);
    await page.keyboard.press('Escape');
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
  });

  test('filters by kind and shows all results on a page of their own', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('schulz');
    await page.getByTestId('search-filter-CONTACT').click();
    await expect(page.locator('[role="group"] .group-title').first()).toContainText('Contacts');

    await page.getByTestId('search-show-all').click();
    await expect(page).toHaveURL(/\/search\?q=schulz&kind=CONTACT/);
    await expect(page.getByTestId('search-page-group-CONTACT')).toContainText('Schulz');
    await page.getByTestId('search-page-filter-ALL').click();
    await expect(page.getByTestId('search-page-group-LEASE')).toBeVisible();
  });

  // Documents may contain the address (their text is searched, too); only contacts are personal data here.
  test('the reader finds no contacts by email address', async ({ page }) => {
    await login(page, USERS.readerA, '/');
    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('@example');
    await page.getByTestId('search-filter-CONTACT').click();
    await expect(page.getByTestId('search-nothing')).toBeVisible();
  });

  test('a manager finds contacts by email address', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('@example');
    await page.getByTestId('search-filter-CONTACT').click();
    await expect(page.locator('[role="option"]').first()).toBeVisible();
  });

  test('a tenant searches the own requests and damage reports in the portal', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    await page.getByTestId('search-open').click();
    await page.getByTestId('search-input').fill('linden');
    await expect(page.locator('[role="option"]').first()).toBeVisible();
    await expect(page.locator('[data-testid^="search-filter-"]')).toHaveCount(0);
    expect(await violations(page)).toEqual([]);
  });
});

test.describe('global search on a phone', { tag: '@mobile' }, () => {
  test('opens on the full screen and closes with the back arrow', async ({ page }) => {
    const size = page.viewportSize();
    if (!size || size.width >= 600) {
      await page.setViewportSize({ width: 390, height: 844 });
    }
    await login(page, USERS.managerA, '/');
    await page.getByTestId('search-open').click();
    const panel = page.locator('mat-dialog-container');
    await expect(panel).toBeVisible();
    const box = await panel.boundingBox();
    expect(box?.width).toBeGreaterThanOrEqual(389);
    await page.getByTestId('search-input').fill('lind');
    await page.locator('[role="option"]').first().click();
    await expect(page).toHaveURL(/\/properties\/\d+$/);

    await page.getByTestId('search-open').click();
    await page.getByTestId('search-close').click();
    await expect(panel).toHaveCount(0);
  });
});
