import { execFileSync } from 'node:child_process';

import { _android as android, type AndroidDevice, type Page, expect, test } from '@playwright/test';

const PACKAGE = 'org.opentenancy.app';
/** The Docker stack, forwarded into the emulator with adb reverse. */
const INSTALLATION = process.env['E2E_INSTALLATION'] ?? 'http://localhost:8000';

let device: AndroidDevice;

test.beforeAll(async () => {
  [device] = await android.devices();
  if (!device) {
    throw new Error('No Android device or emulator (adb devices)');
  }
});

test.afterAll(async () => {
  await device?.close();
});

/** Starts the app with empty storage and returns its window. */
async function start(): Promise<Page> {
  await device.shell(`am force-stop ${PACKAGE}`);
  await device.shell(`pm clear ${PACKAGE}`);
  await device.shell(`am start -n ${PACKAGE}/.MainActivity`);
  const webview = await device.webView({ pkg: PACKAGE });
  const page = await webview.page();
  await expect(page.locator('h1')).toHaveText(/Choose an installation|Installation wählen/);
  return page;
}

async function resumedActivity(): Promise<string> {
  const output = (await device.shell('dumpsys activity activities')).toString();
  return output.split('\n').find((line) => line.includes('ResumedActivity')) ?? '';
}

test('adds an installation, logs in, keeps other sites out and goes back to the list', async () => {
  const page = await start();

  // Wrong addresses are explained and not stored.
  await page.getByTestId('installation-url').fill('ftp://nas.local');
  await page.getByTestId('installation-add').click();
  await expect(page.getByTestId('installation-message')).toHaveText(
    /http:\/\/ or https:\/\/|http:\/\/ oder/,
  );
  await page.getByTestId('installation-url').fill('http://localhost:9');
  await page.getByTestId('installation-add').click();
  await expect(page.getByTestId('installation-message')).toContainText('/device-setup');

  // The installation opens with its login in the app's window.
  await page.getByTestId('installation-url').fill(INSTALLATION);
  await page.getByTestId('installation-name').fill('Docker stack');
  await page.getByTestId('installation-add').click();
  await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#username').fill('manager.a');
  await page.locator('#password').fill('password');
  await page.locator('#password').press('Enter');
  await expect(page.getByTestId('user-menu')).toBeVisible({ timeout: 30_000 });
  expect(new URL(page.url()).origin).toBe(INSTALLATION);

  // Another site opens in the system, the app keeps the installation.
  const before = page.url();
  await page.evaluate(() => {
    window.location.href = 'https://www.example.org/';
  });
  await expect.poll(resumedActivity).not.toContain(PACKAGE);
  // Close the browser (its first-run screen would stay on top) and return to the app.
  await device.shell('am force-stop com.android.chrome');
  await device.shell(`am start -n ${PACKAGE}/.MainActivity`);
  await expect.poll(resumedActivity).toContain(PACKAGE);
  expect(page.url()).toBe(before);

  // Logging out works as in the browser: straight back to the login (requirement 149).
  await page.getByTestId('logout').click();
  await expect(page.locator('#password')).toBeVisible({ timeout: 30_000 });

  // Back on the first page of the installation leads to the list, which kept it.
  for (let i = 0; i < 5 && !page.url().startsWith('https://localhost'); i++) {
    await device.shell('input keyevent KEYCODE_BACK');
    await page.waitForTimeout(1000);
  }
  await expect(page).toHaveURL('https://localhost/');
  await expect(page.getByTestId(`installation-${INSTALLATION}`)).toContainText('Docker stack');
});

/** Adds the stack to a fresh app and logs in as the manager. */
async function addAndLogIn(page: Page): Promise<void> {
  await page.getByTestId('installation-url').fill(INSTALLATION);
  await page.getByTestId('installation-add').click();
  await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#username').fill('manager.a');
  await page.locator('#password').fill('password');
  await page.locator('#password').press('Enter');
  await expect(page.getByTestId('user-menu')).toBeVisible({ timeout: 30_000 });
}

/** The system took over (share menu or viewer); back returns to the app. Returns the system's activity. */
async function handedToTheSystem(): Promise<string> {
  await expect.poll(resumedActivity, { timeout: 15_000 }).not.toContain(PACKAGE);
  const activity = await resumedActivity();
  await device.shell('input keyevent KEYCODE_BACK');
  await expect.poll(resumedActivity).toContain(PACKAGE);
  return activity;
}

test('files open in the system: exports in the share menu, PDFs in a viewer', async () => {
  const page = await start();
  await addAndLogIn(page);

  // Decision 353: a CSV export goes to the share menu.
  await page.goto(`${INSTALLATION}/leases`);
  await page.getByTestId('lease-export').click();
  await page.getByTestId('lease-export-csv').click();
  expect(await handedToTheSystem()).toMatch(/ChooserActivity|intentresolver/i);

  // A PDF opens in the system (a viewer, or the share menu where the device has none).
  await page.goto(`${INSTALLATION}/documents`);
  const pdf = page.locator('[data-testid^="document-row-"]', { hasText: '.pdf' }).first();
  await pdf.locator('[data-testid^="document-open-"]').click();
  // The viewer depends on the device (the emulator: Google's PdfViewerActivity).
  await handedToTheSystem();
});

/** The installation and its Keycloak in the emulator (adb reverse, see TESTING.md); without them it is unreachable. */
function forward(on: boolean): void {
  for (const port of [new URL(INSTALLATION).port || '80', '8180']) {
    execFileSync(
      'adb',
      on ? ['reverse', `tcp:${port}`, `tcp:${port}`] : ['reverse', '--remove', `tcp:${port}`],
    );
  }
}

test('a site inspection continues without network after the app was closed (requirement 223)', async () => {
  const page = await start();
  await addAndLogIn(page);

  // A walk-through of the first property, loaded onto the device; the service worker keeps the program.
  await page.goto(`${INSTALLATION}/properties`);
  await page.locator('[data-testid^="property-row-"]').first().click();
  await page.goto(`${page.url().split('?')[0]}?tab=inspections`);
  // A property has one running walk-through at a time: continue it, or start one.
  await expect(page.getByTestId('site-inspection-new')).toBeVisible();
  const running = page.locator('[data-testid^="site-inspection-open-"]').first();
  if (await running.isVisible()) {
    await running.click();
  } else {
    await page.getByTestId('site-inspection-new').click();
    await page.getByTestId('site-inspection-start').click();
  }
  await expect(page.getByTestId('site-inspection-synced')).toBeVisible({ timeout: 30_000 });
  await expect
    .poll(
      () => page.evaluate(async () => !!(await navigator.serviceWorker.getRegistration())?.active),
      {
        timeout: 60_000,
      },
    )
    .toBe(true);
  const title = await page.getByTestId('site-inspection-title').innerText();

  // The app closed; the installation is unreachable when it opens again.
  forward(false);
  try {
    await device.shell(`am force-stop ${PACKAGE}`);
    await device.shell(`am start -n ${PACKAGE}/.MainActivity`);
    const again = await (await device.webView({ pkg: PACKAGE })).page();
    await again.getByTestId(`installation-${INSTALLATION}`).locator('button.open').click();
    const list = again.getByTestId('offline-site-inspections');
    await expect(list).toBeVisible({ timeout: 30_000 });
    await list.getByTestId('offline-site-inspection').filter({ hasText: title }).click();
    await again
      .getByTestId('site-inspection-item')
      .first()
      .getByTestId('site-inspection-result-OK')
      .click();
    await expect(again.getByTestId('site-inspection-offline')).toBeVisible({ timeout: 15_000 });
  } finally {
    forward(true);
  }
});
