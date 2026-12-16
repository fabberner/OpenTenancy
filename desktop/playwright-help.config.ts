import { defineConfig } from '@playwright/test';

/** Help screenshots of the desktop app (requirement 099): `npm run help:screenshots`. */
export default defineConfig({
  testDir: './help-screenshots',
  timeout: 60_000,
  workers: 1,
  reporter: 'list',
});
