import { defineConfig, devices } from '@playwright/test';

/**
 * Browser check of a fresh self-hosted installation (requirement 081), started by
 * infra/self-hosting/test/install-test.sh: OT_BASE_URL is the installation, OT_INVITATION_LINK the link setup.sh
 * showed, MAILPIT_URL the Mailpit of the test. Not part of `npm run e2e`.
 */
export default defineConfig({
  testDir: './self-hosting-test',
  timeout: 120_000,
  retries: 0,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: process.env['OT_BASE_URL'] ?? 'https://localhost',
    // The test installation runs on https://localhost with Caddy's own certificate authority.
    ignoreHTTPSErrors: true,
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
