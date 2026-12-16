import { defineConfig } from '@playwright/test';

/**
 * E2E tests of the desktop app (requirement 099): they start the built app with Electron and open the installation at
 * E2E_BASE_URL (default: the Docker stack, http://localhost:8000).
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 90_000,
  workers: 1,
  reporter: process.env['CI'] ? [['github'], ['html', { open: 'never' }]] : 'list',
});
