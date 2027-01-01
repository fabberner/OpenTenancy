import {
  chmodSync,
  existsSync,
  mkdtempSync,
  readFileSync,
  readdirSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import {
  type ElectronApplication,
  type Page,
  _electron as electron,
  expect,
  test,
} from '@playwright/test';

/**
 * The desktop app on this computer (requirement 100): bundled PostgreSQL and Java, prepared with
 * `npm run prepare:local` (or OT_DESKTOP_LOCAL_RESOURCES). Skipped when the parts are missing.
 */
/** A packaged app to test instead of the sources (its own resources then), e.g. release/mac-arm64/…/MacOS/…. */
const EXECUTABLE = process.env['OT_DESKTOP_EXECUTABLE'];
const RESOURCES =
  process.env['OT_DESKTOP_LOCAL_RESOURCES'] ?? join(__dirname, '..', 'build', 'local');
// Skipped without a packaged app or prepared local parts (app.jar): there is nothing to start.
test.skip(
  !EXECUTABLE && !existsSync(join(RESOURCES, 'app.jar')),
  'local parts not prepared (npm run prepare:local)',
);
test.setTimeout(300_000);

async function launch(
  data: string,
  downloads: string,
  extra: Record<string, string> = { OT_DESKTOP_NO_BACKUP_WARNING: '1' },
): Promise<ElectronApplication> {
  const env = Object.fromEntries(
    Object.entries(process.env).filter(
      (entry): entry is [string, string] =>
        entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
    ),
  );
  const common = {
    ...env,
    OT_DESKTOP_DATA: data,
    OT_DESKTOP_LANGUAGE: 'en',
    OT_DESKTOP_DOWNLOADS: downloads,
    ...extra,
  };
  return EXECUTABLE
    ? electron.launch({ executablePath: EXECUTABLE, env: common })
    : electron.launch({
        args: ['-r', join(__dirname, 'keyring.cjs'), join(__dirname, '..')],
        env: { ...common, OT_DESKTOP_LOCAL_RESOURCES: RESOURCES },
      });
}

async function logIn(page: Page, password: string): Promise<void> {
  await expect(page.locator('#username')).toBeVisible({ timeout: 180_000 });
  await page.locator('#username').fill('anna@example.com');
  await page.locator('#password').fill(password);
  // Enter submits the login of the local app (requirement 223, decision 645).
  await page.locator('#password').press('Enter');
  await expect(page.getByTestId('user-name')).toHaveText('Anna Admin', { timeout: 60_000 });
  // The first login offers the tour (requirement 052).
  const never = page.getByTestId('tour-never');
  if (
    await never.waitFor({ timeout: 5_000 }).then(
      () => true,
      () => false,
    )
  ) {
    await never.click();
  }
}

test('sets up the app on this computer, keeps the data after a restart and changes the password', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-local-'));
  const folder = join(data, 'OpenTenancy');
  const downloads = mkdtempSync(join(tmpdir(), 'ot-desktop-downloads-'));

  const app = await launch(data, downloads);
  const page = await app.firstWindow();
  await page.getByTestId('local-open').click();
  await page.getByTestId('local-organization').fill("Anna's houses");
  await page.getByTestId('local-name').fill('Anna Admin');
  await page.getByTestId('local-email').fill('anna@example.com');
  await page.getByTestId('local-password').fill('first-password-1');
  await page.getByTestId('local-password-repeat').fill('first-password-2');
  await page.getByTestId('local-folder').fill(folder);
  await page.getByTestId('local-submit').click();
  await expect(page.getByTestId('local-message')).toHaveText('The passwords do not match.');
  await page.getByTestId('local-password-repeat').fill('first-password-1');
  await page.getByTestId('local-submit').click();

  await logIn(page, 'first-password-1');
  // No portal in the local app; the users page adds users with a password.
  await page.goto(page.url().replace(/\/[^/]*$/, '/settings/users'));
  await expect(page.getByTestId('user-invite')).toHaveText(/New user/);
  await expect(page.getByTestId('invitation-table')).toHaveCount(0);

  await page.goto(page.url().replace(/\/settings\/users.*$/, '/properties'));
  await page.getByTestId('property-create').click();
  await page.getByTestId('property-name').fill('Lindenhof');
  await page.getByTestId('address-street').fill('Lindenstraße');
  await page.getByTestId('address-house-number').fill('4');
  await page.getByTestId('address-zip-code').fill('10115');
  await page.getByTestId('address-city').fill('Berlin');
  await page.getByTestId('property-save').click();
  await expect(page.getByTestId('property-title')).toHaveText('Lindenhof');

  await page.getByTestId('user-menu').click();
  await page.getByTestId('change-password').click();
  await page.getByTestId('password-current').fill('first-password-1');
  await page.getByTestId('password-new').fill('second-password-2');
  await page.getByTestId('password-repeat').fill('second-password-2');
  await page.getByTestId('password-save').click();
  await expect(page.getByTestId('password-save')).toHaveCount(0);
  await app.close();

  // The data folder holds database, documents and logs; the password file of the first start is gone.
  expect(readdirSync(folder).sort()).toEqual(
    expect.arrayContaining(['database', 'documents', 'logs', 'secrets']),
  );
  expect(existsSync(join(folder, '.first-password'))).toBe(false);

  // An update of the app (another version than the last start) copies the database before the migrations.
  writeFileSync(join(folder, 'app-version'), '2026.11.0-alpha.1');
  // Open the installation directly at the next start (requirement 116; by default the start page is shown).
  const settingsFile = join(data, 'settings.json');
  writeFileSync(
    settingsFile,
    JSON.stringify({ ...JSON.parse(readFileSync(settingsFile, 'utf8')), openDirectly: true }),
  );
  const again = await launch(data, downloads);
  const reopened = await again.firstWindow();
  await logIn(reopened, 'second-password-2');
  await reopened.goto(reopened.url().replace(/\/[^/]*$/, '/properties'));
  await expect(reopened.getByText('Lindenhof')).toBeVisible();
  expect(existsSync(join(folder, 'before-update', 'PG_VERSION'))).toBe(true);
  expect(readFileSync(join(folder, 'app-version'), 'utf8')).not.toBe('2026.11.0-alpha.1');
  await again.close();
});

/** After a restart of the backend the login is kept (the signing key is in the secrets). */
async function backInTheApp(page: Page): Promise<void> {
  await page.waitForURL(/starting\.html/, { timeout: 60_000 });
  await expect(page.getByTestId('user-name')).toHaveText('Anna Admin', { timeout: 180_000 });
  await expect(page.locator('#username')).toHaveCount(0);
}

/** Answers native dialogs: "Later" where it is offered (warnings), otherwise the first button; all recorded. */
async function answerDialogs(app: ElectronApplication): Promise<void> {
  await app.evaluate(({ dialog }) => {
    const shown: string[] = [];
    (globalThis as { shown?: string[] }).shown = shown;
    dialog.showMessageBox = (async (...args: unknown[]) => {
      const options = args[args.length - 1] as { message: string; buttons?: string[] };
      shown.push(options.message);
      return {
        response: Math.max(0, options.buttons?.indexOf('Later') ?? 0),
        checkboxChecked: false,
      };
    }) as typeof dialog.showMessageBox;
  });
}

async function setUp(page: Page, folder: string): Promise<void> {
  await page.getByTestId('local-open').click();
  await page.getByTestId('local-organization').fill("Anna's houses");
  await page.getByTestId('local-name').fill('Anna Admin');
  await page.getByTestId('local-email').fill('anna@example.com');
  await page.getByTestId('local-password').fill('first-password-1');
  await page.getByTestId('local-password-repeat').fill('first-password-1');
  await page.getByTestId('local-folder').fill(folder);
  await page.getByTestId('local-submit').click();
}

async function openSettings(app: ElectronApplication, label: string, title: string): Promise<Page> {
  const opened = app.waitForEvent('window');
  await app.evaluate(({ Menu }, wanted) => {
    const item = Menu.getApplicationMenu()
      ?.items.flatMap((menu) => menu.submenu?.items ?? [])
      .find((entry) => entry.label === wanted);
    item?.click();
  }, label);
  const page = await opened;
  await expect(page.locator('h1')).toHaveText(title);
  return page;
}

/** Clicks a button after which the app closes the settings window, sometimes before Playwright has finished the click. */
async function clickAndClose(settings: Page, testId: string): Promise<void> {
  const closed = settings.waitForEvent('close', { timeout: 60_000 });
  const clicked = settings
    .getByTestId(testId)
    .click()
    .catch((error: unknown) => {
      if (!settings.isClosed()) {
        throw error;
      }
    });
  await Promise.all([closed, clicked]);
}

const openBackup = (app: ElectronApplication) => openSettings(app, 'Backup …', 'Backup');

async function createProperty(page: Page, name: string): Promise<void> {
  await page.goto(new URL('/properties', page.url()).toString());
  await page.getByTestId('property-create').click();
  await page.getByTestId('property-name').fill(name);
  await page.getByTestId('address-street').fill('Ahornweg');
  await page.getByTestId('address-house-number').fill('5');
  await page.getByTestId('address-zip-code').fill('04109');
  await page.getByTestId('address-city').fill('Leipzig');
  await page.getByTestId('property-save').click();
  await expect(page.getByTestId('property-title')).toHaveText(name);
}

test('backs up encrypted and restores the data of that time (decision 294)', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-local-'));
  const backups = mkdtempSync(join(tmpdir(), 'ot-desktop-backups-'));
  const downloads = mkdtempSync(join(tmpdir(), 'ot-desktop-downloads-'));
  const app = await launch(data, downloads, {});
  await answerDialogs(app);
  const page = await app.firstWindow();
  await setUp(page, join(data, 'OpenTenancy'));
  await logIn(page, 'first-password-1');
  // Without a backup the start warns (and "Later" was chosen).
  await expect
    .poll(() => app.evaluate(() => (globalThis as { shown?: string[] }).shown))
    .toEqual([expect.stringMatching(/No backup is set up/)]);
  await createProperty(page, 'Lindenhof');

  const settings = await openBackup(app);
  await expect(settings.getByTestId('backup-last')).toHaveText('No backup yet.');
  await settings.getByTestId('backup-folder').fill(backups);
  await settings.getByTestId('backup-password').fill('backup-password-1');
  await settings.getByTestId('backup-password-repeat').fill('backup-password-1');
  await settings.getByTestId('backup-save').click();
  await expect(settings.getByTestId('backup-message')).toHaveText('Saved.');
  await clickAndClose(settings, 'backup-now');

  // The app stops, backs up and starts again; the login stays.
  await backInTheApp(page);
  expect(readdirSync(backups).filter((name) => name.endsWith('.otbackup'))).toHaveLength(1);
  await createProperty(page, 'Ahornhof');

  const restore = await openBackup(app);
  await expect(restore.getByTestId('backup-item')).toHaveCount(1);
  await restore.getByTestId('restore-password').fill('wrong-password');
  await restore.getByTestId('restore').click();
  await expect(restore.getByTestId('backup-message')).toHaveText(
    'The password does not fit this backup.',
  );
  await restore.getByTestId('restore-password').fill('backup-password-1');
  await clickAndClose(restore, 'restore');

  await backInTheApp(page);
  await page.goto(new URL('/properties', page.url()).toString());
  await expect(page.getByText('Lindenhof')).toBeVisible();
  await expect(page.getByText('Ahornhof')).toHaveCount(0);
  expect(readdirSync(join(data, 'OpenTenancy'))).toContain('before-restore');

  // The SMTP account of the user (decision 293): stored with the password encrypted, applied by a restart.
  const mail = await openSettings(app, 'Sending emails …', 'Sending emails');
  await mail.getByTestId('mail-host').fill('smtp.example.com');
  await mail.getByTestId('mail-port').fill('587');
  await mail.getByTestId('mail-username').fill('anna');
  await mail.getByTestId('mail-password').fill('smtp-secret');
  await mail.getByTestId('mail-from').fill('anna@example.com');
  await clickAndClose(mail, 'mail-save');
  await backInTheApp(page);
  const stored = JSON.parse(readFileSync(join(data, 'settings.json'), 'utf8'));
  expect(stored.installations[0].mail).toMatchObject({
    host: 'smtp.example.com',
    port: 587,
    username: 'anna',
  });
  expect(JSON.stringify(stored)).not.toContain('smtp-secret');
  expect(JSON.stringify(stored)).not.toContain('backup-password');

  // A failed backup is shown at once when it was started by hand, and at the next start when it was made on quit
  // (decision 587).
  const lastMessage = (of: ElectronApplication) =>
    of.evaluate(() => (globalThis as { shown?: string[] }).shown?.at(-1) ?? '');
  chmodSync(backups, 0o500);
  const failing = await openBackup(app);
  await clickAndClose(failing, 'backup-now');
  await backInTheApp(page);
  await expect.poll(() => lastMessage(app)).toMatch(/did not work: The app may not write there/);
  await expect((await openBackup(app)).getByTestId('backup-failure')).toContainText('did not work');
  await app.close();
  const failure = () =>
    JSON.parse(readFileSync(join(data, 'settings.json'), 'utf8')).installations[0].backup.failure;
  expect(failure()).toMatchObject({ reason: 'permission' });

  const again = await launch(data, downloads, {});
  await answerDialogs(again);
  const start = await again.firstWindow();
  await start.getByRole('button', { name: 'Open', exact: true }).first().click();
  await expect
    .poll(() => lastMessage(again), { timeout: 120_000 })
    .toMatch(/did not work[\s\S]*The last backup that worked is from/);

  // The next backup on quit works again, and the failure is gone.
  chmodSync(backups, 0o700);
  const before = readdirSync(backups).length;
  await again.close();
  expect(failure()).toBeUndefined();
  expect(readdirSync(backups)).toHaveLength(before + 1);
  expect(readdirSync(backups).filter((name) => name.endsWith('.partial'))).toEqual([]);
});

test('a database that does not start offers the restore (requirement 100)', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-local-'));
  const folder = join(data, 'OpenTenancy');
  const backups = mkdtempSync(join(tmpdir(), 'ot-desktop-backups-'));
  const downloads = mkdtempSync(join(tmpdir(), 'ot-desktop-downloads-'));
  const app = await launch(data, downloads);
  const page = await app.firstWindow();
  await setUp(page, folder);
  await logIn(page, 'first-password-1');
  await createProperty(page, 'Lindenhof');
  const settings = await openBackup(app);
  await settings.getByTestId('backup-folder').fill(backups);
  await settings.getByTestId('backup-password').fill('backup-password-1');
  await settings.getByTestId('backup-password-repeat').fill('backup-password-1');
  await settings.getByTestId('backup-save').click();
  await expect(settings.getByTestId('backup-message')).toHaveText('Saved.');
  await app.close();
  expect(readdirSync(backups).filter((name) => name.endsWith('.otbackup'))).toHaveLength(1);

  // A damaged control file: PostgreSQL refuses to start the cluster.
  writeFileSync(join(folder, 'database', 'global', 'pg_control'), 'damaged');
  const again = await launch(data, downloads);
  await answerDialogs(again);
  const start = await again.firstWindow();
  const backupWindow = again.waitForEvent('window', { timeout: 180_000 });
  await start.getByRole('button', { name: 'Open', exact: true }).first().click();

  // The message names the log file and its first button, "Restore from backup …", opens the backup window.
  const restore = await backupWindow;
  await expect(restore.locator('h1')).toHaveText('Backup');
  const shown = await again.evaluate(() => (globalThis as { shown?: string[] }).shown ?? []);
  expect(shown[0]).toContain('The database of OpenTenancy did not start');
  expect(shown[0]).toContain(join(folder, 'logs', 'postgres.log'));
  // Not running, so not backed up: the backup would hold the damaged data.
  await expect(restore.getByTestId('backup-now')).toBeHidden();
  await expect(restore.getByTestId('backup-item')).toHaveCount(1);
  await restore.getByTestId('restore-password').fill('backup-password-1');
  await clickAndClose(restore, 'restore');

  // The app starts with the data of the backup; the damaged folder is kept.
  await logIn(start, 'first-password-1');
  await start.goto(new URL('/properties', start.url()).toString());
  await expect(start.getByText('Lindenhof')).toBeVisible();
  expect(
    readFileSync(join(folder, 'before-restore', 'database', 'global', 'pg_control'), 'utf8'),
  ).toBe('damaged');
  await again.close();
});

test('exports automatically into a folder chosen in the menu (requirement 206)', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-local-'));
  const exports = mkdtempSync(join(tmpdir(), 'ot-desktop-exports-'));
  const downloads = mkdtempSync(join(tmpdir(), 'ot-desktop-downloads-'));
  const app = await launch(data, downloads);
  await answerDialogs(app);
  await app.evaluate(({ dialog }, folder) => {
    dialog.showOpenDialog = (async () => ({
      canceled: false,
      filePaths: [folder],
    })) as typeof dialog.showOpenDialog;
  }, exports);
  const page = await app.firstWindow();
  await setUp(page, join(data, 'OpenTenancy'));
  await logIn(page, 'first-password-1');
  await createProperty(page, 'Lindenhof');
  const settings = () => page.goto(new URL('/settings', page.url()).toString());
  await settings();
  await expect(page.getByTestId('export-schedule-no-folder')).toContainText('menu of the app');

  await app.evaluate(({ Menu }) =>
    Menu.getApplicationMenu()
      ?.items.flatMap((menu) => menu.submenu?.items ?? [])
      .find((entry) => entry.label === 'Folder for the export …')
      ?.click(),
  );
  await backInTheApp(page);
  await settings();
  await page.getByTestId('export-schedule-edit').click();
  // The secrets of the installation include the key that stores the password.
  await page.getByTestId('export-schedule-password').fill('Geheim-2026!');
  await page.getByTestId('export-schedule-save').click();
  await expect(page.getByTestId('export-schedule-facts')).toContainText(exports);

  // Switching it on writes the first export.
  await expect
    .poll(() => readdirSync(exports), { timeout: 60_000 })
    .toEqual([expect.stringMatching(/^opentenancy-export-[\d-]+\.zip$/)]);
  await app.close();
});
