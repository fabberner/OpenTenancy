import { mkdtempSync, readdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import {
  type ElectronApplication,
  type Page,
  _electron as electron,
  expect,
  test,
} from '@playwright/test';

const BASE_URL = process.env['E2E_BASE_URL'] ?? 'http://localhost:8000';

/** Starts the app with its own data folder, so that the tests never touch the settings of the user. */
async function launch(
  data: string,
  env: Record<string, string> = {},
): Promise<ElectronApplication> {
  // Editors built on Electron (VS Code) set ELECTRON_RUN_AS_NODE, which would start Electron as plain Node.
  const inherited = Object.fromEntries(
    Object.entries(process.env).filter(
      (entry): entry is [string, string] =>
        entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
    ),
  );
  return electron.launch({
    args: [join(__dirname, '..')],
    env: { ...inherited, OT_DESKTOP_DATA: data, OT_DESKTOP_LANGUAGE: 'en', ...env },
  });
}

async function logIn(page: Page): Promise<void> {
  await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#username').fill('manager.a');
  await page.locator('#password').fill('password');
  await page.locator('#password').press('Enter');
  await expect(page.getByTestId('user-name')).toHaveText('Mia Manager', { timeout: 30_000 });
}

test('adds an installation, logs in and opens it again on the next start', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-e2e-'));
  const downloads = mkdtempSync(join(tmpdir(), 'ot-desktop-downloads-'));
  const app = await launch(data, { OT_DESKTOP_DOWNLOADS: downloads });
  const page = await app.firstWindow();
  await expect(page.locator('h1')).toHaveText('Choose an installation');

  // Wrong addresses are explained and not stored.
  await page.getByTestId('installation-url').fill('ftp://nas.local');
  await page.getByTestId('installation-add').click();
  await expect(page.getByTestId('installation-message')).toHaveText(/http:\/\/ or https:\/\//);
  await page.getByTestId('installation-url').fill('http://localhost:9');
  await page.getByTestId('installation-add').click();
  await expect(page.getByTestId('installation-message')).toHaveText(
    /No OpenTenancy installation answers/,
  );
  expect(await page.evaluate(() => window.ot.list())).toEqual([]);

  await page.getByTestId('installation-url').fill(BASE_URL);
  await page.getByTestId('installation-name').fill('Local stack');
  await page.getByTestId('installation-add').click();
  await logIn(page);
  expect(
    await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].getTitle()),
  ).toMatch(/ – Local stack$/);
  // The pages of the installation get no API of the app.
  expect(await page.evaluate(() => typeof (window as { ot?: unknown }).ot)).toBe('undefined');

  // Pages, downloads and the next start.
  await page.goto(`${BASE_URL}/properties`);
  await expect(page.getByTestId('property-import')).toBeVisible();
  await page.getByTestId('property-import').click();
  await page.getByTestId('property-import-template-xlsx').click();
  await expect
    .poll(() => readdirSync(downloads).filter((name) => name.endsWith('.xlsx')))
    .toHaveLength(1);
  // The app loads the installation's pages itself: no service worker of the web app (requirement 117).
  expect(
    await page.evaluate(async () => (await navigator.serviceWorker.getRegistrations()).length),
  ).toBe(0);
  await app.close();

  // The next start shows the start page with the last installation first; Enter opens it (requirement 116).
  // Like a browser, the login session ends with the app.
  const again = await launch(data);
  const reopened = await again.firstWindow();
  await expect(reopened.locator('h1')).toHaveText('Choose an installation');
  await expect(reopened.getByTestId(`installation-${BASE_URL}`)).toContainText('Last used');
  await reopened.keyboard.press('Enter');
  await expect(reopened).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await again.close();

  // With "open directly" the start page is skipped.
  const third = await launch(data);
  const start = await third.firstWindow();
  await start.getByTestId('open-directly').check();
  await expect.poll(() => start.evaluate(() => window.ot.openDirectly())).toBe(true);
  await third.close();
  const fourth = await launch(data);
  const direct = await fourth.firstWindow();
  await expect(direct).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await fourth.close();
});

test('lists, removes and keeps installations on the start page', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-e2e-'));
  const app = await launch(data, { OT_DESKTOP_START_PAGE: '1' });
  const page = await app.firstWindow();
  await expect(page.getByTestId('installations').locator('li')).toHaveCount(0);
  await expect(page.locator('#empty')).toBeVisible();

  await page.getByTestId('installation-url').fill(BASE_URL);
  await page.getByTestId('installation-add').click();
  await expect(page).toHaveURL(/openid-connect\/auth/);

  // "Switch installation" in the menu goes back to the list.
  await app.evaluate(({ Menu }) => {
    const item = Menu.getApplicationMenu()
      ?.items.flatMap((menu) => menu.submenu?.items ?? [])
      .find((entry) => entry.accelerator === 'CmdOrCtrl+Shift+O');
    item?.click();
  });
  const entry = page.getByTestId(`installation-${new URL(BASE_URL).origin}`);
  await expect(entry).toContainText(new URL(BASE_URL).host);
  await entry.getByRole('button', { name: 'Remove' }).click();
  await expect(page.getByTestId('installations').locator('li')).toHaveCount(0);
  await app.close();
});

test('opens links to other sites in the system browser', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-e2e-'));
  const app = await launch(data);
  const page = await app.firstWindow();
  await page.getByTestId('installation-url').fill(BASE_URL);
  await page.getByTestId('installation-add').click();
  await expect(page).toHaveURL(/openid-connect\/auth/);
  await app.evaluate(({ shell }) => {
    (globalThis as { opened?: string[] }).opened = [];
    shell.openExternal = async (url: string) => {
      (globalThis as { opened?: string[] }).opened?.push(url);
    };
  });
  const before = page.url();
  await page.evaluate(() => {
    window.location.href = 'https://example.org/';
  });
  await expect
    .poll(() => app.evaluate(() => (globalThis as { opened?: string[] }).opened))
    .toEqual(['https://example.org/']);
  expect(page.url()).toBe(before);
  await app.close();
});

declare global {
  interface Window {
    ot: { list(): Promise<unknown[]>; openDirectly(): Promise<boolean> };
  }
}
