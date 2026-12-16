import { defineConfig } from '@playwright/test';

import help from './playwright-help.config';

/**
 * Screenshots of the product website (requirement 085): `npm run website:screenshots`. Same servers as the help
 * screenshots (fresh database with the demo data, port 8080 must be free); the pictures go straight to the website
 * repository (OT_WEBSITE_DIR, default ../../OpenTenancyWebsite: src/assets/screenshots, ADR-065), outside the watched
 * folders of the dev server.
 */
export default defineConfig({
  ...help,
  testDir: './website-screenshots',
  globalTeardown: undefined,
  projects: [
    {
      name: 'website-screenshots',
      use: {
        ...help.projects?.[0]?.use,
        viewport: { width: 1280, height: 800 },
      },
    },
  ],
});
