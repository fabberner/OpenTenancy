import { defineConfig } from '@playwright/test';

/**
 * Android emulator tests of the app (requirement 120). They need a running emulator with the debug APK installed
 * and the Docker stack forwarded into it (`adb reverse tcp:8000 tcp:8000`, `adb reverse tcp:8180 tcp:8180`); see
 * mobile/TESTING.md. iOS is checked by hand with the checklist there.
 */
export default defineConfig({
  testDir: './e2e',
  workers: 1,
  timeout: 120_000,
  reporter: 'list',
});
