import { Page, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { openDialog, settle } from '../help-screenshots/support/shoot';

/**
 * Screenshots of the product website (requirement 085): `npm run website:screenshots` writes
 * `src/assets/screenshots/<language>/<name>-<theme>.png` of the website repository (fabberner/OpenTenancyWebsite,
 * ADR-065), checked out at `OT_WEBSITE_DIR` (default `../../OpenTenancyWebsite`, next to this repository), with the
 * demo data of profile "dev", in both
 * languages. The website shows light screenshots only; the dashboard is also taken in dark mode for the feature
 * "Light and dark" (requirement 105). Not part of CI; the images are committed. Regenerate them when a pictured page
 * changes (decision 259).
 */
const LANGUAGES = ['de', 'en'] as const;
const THEMES = ['light', 'dark'] as const;
const LOCALES = { de: 'de-DE', en: 'en-US' } as const;
const OUTPUT = `${process.env['OT_WEBSITE_DIR'] ?? '../../OpenTenancyWebsite'}/src/assets/screenshots`;

type Language = (typeof LANGUAGES)[number];
type Theme = (typeof THEMES)[number];

/**
 * Opens the detail page of the first row of the list on the page (or the first row with the text). Lists re-render
 * while their data load, so the click is repeated until the address is the detail page.
 */
async function openRow(page: Page, detail: RegExp, text?: string): Promise<void> {
  const rows = page.getByRole('row').filter({ has: page.getByRole('cell') });
  await expect(async () => {
    const row = text ? rows.filter({ hasText: text }).first() : rows.first();
    await row.click({ timeout: 2000 });
    await expect(page).toHaveURL(detail, { timeout: 2000 });
  }).toPass({ timeout: 30_000 });
}

for (const language of LANGUAGES) {
  for (const theme of THEMES) {
    test.describe(`${language} ${theme}`, () => {
      test.use({ locale: LOCALES[language], colorScheme: theme });
      test.beforeEach(async ({ page }) => {
        await page.addInitScript(
          ([lang, mode]) => {
            try {
              localStorage.setItem('ot.language', lang);
              localStorage.setItem('ot.theme', mode);
            } catch {
              // The Keycloak page of another origin may not allow storage.
            }
          },
          [language, theme],
        );
      });

      const shoot = async (page: Page, name: string) => {
        await page.mouse.move(0, 0);
        await settle(page);
        // Confirmations such as "Changes saved" disappear after a few seconds.
        await expect(page.locator('mat-snack-bar-container')).toHaveCount(0, { timeout: 15_000 });
        await page.screenshot({
          path: `${OUTPUT}/${language}/${name}-${theme}.png`,
          animations: 'disabled',
          caret: 'hide',
        });
      };

      test('staff', async ({ page }) => {
        await login(page, USERS.adminA, '/');
        await expect(page.locator('canvas').first()).toBeVisible();
        await shoot(page, 'dashboard');
        // In dark mode only the dashboard (requirement 105).
        if (theme === 'dark') {
          return;
        }

        await page.goto('/properties');
        await shoot(page, 'properties');
        // Requirement 137: the picture tiles; the list view again for the following steps.
        await page.getByTestId('property-view-grid').click();
        await shoot(page, 'properties-grid');
        await page.getByTestId('property-view-list').click();
        // Requirement 141: the global search.
        await page.getByTestId('search-open').click();
        await page.getByTestId('search-input').fill('lind');
        await expect(page.locator('[role="option"]').first()).toBeVisible();
        await shoot(page, 'search');
        await page.keyboard.press('Escape');
        await expect(page.locator('mat-dialog-container')).toHaveCount(0);
        await openRow(page, /\/properties\/\d+$/, 'Lindenhof');
        await shoot(page, 'property');

        await page.goto('/properties');
        await openRow(page, /\/properties\/\d+$/, 'Ahornweg 5');
        await openTab(page, 'property-tab-weg');
        await page.getByTestId('community-open').click();
        await expect(page.getByTestId('community-title')).toBeVisible();
        await page.locator('[data-testid^="budget-2"]').first().click();
        await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
        await shoot(page, 'community');

        await page.goto('/leases');
        await openRow(page, /\/leases\/\d+/);
        await shoot(page, 'lease');

        await page.goto('/accounting/dunning');
        await shoot(page, 'open-items');

        // A statement run of last year for the demo property (as in the help), deleted again at the end.
        await page.goto('/accounting/statements');
        await openDialog(page, page.getByTestId('run-add'));
        await page.getByTestId('run-property').click();
        await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
        await page.getByTestId('run-save').click();
        await expect(page.getByTestId('run-title')).toContainText('Wohnanlage Lindenhof');
        // Requirement 147: step 4 of the flow, calculated.
        await page.getByTestId('flow-step-4').click();
        await page.getByTestId('run-calculate').click();
        await expect(page.getByTestId('run-not-calculated')).toHaveCount(0);
        await shoot(page, 'statement');
        await page.getByTestId('run-delete').click();
        await page.getByTestId('confirm-ok').click();
        await expect(page.getByTestId('runs')).toBeVisible();

        await page.goto('/tasks');
        await shoot(page, 'tasks');

        await page.goto('/processes');
        await shoot(page, 'processes');

        await page.goto('/reports/letting');
        await expect(page.locator('canvas').first()).toBeVisible();
        await shoot(page, 'reports');

        await page.goto('/settings/templates');
        await page.getByTestId(`document-template-DUNNING_LETTER-${language}`).click();
        await expect(page.getByTestId('document-template-page-0')).toBeVisible({ timeout: 30_000 });
        await shoot(page, 'templates');
      });

      test('login', async ({ page }) => {
        // Requirement 224: the staff login of the installation, at noon, so that it is light (decision 394).
        test.skip(theme === 'dark', 'the website shows the login page in light mode only');
        await page.clock.setFixedTime(new Date('2026-12-03T12:00:00+01:00'));
        await page.goto('/');
        // The first login page of a fresh Keycloak takes a while.
        await expect(page.locator('#username')).toBeVisible({ timeout: 30_000 });
        await expect(page.locator('html')).toHaveAttribute('data-daytime', 'day');
        await shoot(page, 'login');
      });

      test('tenant portal', async ({ page }) => {
        // Skipped in dark mode: the website shows the portal in light mode only.
        test.skip(theme === 'dark', 'the website shows the portal in light mode only');
        await page.setViewportSize({ width: 390, height: 844 });
        await login(page, USERS.tenantA, '/portal');
        await shoot(page, 'portal-tenant');
      });

      test('owner portal', async ({ page }) => {
        // Skipped in dark mode: the website shows the portal in light mode only.
        test.skip(theme === 'dark', 'the website shows the portal in light mode only');
        await login(page, USERS.ownerA, '/portal/development');
        await expect(page.locator('canvas').first()).toBeVisible();
        await shoot(page, 'portal-owner');
      });
    });
  }
}
