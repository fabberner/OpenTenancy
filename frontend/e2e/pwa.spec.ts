import { BrowserContext, Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 117: the installable web app. The manifest is checked everywhere; the service worker exists only in
 * the production build, so its tests run against the Docker stack (`npm run e2e:stack`).
 */
test.describe('installable web app', () => {
  test('staff and portal users install the app with their own shortcuts', async ({ browser }) => {
    for (const [user, kind, shortcut] of [
      [USERS.managerA, '', 'tasks'],
      [USERS.tenantA, '.portal', 'portal/requests'],
    ] as const) {
      const context = await browser.newContext();
      const page = await context.newPage();
      await login(page, user, user === USERS.tenantA ? '/portal' : '/');
      // The language is the one stored for the login; it is not changed here, because in the portal it is also the
      // language of letters (the unit tests check the German manifests).
      const link = page.locator('link[rel="manifest"]');
      await expect(link).toHaveAttribute(
        'href',
        new RegExp(`^manifest${kind}(\\.de)?\\.webmanifest$`),
      );
      const manifest = (await (
        await page.request.get(String(await link.getAttribute('href')))
      ).json()) as { display: string; shortcuts: { url: string }[] };
      expect(manifest.display).toBe('standalone');
      expect(manifest.shortcuts[0].url).toBe(shortcut);
      await context.close();
    }
  });
});

test.describe('service worker', () => {
  test.use({ serviceWorkers: 'allow' });
  // Skipped against the dev server: only the production build of the Docker stack registers a service worker.
  test.skip(
    !process.env['E2E_BASE_URL'],
    'the service worker is part of the production build only (npm run e2e:stack)',
  );

  /** Logs in and waits until the worker controls the page. */
  async function installed(page: Page): Promise<void> {
    await login(page, USERS.managerA, '/');
    await page.evaluate(async () => {
      await navigator.serviceWorker.ready;
    });
    // The page loaded before the worker existed; from the next load on it is controlled.
    await page.reload();
    await expect(page.getByTestId('user-name')).toBeVisible();
    await expect
      .poll(() => page.evaluate(() => navigator.serviceWorker.controller !== null))
      .toBe(true);
  }

  async function cachedUrls(page: Page): Promise<string[]> {
    return page.evaluate(async () => {
      const urls: string[] = [];
      for (const name of await caches.keys()) {
        const cache = await caches.open(name);
        urls.push(...(await cache.keys()).map((request) => request.url));
      }
      return urls;
    });
  }

  test('keeps the program files and never data (decision 345)', async ({ page }) => {
    await installed(page);
    // Pages that load lists, documents and pictures.
    await page.goto('/contacts');
    await expect(page.getByTestId('user-name')).toBeVisible();
    await page.goto('/documents');
    await expect(page.getByTestId('user-name')).toBeVisible();

    const urls = (await cachedUrls(page)).map((url) => new URL(url).pathname);
    expect(urls.some((path) => /^\/main-.*\.js$/.test(path))).toBe(true);
    expect(urls).toContain('/index.html');
    expect(
      urls.filter((path) => /^\/(api|auth|help-content)\/|^\/config\.json$/.test(path)),
    ).toEqual([]);
  });

  test('shows "No connection" without network', async ({ page, context }) => {
    await installed(page);

    await context.setOffline(true);
    await page.reload();

    await expect(page.getByTestId('offline-page')).toBeVisible();
    // In the language last used in this browser (the demo manager works in German).
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(
      /No connection to your installation|Keine Verbindung zu Ihrer Installation/,
    );
    await context.setOffline(false);
    await page.getByTestId('offline-retry').click();
    await expect(page.getByTestId('user-name')).toBeVisible();
  });

  test('offers a new version and loads it after a click', async ({ page, context }) => {
    await installed(page);

    // A new version on the server: the list of program files changes.
    await newVersionOnServer(context);
    await page.reload();

    await expect(page.getByTestId('update-bar')).toBeVisible({ timeout: 45_000 });
    await page.getByTestId('update-reload').click();
    await expect(page.getByTestId('user-name')).toBeVisible();
    await expect(page.getByTestId('update-bar')).toBeHidden();
  });
});

/** Serves `ngsw.json` with other app data, which the worker sees as a new version with the same files. */
async function newVersionOnServer(context: BrowserContext): Promise<void> {
  await context.route('**/ngsw.json*', async (route) => {
    const response = await route.fetch();
    const manifest = (await response.json()) as Record<string, unknown>;
    await route.fulfill({
      response,
      json: { ...manifest, appData: { e2e: 'new version' } },
    });
  });
}
