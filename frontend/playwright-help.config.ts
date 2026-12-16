import { defineConfig, devices } from '@playwright/test';

import base from './playwright.config';
import { BACKUP_STATUS_ENV } from './e2e/support/backup-status';
import { exportFolderEnv } from './e2e/support/export-folder';
import { noTourState } from './e2e/support/no-tour';

const port = 4200;

/**
 * Screenshots of the user documentation (requirement 033): `npm run help:screenshots`, one chapter with
 * `npm run help:screenshots -- --grep <chapter>`. Not part of CI; the images are committed in
 * public/help-content/images/<language>/.
 *
 * The backend runs against a fresh database (`bootTestRun`, Testcontainers) with the demo data of profile "dev",
 * so the screenshots never show data left over by E2E tests or real data. Port 8080 must be free.
 */
export default defineConfig({
  ...base,
  use: {
    baseURL: `http://localhost:${port}`,
    storageState: noTourState(`http://localhost:${port}`),
    // Always light, whatever the machine is set to (requirement 105); the app's theme follows the system by default.
    colorScheme: 'light',
  },
  webServer: [
    {
      command: "./gradlew bootTestRun --args='--spring.profiles.active=dev'",
      cwd: '../backend',
      url: 'http://localhost:8080/actuator/health',
      reuseExistingServer: false,
      timeout: 300_000,
      // The backup status page reads a status file written by the screenshot (requirement 083).
      env: { ...BACKUP_STATUS_ENV, ...exportFolderEnv() },
    },
    {
      command: `npm start -- --port ${port}`,
      url: `http://localhost:${port}`,
      reuseExistingServer: true,
      timeout: 120_000,
    },
  ],
  testDir: './help-screenshots',
  globalTeardown: './help-screenshots/support/teardown.ts',
  // Screenshots of one language must not interfere with each other's data.
  fullyParallel: false,
  workers: 1,
  retries: 0,
  // One test per chapter and language takes many screenshots.
  timeout: 300_000,
  reporter: 'list',
  projects: [
    {
      name: 'help-screenshots',
      use: {
        ...devices['Desktop Chrome'],
        viewport: { width: 1280, height: 800 },
        deviceScaleFactor: 1,
        reducedMotion: 'reduce',
      },
    },
  ],
});
