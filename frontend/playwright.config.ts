import { defineConfig, devices } from '@playwright/test';

import { BACKUP_STATUS_ENV } from './e2e/support/backup-status';
import { noTourState } from './e2e/support/no-tour';

const port = 4200;
const isCi = !!process.env['CI'];

/**
 * E2E_BASE_URL runs the tests against an already running application, e.g. the Docker Compose
 * stack (http://localhost:8000). Without it, backend and dev server are started here.
 */
const externalBaseUrl = process.env['E2E_BASE_URL'];

export default defineConfig({
  testDir: './e2e',
  // Always requires PostgreSQL and Keycloak from infra/docker-compose.yml.
  globalSetup: './e2e/support/global-setup.ts',
  fullyParallel: true,
  // A freshly started stack answers slowly at first; a timeout would skip the tests' clean-up and leave data behind.
  timeout: 90_000,
  forbidOnly: isCi,
  retries: isCi ? 2 : 0,
  // In CI also JUnit XML for the check "Test report" (ADR-026); E2E_JUNIT_FILE names the file of a shard.
  reporter: isCi
    ? [
        ['github'],
        ['html', { open: 'never' }],
        ['junit', { outputFile: process.env['E2E_JUNIT_FILE'] ?? 'reports/playwright-junit.xml' }],
      ]
    : 'list',
  use: {
    baseURL: externalBaseUrl ?? `http://localhost:${port}`,
    storageState: noTourState(externalBaseUrl ?? `http://localhost:${port}`),
    trace: 'on-first-retry',
    // Angular Material goes without animations then: a dialog moves the focus to its first field only after its
    // animation, on a busy computer while the test types in another field already.
    contextOptions: { reducedMotion: 'reduce' },
    // Requirement 117: the service worker of the production build would answer requests that tests route or
    // count; e2e/pwa.spec.ts allows it for its own tests.
    serviceWorkers: 'block',
  },
  /*
   * Requirement 090: all tests in Chromium; the core flows (tag @core) also in Firefox and WebKit, the portal (tag
   * @mobile) also on an Android and an iPhone screen. CI runs Chromium in shards and the others in "E2E · browsers".
   */
  projects: [
    // The scenarios (requirement 162) run on their own: npm run e2e:scenarios.
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
      testIgnore: 'scenarios/**',
      // A busy computer needs more than the 5 s of Playwright, above all for the login; as in the other browsers.
      expect: { timeout: 15_000 },
    },
    /*
     * Requirement 162: whole business processes across several users, one after another (they share the demo
     * users), with a long timeout and a trace of every failure.
     */
    {
      name: 'scenarios',
      // A stuck step fails after 30 s instead of waiting for the test timeout.
      use: { ...devices['Desktop Chrome'], trace: 'retain-on-failure', actionTimeout: 30_000 },
      testMatch: 'scenarios/**/*.spec.ts',
      fullyParallel: false,
      timeout: 600_000,
    },
    // Slower than Chromium on the runners, so the expectations wait longer.
    {
      name: 'firefox',
      use: { ...devices['Desktop Firefox'] },
      grep: /@core/,
      expect: { timeout: 15_000 },
    },
    {
      name: 'webkit',
      use: { ...devices['Desktop Safari'] },
      grep: /@core/,
      expect: { timeout: 15_000 },
    },
    {
      name: 'mobile-android',
      use: { ...devices['Pixel 7'] },
      grep: /@mobile/,
      expect: { timeout: 15_000 },
    },
    {
      name: 'mobile-ios',
      use: { ...devices['iPhone 14'] },
      grep: /@mobile/,
      expect: { timeout: 15_000 },
    },
  ],
  webServer: externalBaseUrl
    ? undefined
    : [
        {
          // Profile "dev" with the demo organizations matching the Keycloak demo users.
          command: './gradlew bootRun',
          cwd: '../backend',
          url: 'http://localhost:8080/actuator/health',
          reuseExistingServer: !isCi,
          timeout: 240_000,
          // Emails reach Mailpit (infra/docker-compose.yml) within seconds; the letters test checks them.
          // The backup status page reads a status file written by the test (requirement 083).
          env: { APP_MAIL_DISPATCH_DELAY: 'PT5S', ...BACKUP_STATUS_ENV },
        },
        {
          command: `npm start -- --port ${port}`,
          url: `http://localhost:${port}`,
          reuseExistingServer: !isCi,
          timeout: 120_000,
        },
      ],
});
