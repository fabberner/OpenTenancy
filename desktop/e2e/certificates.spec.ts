import { execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { type Server, createServer } from 'node:https';
import { type AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { type ElectronApplication, _electron as electron, expect, test } from '@playwright/test';

/** A self-signed certificate for localhost, as the NAS has in "lan" mode (decision 288). */
function certificate(): { key: Buffer; cert: Buffer } {
  const dir = mkdtempSync(join(tmpdir(), 'ot-desktop-cert-'));
  execFileSync(
    'openssl',
    [
      'req',
      '-x509',
      '-newkey',
      'rsa:2048',
      '-nodes',
      '-days',
      '1',
      '-subj',
      '/CN=localhost',
      '-addext',
      'subjectAltName=DNS:localhost',
      '-keyout',
      join(dir, 'key.pem'),
      '-out',
      join(dir, 'cert.pem'),
    ],
    { stdio: 'ignore' },
  );
  return { key: readFileSync(join(dir, 'key.pem')), cert: readFileSync(join(dir, 'cert.pem')) };
}

/** Answers like an installation: version, config and a page. */
async function installation(port = 0): Promise<Server> {
  const server = createServer(certificate(), (request, response) => {
    if (request.url === '/api/v1/system/version') {
      response.setHeader('content-type', 'application/json');
      response.end('{"version":"2026.12.0-test"}');
    } else if (request.url === '/config.json') {
      response.setHeader('content-type', 'application/json');
      response.end('{}');
    } else {
      response.setHeader('content-type', 'text/html');
      response.end('<!doctype html><title>Test installation</title><h1>Installation</h1>');
    }
  });
  await new Promise<void>((resolve) => server.listen(port, '127.0.0.1', resolve));
  return server;
}

async function launch(data: string): Promise<ElectronApplication> {
  const env = Object.fromEntries(
    Object.entries(process.env).filter(
      (entry): entry is [string, string] =>
        entry[0] !== 'ELECTRON_RUN_AS_NODE' && entry[1] !== undefined,
    ),
  );
  const app = await electron.launch({
    args: [join(__dirname, '..')],
    env: { ...env, OT_DESKTOP_DATA: data, OT_DESKTOP_LANGUAGE: 'en' },
  });
  // Dialogs are answered here: "Trust" for the certificate question, the second button otherwise; all are recorded.
  await app.evaluate(({ dialog }) => {
    const shown: string[] = [];
    (globalThis as { shown?: string[] }).shown = shown;
    dialog.showMessageBox = (async (...args: unknown[]) => {
      const options = args[args.length - 1] as { message: string };
      shown.push(options.message);
      return { response: options.message.includes('fingerprint') ? 0 : 1, checkboxChecked: false };
    }) as typeof dialog.showMessageBox;
  });
  return app;
}

const shown = (app: ElectronApplication) =>
  app.evaluate(() => (globalThis as { shown?: string[] }).shown ?? []);

test('trusts a self-signed certificate after confirming its fingerprint and refuses a changed one', async () => {
  const data = mkdtempSync(join(tmpdir(), 'ot-desktop-e2e-'));
  const server = await installation();
  const port = (server.address() as AddressInfo).port;
  const url = `https://localhost:${port}`;

  const app = await launch(data);
  const page = await app.firstWindow();
  await page.getByTestId('installation-url').fill(url);
  await page.getByTestId('installation-add').click();
  await expect(page.locator('h1')).toHaveText('Installation');
  const questions = await shown(app);
  expect(questions).toHaveLength(1);
  expect(questions[0]).toContain(`localhost:${port}`);
  expect(questions[0]).toMatch(/([0-9A-F]{2}:){31}[0-9A-F]{2}/);
  const settings = JSON.parse(readFileSync(join(data, 'settings.json'), 'utf8'));
  expect(Object.keys(settings.installations[0].trusted)).toEqual([`localhost:${port}`]);
  await app.close();
  // The next start opens the installation directly (requirement 116: only when the user chose so).
  writeFileSync(join(data, 'settings.json'), JSON.stringify({ ...settings, openDirectly: true }));

  // The same address with another certificate: refused with a warning, never asked again.
  await new Promise((resolve) => server.close(resolve));
  const other = await installation(port);
  const again = await launch(data);
  await again.firstWindow();
  const window = await again.firstWindow();
  await expect(window.locator('h1')).toHaveText('Choose an installation');
  expect(await shown(again)).toEqual([expect.stringMatching(/differs from the one you trusted/)]);
  await again.close();
  await new Promise((resolve) => other.close(resolve));
});
