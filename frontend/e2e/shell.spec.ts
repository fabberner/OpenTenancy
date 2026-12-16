import { expect, test } from '@playwright/test';

import { keepLanguageInBrowser } from './support/language';
import { USERS, login } from './support/login';

test.describe('application shell', { tag: '@core' }, () => {
  test('redirects to the Keycloak login and shows the user afterwards', async ({
    page,
    baseURL,
  }) => {
    await login(page);

    await expect(page).toHaveURL(new URL('/', baseURL).href);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Overview');
    await expect(page.getByTestId('user-name')).toHaveText(USERS.adminA.displayName);
  });

  test('shows no part of the application before the Keycloak login (requirement 086)', async ({
    page,
  }) => {
    // Every element added to the page is reported, also across the redirect to Keycloak.
    const seen: string[] = [];
    await page.exposeFunction('reportShell', (what: string) => seen.push(what));
    await page.addInitScript(() => {
      const report = (window as unknown as { reportShell: (what: string) => void }).reportShell;
      new MutationObserver(() => {
        if (document.querySelector('mat-toolbar, mat-sidenav, [data-testid^="nav-"]')) {
          report(location.href);
        }
      }).observe(document, { childList: true, subtree: true });
    });

    await page.goto('/');
    await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    await expect(page.locator('#kc-login')).toBeVisible();

    expect(seen).toEqual([]);
  });

  test('shows the login page in the look of the application (requirement 086)', async ({
    page,
  }) => {
    const external: string[] = [];
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.hostname !== 'localhost') {
        external.push(request.url());
      }
    });
    await page.goto('/');
    await expect(page.locator('#kc-login')).toBeVisible();

    await expect(page.locator('link[href*="/login/opentenancy/css/opentenancy.css"]')).toHaveCount(
      1,
    );
    const font = await page
      .locator('#kc-login')
      .evaluate((button) => getComputedStyle(button).fontFamily);
    expect(font).toContain('Roboto');
    expect(external).toEqual([]);
  });

  test('violates no Content-Security-Policy on the main pages (requirement 089)', async ({
    page,
  }) => {
    // Effective against the Docker stack (npm run e2e:stack), where nginx sends the policy.
    const violations: string[] = [];
    await page.exposeFunction('reportViolation', (v: string) => violations.push(v));
    await page.addInitScript(() => {
      document.addEventListener('securitypolicyviolation', (event) =>
        (window as unknown as { reportViolation: (v: string) => void }).reportViolation(
          `${event.violatedDirective} ${event.blockedURI}`,
        ),
      );
    });
    await login(page, USERS.adminA, '/');
    await expect(page.locator('canvas').first()).toBeVisible();
    for (const path of [
      '/properties',
      '/reports/rents',
      '/documents',
      '/settings/templates',
      '/help',
    ]) {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
    }
    await page.waitForLoadState('networkidle');
    expect(violations).toEqual([]);
  });

  test('returns to the requested page after login', async ({ page }) => {
    await login(page, USERS.adminA, '/contacts');

    await expect(page).toHaveURL(/\/contacts$/);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Contacts');
  });

  test('navigates to a domain area', async ({ page }) => {
    await login(page);

    await page.getByTestId('nav-properties').click();

    await expect(page).toHaveURL(/\/properties$/);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Properties');
  });

  test('switches to German, stores the choice and keeps it after reload (requirement 087)', async ({
    page,
  }) => {
    const stored = await keepLanguageInBrowser(page);
    await login(page);

    await page.getByTestId('language-menu').click();
    await page.getByTestId('language-de').click();

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Übersicht');
    await expect(page.locator('html')).toHaveAttribute('lang', 'de');
    await expect.poll(() => stored).toEqual(['de']);

    await page.reload();
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Übersicht');
  });

  test('logs out and requires a new login', async ({ page }) => {
    await login(page);

    await page.getByTestId('logout').click();

    // Straight back to the login, no page in between (requirement 149).
    await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    await expect(page.locator('#username')).toBeVisible();
  });

  test('shows the login light by day and dark at night', async ({ browser }) => {
    // Requirement 149: by sunrise and sunset in the centre of Germany, whatever the device's colour scheme.
    for (const [time, daytime] of [
      ['2026-12-03T12:00:00+01:00', 'day'],
      ['2026-12-03T23:00:00+01:00', 'night'],
      ['2026-06-21T21:00:00+02:00', 'day'],
      ['2026-06-21T22:00:00+02:00', 'night'],
    ] as const) {
      const context = await browser.newContext({
        colorScheme: daytime === 'day' ? 'dark' : 'light',
      });
      const page = await context.newPage();
      await page.clock.setFixedTime(new Date(time));
      await page.goto('/');
      await expect(page.locator('#username')).toBeVisible();
      await expect(page.locator('html')).toHaveAttribute('data-daytime', daytime);
      await expect(page.locator('html')).toHaveClass(
        daytime === 'night' ? /pf-v5-theme-dark/ : /^((?!pf-v5-theme-dark).)*$/,
      );
      await context.close();
    }
  });

  test('loads no resources from Google Fonts', async ({ page }) => {
    const externalFontRequests: string[] = [];
    page.on('request', (request) => {
      if (/fonts\.(googleapis|gstatic)\.com/.test(request.url())) {
        externalFontRequests.push(request.url());
      }
    });

    await login(page);
    await expect(page.getByTestId('nav-properties')).toBeVisible();

    expect(externalFontRequests).toEqual([]);
  });
});
