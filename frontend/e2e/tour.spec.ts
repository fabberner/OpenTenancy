import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { callApi } from './support/api';
import { englishState } from './support/no-tour';
import { tourSteps } from '../src/app/core/tour/tour-steps';

/** The English texts, for the chapter titles. */
const en = JSON.parse(readFileSync(resolve(__dirname, '../public/i18n/en.json'), 'utf8')) as {
  tour: { chapters: Record<string, string> };
};

/**
 * Requirement 052: the interactive tour. These tests run with the tour switched on (all other tests switch it off);
 * they expect the demo users admin.b and tenant.a not to have seen it yet (fresh database).
 */

/** The session marker of TourService: the offer was shown in this browser session. */
const ASKED_KEY = 'ot.tour.asked';

test.describe('interactive tour', () => {
  test.use({ storageState: async ({ baseURL }, use) => use(englishState(baseURL!)) });

  const popover = (page: Page) => page.locator('.driver-popover');

  /** Declines the offer if it comes (the user had not decided yet). */
  async function declineOffer(page: Page) {
    const later = page.getByTestId('tour-later');
    if (await later.isVisible({ timeout: 3000 }).catch(() => false)) {
      await later.click();
    }
  }

  test('is offered after the first login and not again after "don\'t show again"', async ({
    page,
    browser,
    baseURL,
  }) => {
    // An earlier run left the decision of admin.b; offer the tour again, then a new session sees the offer.
    await login(page, USERS.adminB);
    expect(await callApi(page, 'PUT', '/api/v1/me/tour', { state: 'NEW' })).toBe(204);
    // The offer comes once per browser session; forget that it was asked before the reset.
    await page.evaluate((key) => sessionStorage.removeItem(key), ASKED_KEY);
    await page.reload();
    await expect(page.getByTestId('tour-start')).toBeVisible();
    await page.getByTestId('tour-later').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    // "Not now": asked again at the next login, here a new browser session.
    const second = await (
      await browser.newContext({ storageState: englishState(baseURL!) })
    ).newPage();
    await login(second, USERS.adminB);
    await expect(second.getByTestId('tour-never')).toBeVisible();
    await second.getByTestId('tour-never').click();

    const third = await (
      await browser.newContext({ storageState: englishState(baseURL!) })
    ).newPage();
    await login(third, USERS.adminB);
    await expect(third.getByTestId('nav-properties')).toBeVisible();
    await expect(third.getByTestId('tour-start')).toHaveCount(0);
  });

  test('portal users take a short tour; closing it marks it as seen', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal');
    expect(await callApi(page, 'PUT', '/api/v1/portal/me/tour', { state: 'NEW' })).toBe(204);
    // The offer comes once per browser session; forget that it was asked before the reset.
    await page.evaluate((key) => sessionStorage.removeItem(key), ASKED_KEY);
    await page.reload();
    await page.getByTestId('tour-start').click();
    await expect(popover(page)).toContainText('Welcome to the portal');
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Overview');
    await expect(page.getByTestId('portal-nav-home')).toHaveClass(/driver-active-element/);
    await page.locator('.driver-popover-close-btn').click();
    await expect(popover(page)).toHaveCount(0);

    await page.reload();
    await expect(page.getByTestId('user-name')).toBeVisible();
    await expect(page.getByTestId('tour-start')).toHaveCount(0);
  });

  test('started from the help on a phone it uses bottom sheets and opens the menu', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await login(page, USERS.adminA, '/help');
    await declineOffer(page);
    await page.getByTestId('help-start-tour').click();

    await expect(popover(page)).toHaveClass(/ot-tour-phone/);
    await expect(popover(page)).toContainText('Welcome');
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Menu');
    // The drawer lies over the page and is opened for the menu step.
    await expect(page.locator('mat-sidenav')).toHaveClass(/mat-drawer-opened/);
    await expect(page.locator('[data-tour="navigation"]')).toHaveClass(/driver-active-element/);
    const box = await popover(page).boundingBox();
    expect(box!.y + box!.height).toBeGreaterThan(800);
    await page.locator('.driver-popover-close-btn').click();
    await expect(popover(page)).toHaveCount(0);
  });

  test('started from the help on a desktop the popovers sit beside the element', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1400, height: 900 });
    await login(page, USERS.managerA, '/help');
    await declineOffer(page);
    // Requirement 121: the tour is no longer in the user menu, only on the help page.
    await page.getByTestId('user-menu').click();
    await expect(page.getByTestId('start-tour')).toHaveCount(0);
    await page.keyboard.press('Escape');
    await page.getByTestId('help-start-tour').click();

    await expect(popover(page)).toHaveClass(/ot-tour-desktop/);
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Menu');
    const nav = await page.locator('[data-tour="navigation"]').boundingBox();
    const box = await popover(page).boundingBox();
    expect(box!.x).toBeGreaterThanOrEqual(nav!.x + nav!.width - 1);

    // Requirement 141: the search in the header, the popover below it.
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Search');
    await expect(page.locator('[data-tour="search"]')).toHaveClass(/driver-active-element/);

    // The next step opens the start page with the key figures; managers have no settings step.
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Start page');
    await expect(page.locator('[data-tour="dashboard"]')).toHaveClass(/driver-active-element/);
    await page.keyboard.press('Escape');
    await expect(popover(page)).toHaveCount(0);
  });

  /**
   * Walks the start tour from the help page to its end with "Next page" (or "Next" where a chapter has no later page);
   * returns the chapters in order and the test IDs of the highlighted elements.
   */
  async function walkStartTour(page: Page): Promise<{ chapters: string[]; elements: string[] }> {
    await page.setViewportSize({ width: 1400, height: 900 });
    await page.goto('/help');
    await declineOffer(page);
    await page.getByTestId('help-start-tour').click();
    const chapters: string[] = [];
    const elements: string[] = [];
    const progress = page.locator('.driver-popover-progress-text');
    for (let i = 0; i < 200; i++) {
      await expect(popover(page)).toBeVisible();
      const chapter = ((await progress.textContent()) ?? '').split(' · ')[0].trim();
      if (chapters.at(-1) !== chapter) {
        chapters.push(chapter);
      }
      const active = page.locator('.driver-active-element');
      if ((await active.count()) > 0) {
        elements.push((await active.first().getAttribute('data-testid')) ?? '');
      }
      if (chapter === en.tour.chapters.done) {
        break;
      }
      const nextPage = page.getByTestId('tour-next-page');
      const before = await progress.textContent();
      if (await nextPage.isVisible()) {
        await nextPage.click();
      } else {
        await page.locator('.driver-popover-next-btn').click();
      }
      await expect(progress).not.toHaveText(before ?? '');
    }
    await page.keyboard.press('Escape');
    return { chapters, elements };
  }

  test('an administrator walks through every chapter of the start tour (requirement 140)', async ({
    page,
  }) => {
    await login(page, USERS.adminA, '/');
    const { chapters } = await walkStartTour(page);

    const defined = [
      ...new Set(
        tourSteps('staff', 'desktop', { isAdmin: true, tenant: false, owner: false }).map(
          (step) => step.chapter!,
        ),
      ),
    ].map((chapter) => en.tour.chapters[chapter]);
    expect(chapters).toEqual(defined);
  });

  test('a reader gets no settings chapter and no step on a write action (requirement 140)', async ({
    page,
  }) => {
    await login(page, USERS.readerA, '/');
    const { chapters, elements } = await walkStartTour(page);

    expect(chapters).not.toContain(en.tour.chapters.settings);
    expect(chapters.at(-1)).toBe(en.tour.chapters.done);
    const writes = elements.filter((id) =>
      /(-create|-add|-new|-edit|-save|-import|-delete|write-letter|-order)$/.test(id),
    );
    expect(writes).toEqual([]);
  });

  test('the start tour walks through the main pages and continues where it was ended (requirement 140)', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1400, height: 900 });
    await login(page, USERS.managerA, '/help');
    await declineOffer(page);
    await page.getByTestId('help-start-tour').click();
    await expect(popover(page)).toContainText('Start ·');

    // "Next page" jumps over the remaining steps of a chapter.
    await page.locator('.driver-popover-next-btn').click();
    await page.locator('.driver-popover-next-btn').click();
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Dashboard ·');
    await page.locator('.driver-popover-next-btn').click();
    await expect(popover(page)).toContainText('Properties ·');
    await page.getByTestId('tour-next-page').click();
    await expect(popover(page)).toContainText('A property ·');
    await page.waitForURL(/\/properties\/\d+/);

    // Ended here, the help offers to continue at the chapter.
    await page.keyboard.press('Escape');
    await expect(popover(page)).toHaveCount(0);
    await page.goto('/help');
    await expect(page.getByTestId('help-continue-tour')).toContainText('A property');
    await page.getByTestId('help-continue-tour').click();
    await expect(popover(page)).toContainText('A property ·');
    await page.keyboard.press('Escape');
  });
});
