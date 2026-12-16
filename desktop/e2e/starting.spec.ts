import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import {
  type ElectronApplication,
  type Page,
  _electron as electron,
  expect,
  test,
} from '@playwright/test';

/** The loading screen (requirement 212), without a real start: the steps are sent by the test. */
async function launch(language = 'en'): Promise<ElectronApplication> {
  const inherited = Object.fromEntries(
    Object.entries(process.env).filter(
      (entry): entry is [string, string] =>
        entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
    ),
  );
  return electron.launch({
    args: [join(__dirname, '..')],
    env: {
      ...inherited,
      OT_DESKTOP_DATA: mkdtempSync(join(tmpdir(), 'ot-desktop-starting-')),
      OT_DESKTOP_LANGUAGE: language,
      OT_DESKTOP_START_PAGE: '1',
    },
  });
}

async function showScene(app: ElectronApplication, page: Page, scene: string, lang = 'en') {
  await app.evaluate(
    ({ BrowserWindow }, [file, name, language]) =>
      BrowserWindow.getAllWindows()[0].loadFile(file, { query: { lang: language, scene: name } }),
    [join(__dirname, '..', 'static', 'starting.html'), scene, lang],
  );
  await expect(page.locator('h1')).not.toBeEmpty();
}

const step = (app: ElectronApplication, name: string) =>
  app.evaluate(
    ({ BrowserWindow }, value) =>
      BrowserWindow.getAllWindows()[0].webContents.send('ot:step', value),
    name,
  );

/** Time and speed of the film (`film` in starting.js). */
const film = (page: Page) =>
  page.evaluate<{ time: number; speed: number; count: number }>(
    '({ time: Number(film[0].currentTime), speed: film[0].playbackRate, count: film.length })',
  );

test('shows a film for each time of day and follows the steps of the start', async () => {
  const app = await launch();
  const page = await app.firstWindow();
  await page.getByTestId('installation-add').waitFor();
  const problems: string[] = [];
  page.on('pageerror', (error) => problems.push(error.message));
  page.on('console', (message) => {
    if (message.type() === 'error') {
      problems.push(message.text());
    }
  });
  page.on('requestfailed', (request) => problems.push(request.url()));

  for (const scene of ['morning', 'evening', 'day']) {
    await showScene(app, page, scene);
    await expect(page.locator('body')).toHaveClass(scene);
    expect((await film(page)).count).toBeGreaterThan(5);
  }
  const words = page.getByTestId('starting-step');
  await expect(page.locator('h1')).toHaveText('OpenTenancy is starting …');
  await expect(words).toHaveText('Preparing the programs');
  await expect(page.locator('.sign').first()).toHaveText('To let');

  // The step takes longer than its part of the film: the film waits there.
  await expect.poll(async () => (await film(page)).speed, { timeout: 10_000 }).toBeLessThan(0.2);
  const waiting = (await film(page)).time;
  expect(waiting).toBeGreaterThan(2000);
  expect(waiting).toBeLessThanOrEqual(3050);

  // The start is ahead: the film runs faster, without a jump, and then at its own speed to the end.
  await step(app, 'database');
  await step(app, 'backend');
  await expect(words).toHaveText('Starting the application');
  expect((await film(page)).time).toBeLessThan(waiting + 1500);
  await expect.poll(async () => (await film(page)).speed).toBeGreaterThan(1.5);
  await expect.poll(async () => (await film(page)).time, { timeout: 20_000 }).toBe(14_000);
  await expect(page.locator('.sign.let')).toHaveCSS('opacity', '1');
  expect(problems).toEqual([]);
  await app.close();
});

test('speaks German, and stands still for people who want less motion', async () => {
  const app = await launch('de');
  const page = await app.firstWindow();
  await page.getByTestId('installation-add').waitFor();
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await showScene(app, page, 'day', 'de');
  await expect(page.locator('html')).toHaveAttribute('lang', 'de');
  await expect(page.locator('h1')).toHaveText('OpenTenancy startet …');
  await expect(page.getByTestId('starting-step')).toHaveText('Programme vorbereiten');
  await expect(page.locator('.sign.let')).toHaveText('Vermietet');
  // The last picture of the scene at once.
  expect((await film(page)).time).toBe(14_000);
  await expect(page.locator('.sign.let')).toHaveCSS('opacity', '1');
  await expect(page.locator('.wave')).toHaveCSS('animation-name', 'none');
  await app.close();
});
