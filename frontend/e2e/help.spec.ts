import { expect, test } from '@playwright/test';

import { keepLanguageInBrowser } from './support/language';
import { USERS, login } from './support/login';
import { portalNav } from './support/portal-nav';

/** Help area (requirement 033): menu entry, chapters, search, context help and language. */
test.describe('help', () => {
  test('opens "Getting started" from the last menu entry', async ({ page }) => {
    await login(page, USERS.readerA);

    await page.getByTestId('nav-help').click();

    await expect(page).toHaveURL(/\/help$/);
    const chapter = page.getByTestId('help-chapter');
    await expect(chapter.getByRole('heading', { level: 1 })).toHaveText('Getting started');
    await expect(chapter.locator('h2#roles')).toHaveText('Roles: who may do what');
    await expect(chapter.locator('img').first()).toHaveJSProperty('complete', true);

    await page.getByTestId('help-chapter-glossary').click();
    await expect(page).toHaveURL(/\/help\/glossary$/);
    await expect(chapter.getByRole('heading', { level: 1 })).toHaveText('Glossary');
  });

  test('finds a section and opens it', async ({ page }) => {
    await login(page, USERS.adminA, '/help');

    // The German term is in the English glossary only.
    await page.getByTestId('help-search').fill('Abrechnungsspitze');
    await expect(page.getByTestId('help-hit')).toHaveCount(1);
    await page.getByTestId('help-hit').click();

    await expect(page).toHaveURL(/\/help\/glossary#weg$/);
    await expect(page.locator('h2#weg')).toBeInViewport();
  });

  test('opens the matching section from the "?" button and follows the language', async ({
    page,
  }) => {
    await keepLanguageInBrowser(page);
    await login(page);

    await page.getByTestId('help-link-dashboard').click();
    await expect(page).toHaveURL(/\/help\/dashboard#todo$/);
    await expect(page.locator('h2#todo')).toHaveText('To do');

    await page.getByTestId('language-menu').click();
    await page.getByTestId('language-de').click();

    await expect(page.locator('h2#todo')).toHaveText('Zu erledigen');
    await expect(page).toHaveURL(/\/help\/dashboard#todo$/);
  });

  test('shows an owner the owner chapter of the portal help only', async ({ page }) => {
    await login(page, USERS.ownerA, '/portal');

    await portalNav(page, 'help');

    await expect(page).toHaveURL(/\/portal\/help$/);
    const chapter = page.getByTestId('help-chapter');
    await expect(chapter.getByRole('heading', { level: 1 })).toHaveText('Owner portal');
    // Olivia Ahorn owns a WEG unit and chairs the advisory board.
    await expect(chapter.locator('h2#house-money')).toBeVisible();
    await expect(chapter.locator('h2#board')).toBeVisible();
    await expect(page.getByTestId('help-chapter-portal-tenant')).toHaveCount(0);
    await expect(page.getByTestId('help-chapter-getting-started')).toHaveCount(0);
  });

  test('"About" names version, license and the source of the running version (requirement 101)', async ({
    page,
  }) => {
    await login(page, USERS.tenantA);
    await page.getByTestId('user-menu').click();
    await page.getByTestId('about').click();
    const version = (await page.getByTestId('about-version').textContent())?.trim() ?? '';
    expect(version).not.toBe('');
    const source = await page.getByTestId('about-source').getAttribute('href');
    // A release links to its tag, other builds to the repository.
    expect(source).toMatch(
      /^https:\/\/github\.com\/fabberner\/OpenTenancy(\/tree\/v[\d.]+(-alpha\.\d+)?)?$/,
    );
    if (/^\d{4}\./.test(version)) {
      expect(source).toContain(`/tree/v${version}`);
    }
    await page.getByTestId('about-licenses').click();
    await expect(page).toHaveURL(/\/portal\/help\/licenses$/);
    // The portal help links to the same source below its chapters.
    await page.goto('/portal/help');
    await expect(page.getByTestId('help-source')).toHaveAttribute('href', source ?? '');
  });

  test('lists the third-party licenses (requirement 050)', async ({ page }) => {
    await login(page, USERS.readerA, '/help');
    await page.getByTestId('help-licenses').click();

    await expect(page).toHaveURL(/\/help\/licenses$/);
    await expect(page.getByTestId('licenses-copyright')).toContainText('Fabian Berner');
    await expect(page.getByTestId('licenses-frontend')).toContainText('@angular/core');
    await expect(page.getByTestId('licenses-backend')).toContainText('org.springframework');
    // Bouncy Castle (Argon2 of the desktop app) is a backend library only.
    await page.getByTestId('licenses-search').fill('bcprov');
    await expect(page.getByTestId('licenses-backend').locator('tbody tr')).toHaveCount(1);
    await expect(page.getByTestId('licenses-frontend')).toHaveCount(0);
  });
});
