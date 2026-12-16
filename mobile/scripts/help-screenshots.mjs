// Screenshots of the app's start page for the help (requirement 120): the bundled page in a phone-sized Chromium,
// German and English, with two saved installations. Capacitor uses localStorage in a browser, so no device is needed.
//   cd mobile && npm run build && node scripts/help-screenshots.mjs
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { extname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';

const www = fileURLToPath(new URL('../www/', import.meta.url));
const images = fileURLToPath(
  new URL('../../frontend/public/help-content/images/', import.meta.url),
);
const types = {
  '.html': 'text/html',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.svg': 'image/svg+xml',
};

const server = createServer((request, response) => {
  const path = request.url === '/' ? 'index.html' : request.url.slice(1).split('?')[0];
  try {
    const body = readFileSync(join(www, path));
    response.writeHead(200, { 'Content-Type': types[extname(path)] ?? 'application/octet-stream' });
    response.end(body);
  } catch {
    response.writeHead(404).end();
  }
}).listen(0);
const base = `http://localhost:${server.address().port}/`;

const settings = {
  installations: [
    { id: '1', url: 'https://verwaltung.example.com', name: 'Hausverwaltung Ahorn' },
    { id: '2', url: 'https://192.168.1.20:8443', name: 'NAS' },
  ],
  lastId: '1',
};

const browser = await chromium.launch();
for (const language of ['en', 'de']) {
  const page = await browser.newPage({
    viewport: { width: 390, height: 844 },
    locale: language === 'de' ? 'de-DE' : 'en-GB',
    isMobile: true,
    hasTouch: true,
  });
  await page.addInitScript((value) => {
    localStorage.setItem('CapacitorStorage.settings', value);
  }, JSON.stringify(settings));
  await page.goto(base);
  await page.locator('.installation').nth(1).waitFor();
  const file = `${images}${language}/phone-and-tablet-app.png`;
  await page.screenshot({ path: file });
  console.log(file);
  await page.close();
}
await browser.close();
server.close();
