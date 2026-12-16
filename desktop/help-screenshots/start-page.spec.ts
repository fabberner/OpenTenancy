import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { type ElectronApplication, _electron as electron, expect, test } from '@playwright/test';

const IMAGES = join(__dirname, '..', '..', 'frontend', 'public', 'help-content', 'images');

/** The start page with two stored installations for the help chapter "Installation and operation" (requirement 099). */
for (const language of ['de', 'en'] as const) {
  test(`start page ${language}`, async () => {
    const data = mkdtempSync(join(tmpdir(), 'ot-desktop-help-'));
    writeFileSync(
      join(data, 'settings.json'),
      JSON.stringify({
        installations: [
          {
            id: '1',
            url: 'https://192.168.1.20:8443',
            name: language === 'de' ? 'Eigene Häuser (NAS)' : 'Own houses (NAS)',
          },
          {
            id: '2',
            url: 'https://verwaltung.example.com',
            name: language === 'de' ? 'Verwaltung Ahornweg' : 'Ahornweg management',
          },
        ],
        // The NAS was used last: first in the list with "Last used" (requirement 116).
        lastId: '1',
        window: { width: 1040, height: 720 },
      }),
    );
    const env = Object.fromEntries(
      Object.entries(process.env).filter(
        (entry): entry is [string, string] =>
          entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
      ),
    );
    const app = await electron.launch({
      args: ['--force-device-scale-factor=1', join(__dirname, '..')],
      env: {
        ...env,
        OT_DESKTOP_DATA: data,
        OT_DESKTOP_LANGUAGE: language,
        OT_DESKTOP_START_PAGE: '1',
      },
      colorScheme: 'light',
    });
    const page = await app.firstWindow();
    await page.getByTestId('installations').locator('li').nth(1).waitFor();
    await expect(page.getByTestId('installations').locator('li').nth(1)).toBeVisible();
    await page.getByTestId('installation-url').fill('https://');
    await page.screenshot({
      path: join(IMAGES, language, 'installation-and-operation-desktop.png'),
      caret: 'hide',
    });
    await app.close();
  });
}

/** Stand-ins for the local parts, so the start page offers "Work on this computer" (requirement 100). */
function fakeLocalResources(): string {
  const dir = mkdtempSync(join(tmpdir(), 'ot-desktop-help-local-'));
  for (const name of ['postgres.tgz', 'postgres.version', 'app.jar']) {
    writeFileSync(join(dir, name), '');
  }
  mkdirSync(join(dir, 'frontend'));
  return dir;
}

async function launch(language: string): Promise<ElectronApplication> {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-help-'));
  writeFileSync(
    join(data, 'settings.json'),
    JSON.stringify({ installations: [], window: { width: 1040, height: 900 } }),
  );
  const env = Object.fromEntries(
    Object.entries(process.env).filter(
      (entry): entry is [string, string] =>
        entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
    ),
  );
  return electron.launch({
    args: ['--force-device-scale-factor=1', join(__dirname, '..')],
    env: {
      ...env,
      OT_DESKTOP_DATA: data,
      OT_DESKTOP_LANGUAGE: language,
      OT_DESKTOP_START_PAGE: '1',
      OT_DESKTOP_LOCAL_RESOURCES: fakeLocalResources(),
    },
    colorScheme: 'light',
  });
}

/** The first start on this computer and the backup settings for the chapter "Desktop app on this computer". */
for (const language of ['de', 'en'] as const) {
  test(`local setup and backup ${language}`, async () => {
    const app = await launch(language);
    const page = await app.firstWindow();
    await page.getByTestId('local-open').click();
    await page
      .getByTestId('local-organization')
      .fill(language === 'de' ? 'Annas Häuser' : "Anna's houses");
    await page.getByTestId('local-name').fill('Anna Ahorn');
    await page.getByTestId('local-email').fill('anna@example.com');
    await page
      .getByTestId('local-folder')
      .fill(
        language === 'de'
          ? 'C:\\Users\\Anna\\Documents\\OpenTenancy'
          : 'C:\\Users\\Anna\\Documents\\OpenTenancy',
      );
    await page.locator('#local').scrollIntoViewIfNeeded();
    await expect(page.locator('#local')).toBeVisible();
    await page.locator('#local').screenshot({
      path: join(IMAGES, language, 'desktop-local-setup.png'),
      caret: 'hide',
    });

    await page.goto(`${page.url().replace(/start\.html.*$/, 'backup.html')}?lang=${language}`);
    await page
      .getByTestId('backup-folder')
      .fill(language === 'de' ? 'E:\\Sicherung OpenTenancy' : 'E:\\OpenTenancy backup');
    await page.screenshot({
      path: join(IMAGES, language, 'desktop-local-backup.png'),
      caret: 'hide',
    });
    await app.close();
  });
}

/** The loading screen in the middle of "Moving in", always at the same moment (requirement 212). */
for (const language of ['de', 'en'] as const) {
  test(`loading screen ${language}`, async () => {
    const app = await launch(language);
    const page = await app.firstWindow();
    await page.getByTestId('local-open').waitFor();
    await app.evaluate(
      ({ BrowserWindow }, [file, lang]) =>
        BrowserWindow.getAllWindows()[0].loadFile(file, { query: { lang, scene: 'day' } }),
      [join(__dirname, '..', 'static', 'starting.html'), language],
    );
    await expect(page.locator('.sign').first()).not.toBeEmpty();
    await page.evaluate(() => {
      for (const animation of document.getAnimations()) {
        const loop = animation.effect?.getTiming().iterations === Infinity;
        animation.pause();
        animation.currentTime = loop ? 0 : 9900;
      }
      const step = document.getElementById('step');
      if (step) {
        step.textContent =
          document.documentElement.lang === 'de' ? 'Anwendung starten' : 'Starting the application';
      }
    });
    await page.screenshot({ path: join(IMAGES, language, 'desktop-local-starting.png') });
    await app.close();
  });
}
