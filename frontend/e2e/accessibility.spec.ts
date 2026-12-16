import AxeBuilder from '@axe-core/playwright';
import { Page, devices, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/**
 * Requirement 090: the main pages pass the automatic WCAG 2.2 AA checks of axe-core. Rules that cannot be met are
 * listed in DISABLED with their reason.
 */
const TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];
const DISABLED: string[] = [];

async function violations(page: Page): Promise<string[]> {
  const results = await new AxeBuilder({ page }).withTags(TAGS).disableRules(DISABLED).analyze();
  return results.violations.map(
    (v) =>
      `${v.id} (${v.impact}): ${v.nodes
        .map((n) => n.target.join(' '))
        .slice(0, 3)
        .join(' | ')}`,
  );
}

async function settled(page: Page, heading = true): Promise<void> {
  await page.waitForLoadState('networkidle');
  await expect(page.locator('mat-progress-bar, mat-spinner')).toHaveCount(0);
  if (heading) {
    await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  }
}

test.describe('accessibility', () => {
  const staffPages = [
    '/',
    '/properties',
    '/contacts',
    '/leases',
    '/accounting',
    '/reports/letting',
    '/reports/rents',
    '/reports/costs',
    '/reports/finances',
    '/documents',
    '/tasks',
    '/processes',
    '/tickets',
    '/requests',
    '/correspondence',
    '/dispatches',
    '/settings',
    '/help',
  ];

  test('staff pages have no WCAG violations', async ({ page }) => {
    await login(page, USERS.adminA, '/');
    const found: string[] = [];
    for (const path of staffPages) {
      await page.goto(path);
      await settled(page);
      found.push(...(await violations(page)).map((v) => `${path}: ${v}`));
    }
    expect(found).toEqual([]);
  });

  test('detail pages and a dialog have no WCAG violations', async ({ page }) => {
    await login(page, USERS.managerA, '/properties');
    const found: string[] = [];
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await settled(page);
    found.push(...(await violations(page)).map((v) => `property: ${v}`));

    await page.goto('/leases');
    await settled(page);
    await page.getByRole('row', { name: /M-000001/ }).click();
    await page.waitForURL(/\/leases\/\d+/);
    await settled(page);
    found.push(...(await violations(page)).map((v) => `lease: ${v}`));

    // Requirement 094: the task board.
    await page.goto('/tasks');
    await page.getByTestId('task-view-board').click();
    await expect(page.getByTestId('task-board')).toBeVisible();
    await settled(page);
    found.push(...(await violations(page)).map((v) => `task board: ${v}`));
    await page.getByTestId('task-view-list').click();
    await page.goto('/leases');
    await settled(page);
    await page.getByRole('row', { name: /M-000001/ }).click();
    await page.waitForURL(/\/leases\/\d+/);
    await settled(page);

    // Requirement 093: the communication timeline and the note dialog.
    await openTab(page, 'lease-tab-communication');
    await expect(page.getByTestId('communication-section')).toBeVisible();
    await settled(page);
    found.push(...(await violations(page)).map((v) => `lease communication: ${v}`));
    await page.getByTestId('note-add').click();
    const noteDialog = page.locator('mat-dialog-container');
    await expect(noteDialog).toHaveClass(/mdc-dialog--open/);
    await expect(noteDialog).not.toHaveClass(/mdc-dialog--opening/);
    found.push(...(await violations(page)).map((v) => `note dialog: ${v}`));
    await page.keyboard.press('Escape');
    await expect(noteDialog).toHaveCount(0);

    await page.goto('/properties');
    await settled(page);
    await page.getByTestId('property-create').click();
    // Measured after the opening animation: half-transparent labels would count as low contrast.
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog).toHaveClass(/mdc-dialog--open/);
    await expect(dialog).not.toHaveClass(/mdc-dialog--opening/);
    found.push(...(await violations(page)).map((v) => `property dialog: ${v}`));
    expect(found).toEqual([]);
  });

  test('portal pages have no WCAG violations', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    const found: string[] = [];
    for (const path of [
      '/portal',
      '/portal/documents',
      '/portal/tickets',
      '/portal/requests',
      '/portal/profile',
    ]) {
      await page.goto(path);
      await settled(page);
      found.push(...(await violations(page)).map((v) => `${path}: ${v}`));
    }
    expect(found).toEqual([]);
  });

  test('the login page has no WCAG violations', async ({ page }) => {
    await page.goto('/');
    await expect(page.locator('#kc-login')).toBeVisible();
    expect(await violations(page)).toEqual([]);
  });

  /**
   * Requirement 126: every colour scheme passes in light and dark mode. The scheme class is set in the page, so the
   * test does not change the shared demo organization.
   */
  test('every colour scheme has no WCAG violations in light and dark mode', async ({ page }) => {
    test.setTimeout(240_000);
    await login(page, USERS.adminA, '/');
    const found: string[] = [];
    for (const theme of ['theme-light', 'theme-dark']) {
      for (const scheme of ['green', 'teal', 'violet', 'burgundy', 'graphite']) {
        for (const path of ['/', '/properties', '/settings']) {
          await page.goto(path);
          await settled(page);
          await page.evaluate(
            ([t, s]) => {
              const root = document.documentElement;
              root.classList.remove('theme-light', 'theme-dark');
              root.classList.forEach((c) => c.startsWith('scheme-') && root.classList.remove(c));
              root.classList.add(t, 'scheme-' + s);
            },
            [theme, scheme],
          );
          // Measured after the colour transitions of tabs and fields: halfway colours would count as low contrast.
          await page.waitForFunction(() => document.getAnimations().length === 0);
          found.push(...(await violations(page)).map((v) => `${scheme} ${theme} ${path}: ${v}`));
        }
      }
    }
    expect(found).toEqual([]);
  });

  // Requirement 225 (L82, phase 20 and 22): the main pages, the drawer, the search panel and an empty list at phone
  // size, in light and dark. The browser type of the device stays the project's (Chromium in every shard run).
  const { viewport, userAgent, deviceScaleFactor, isMobile, hasTouch } = devices['Pixel 7'];
  const phone = { viewport, userAgent, deviceScaleFactor, isMobile, hasTouch };
  for (const colorScheme of ['light', 'dark'] as const) {
    test.describe(`on a phone in ${colorScheme} mode`, () => {
      test.use({ ...phone, colorScheme });

      test('staff pages, drawer, search and an empty list have no WCAG violations', async ({
        page,
      }) => {
        // Seven pages and three states, each checked by axe.
        test.setTimeout(180_000);
        await login(page, USERS.managerA, '/');
        const found: string[] = [];
        const check = async (where: string) =>
          found.push(...(await violations(page)).map((v) => `${where}: ${v}`));
        for (const path of ['/', '/properties', '/leases', '/tickets', '/tasks', '/requests']) {
          await page.goto(path);
          await settled(page);
          await check(path);
        }

        await page.goto('/properties');
        await settled(page);
        await page
          .getByTestId('property-grid')
          .getByRole('link', { name: /Wohnanlage Lindenhof/ })
          .click();
        await page.waitForURL(/\/properties\/\d+$/);
        await settled(page);
        await check('property');

        // The navigation drawer, opened by the menu button of the toolbar.
        await page.getByRole('button', { name: 'Toggle navigation' }).click();
        const drawer = page.locator('mat-sidenav').first();
        await expect(drawer).toBeVisible();
        await page.waitForFunction(() => document.getAnimations().length === 0);
        await check('navigation drawer');
        await page.keyboard.press('Escape');
        await expect(drawer).toBeHidden();

        // The search panel, full screen on phones (requirement 141).
        await page.getByTestId('search-open').first().click();
        const search = page.locator('ot-search-dialog');
        await expect(search).toBeVisible();
        await page.getByTestId('search-input').fill('Lindenhof');
        await page.waitForLoadState('networkidle');
        await page.waitForFunction(() => document.getAnimations().length === 0);
        await check('search panel');
        await page.keyboard.press('Escape');
        await expect(search).toHaveCount(0);

        // A list filtered to nothing shows its empty state.
        await page.goto('/tickets');
        await settled(page);
        await page.getByTestId('ticket-search').fill('zz-nichts-gefunden');
        await page.waitForLoadState('networkidle');
        await expect(page.getByText('No tickets found.').first()).toBeVisible();
        await check('empty list');

        expect(found).toEqual([]);
      });

      test('portal pages and the portal menu have no WCAG violations', async ({ page }) => {
        await login(page, USERS.tenantA, '/portal');
        const found: string[] = [];
        for (const path of [
          '/portal',
          '/portal/documents',
          '/portal/tickets',
          '/portal/requests',
        ]) {
          await page.goto(path);
          await settled(page);
          found.push(...(await violations(page)).map((v) => `${path}: ${v}`));
        }
        // Requirement 195 replaced the bottom bar by the side menu behind the menu button.
        await page.getByTestId('portal-menu').click();
        await expect(page.getByTestId('portal-navigation')).toBeVisible();
        await page.waitForFunction(() => document.getAnimations().length === 0);
        found.push(...(await violations(page)).map((v) => `portal menu: ${v}`));
        expect(found).toEqual([]);
      });
    });
  }

  test.describe('in dark mode', () => {
    test.use({ colorScheme: 'dark' });

    test('staff and portal pages have no WCAG violations', async ({ page }) => {
      await login(page, USERS.adminA, '/');
      const found: string[] = [];
      for (const path of ['/', '/properties', '/reports/rents', '/settings']) {
        await page.goto(path);
        await settled(page);
        found.push(...(await violations(page)).map((v) => `${path}: ${v}`));
      }
      expect(found).toEqual([]);
    });
  });
});
