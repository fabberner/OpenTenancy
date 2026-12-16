import AxeBuilder from '@axe-core/playwright';
import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { demoPhoto } from './support/photos';
import { openTab } from './support/tabs';
import { rowAction } from './support/more';

/**
 * Requirement 118 (decision 347): the staff area on a phone. Runs in Chromium at 390 × 844 and, with the tag
 * @mobile, on the Android and iPhone screens of `npm run e2e:browsers`.
 */
test.describe('staff area on a phone', { tag: '@mobile' }, () => {
  test.beforeEach(async ({ page }) => {
    const size = page.viewportSize();
    if (!size || size.width >= 600) {
      await page.setViewportSize({ width: 390, height: 844 });
    }
  });

  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** Whether the whole page scrolls sideways. */
  async function scrollsSideways(page: Page): Promise<boolean> {
    return page.evaluate(
      () => document.documentElement.scrollWidth > document.documentElement.clientWidth + 1,
    );
  }

  async function settled(page: Page): Promise<void> {
    await page.waitForLoadState('networkidle');
    await expect(page.locator('mat-progress-bar')).toHaveCount(0);
    await expect(page.getByRole('heading', { level: 1 }).first()).toBeVisible();
  }

  test('no page scrolls sideways; the main lists are cards', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const lists: Record<string, string> = {
      '/contacts': 'contact-table',
      '/leases': 'lease-table',
      '/tasks': 'tasks',
      '/tickets': 'tickets',
      '/requests': 'requests',
      '/documents': 'document-table',
    };
    const wide: string[] = [];
    // The properties open as picture tiles, also on a phone (decision 540).
    await page.goto('/properties');
    await settled(page);
    await expect(byTestId(page, 'property-grid')).toBeVisible();
    expect(await scrollsSideways(page)).toBe(false);
    for (const path of ['/', ...Object.keys(lists), '/accounting', '/reports', '/settings']) {
      await page.goto(path);
      await settled(page);
      if (await scrollsSideways(page)) {
        wide.push(path);
      }
      const list = lists[path];
      if (list) {
        // A card per row: no column headers, the rows as blocks with the title on top.
        await expect(byTestId(page, list).locator('thead tr').first()).toBeHidden();
        const row = byTestId(page, list).locator('tr.mat-mdc-row').first();
        await expect(row).toHaveCSS('display', 'flex');
        await expect(row.locator('.ot-card-title')).toBeVisible();
      }
    }
    // Detail pages of the demo data.
    for (const [list, path] of [
      ['/properties', /\/properties\/\d+$/],
      ['/contacts', /\/contacts\/\d+$/],
      ['/leases', /\/leases\/\d+$/],
    ] as const) {
      await page.goto(list);
      await settled(page);
      await page
        .locator(list === '/properties' ? '[data-testid="property-grid"] a' : 'tr.mat-mdc-row')
        .first()
        .click();
      await page.waitForURL(path);
      await settled(page);
      if (await scrollsSideways(page)) {
        wide.push(page.url());
      }
    }
    expect(wide).toEqual([]);
  });

  test('main pages pass axe on a phone', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const found: string[] = [];
    for (const path of ['/', '/tasks', '/tickets', '/contacts', '/leases']) {
      await page.goto(path);
      await settled(page);
      const results = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
        .analyze();
      found.push(...results.violations.map((v) => `${path}: ${v.id}`));
    }
    expect(found).toEqual([]);
  });

  test('a manager creates a task in a full-screen dialog and completes it', async ({ page }) => {
    const title = `E2E-Telefon-${Date.now()}-${Math.floor(Math.random() * 1000)}`;
    await login(page, USERS.managerA, '/tasks');

    await byTestId(page, 'task-add').click();
    const dialog = page.locator('.mat-mdc-dialog-panel');
    await expect(dialog).toBeVisible();
    const viewport = page.viewportSize()!;
    const save = byTestId(page, 'task-save');
    // Polled: the opening animation scales the dialog for a moment.
    await expect
      .poll(async () => {
        const box = (await dialog.boundingBox())!;
        return [Math.round(box.width), Math.round(box.height)];
      })
      .toEqual([viewport.width, viewport.height]);
    // The actions stay at the bottom of the screen, with touch targets of 44 px (WCAG 2.5.5).
    await expect.poll(async () => (await save.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    expect((await save.boundingBox())!.y).toBeGreaterThan(viewport.height - 100);

    await byTestId(page, 'task-title').fill(title);
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/tasks') && r.request().method() === 'POST',
    );
    await save.click();
    expect((await created).status()).toBe(201);

    await byTestId(page, 'task-search').fill(title);
    const card = byTestId(page, 'tasks').locator('tr.mat-mdc-row', { hasText: title });
    await expect(card).toBeVisible();
    await card.getByRole('button', { name: 'Done' }).click();
    await expect(card).toHaveCount(0);
  });

  test('an accountant records a meter reading and deletes it again', async ({ page }) => {
    await login(page, USERS.accountantA, '/properties');
    await page.getByTestId('property-view-list').click();
    await page.locator('tr.mat-mdc-row', { hasText: 'Wohnanlage Lindenhof' }).click();
    await openTab(page, 'property-tab-meters');
    const meter = page.locator('[data-testid^="meter-KW-"]').first();
    await meter.getByRole('button', { name: 'Readings' }).click();

    // A date of its own far ahead and a value above all others: the demo meters have readings until today.
    const day = new Date(Date.UTC(2090, 0, 1) + (Date.now() % 3650) * 86_400_000);
    const pad = (n: number) => String(n).padStart(2, '0');
    const date = `${pad(day.getUTCDate())}/${pad(day.getUTCMonth() + 1)}/${day.getUTCFullYear()}`;
    const value = String(900000 + (Date.now() % 9000));
    await byTestId(page, 'reading-date').fill(date);
    await byTestId(page, 'reading-value').fill(value);
    const saved = page.waitForResponse(
      (r) => /\/meters\/\d+\/readings$/.test(r.url()) && r.request().method() === 'POST',
    );
    await byTestId(page, 'reading-save').click();
    const reading = byTestId(page, 'reading-table').locator('tr', { hasText: date });
    try {
      expect((await saved).ok()).toBe(true);
      await expect(reading).toContainText(value.slice(0, 3));
    } finally {
      if ((await reading.count()) > 0) {
        const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
        await rowAction(page, reading, 'Delete');
        expect((await deleted).status()).toBe(204);
      }
    }
    await expect(reading).toHaveCount(0);
  });

  test('a manager answers a ticket and photographs the property', async ({ page }) => {
    await login(page, USERS.managerA, '/tickets');
    await byTestId(page, 'tickets')
      .locator('tr.mat-mdc-row')
      .first()
      .getByRole('link')
      .first()
      .click();
    await page.waitForURL(/\/tickets\/\d+$/);
    const comment = `E2E vom Telefon ${Date.now()}`;
    await byTestId(page, 'ticket-comment').fill(comment);
    await byTestId(page, 'ticket-comment-save').click();
    await expect(byTestId(page, 'ticket-events')).toContainText(comment);

    // The camera of the phone: the gallery offers it next to the files.
    // The search in the address: the list is filtered from the start, so the tap cannot hit a row being replaced.
    await page.goto('/properties?q=Markt');
    await page.getByTestId('property-view-list').click();
    // Wait for the filtered list, so the click does not hit a row that is being replaced.
    await expect(byTestId(page, 'property-table').locator('tr.mat-mdc-row')).toHaveCount(1);
    await page.locator('tr.mat-mdc-row', { hasText: 'Geschäftshaus am Markt' }).click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-pictures');
    const gallery = byTestId(page, 'picture-gallery');
    await expect(byTestId(page, 'picture-camera')).toBeVisible();
    const camera = byTestId(page, 'picture-camera-input');
    await expect(camera).toHaveAttribute('capture', 'environment');
    const name = `E2E-Telefon-${Date.now()}`;
    await camera.setInputFiles([await demoPhoto(page, `${name}.jpg`, 'damage')]);
    await byTestId(page, 'picture-upload-caption').fill(name);
    await byTestId(page, 'picture-upload-save').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);

    await gallery.getByRole('button', { name }).first().click();
    await byTestId(page, 'picture-delete').click();
    await Promise.all([
      page.waitForResponse((r) => r.request().method() === 'DELETE' && r.ok()),
      byTestId(page, 'confirm-ok').click(),
    ]);
    // The viewer may close by itself after the deletion; then there is nothing left to close.
    const close = byTestId(page, 'picture-close');
    if (await close.isVisible()) {
      await close.click({ timeout: 5_000 }).catch(() => undefined);
    }
    await expect(gallery.getByRole('button', { name })).toHaveCount(0);
  });

  test('phone numbers of a contact can be called', async ({ page }) => {
    await login(page, USERS.managerA, '/contacts');
    await byTestId(page, 'contact-search').fill('Elektro Weber');
    await expect(byTestId(page, 'contact-table').locator('tr.mat-mdc-row')).toHaveCount(1);
    await byTestId(page, 'contact-table')
      .locator('tr.mat-mdc-row', { hasText: 'Elektro Weber' })
      .click({ position: { x: 24, y: 24 } });
    await page.waitForURL(/\/contacts\/\d+$/);
    await expect(byTestId(page, 'contact-phone-landline')).toHaveAttribute('href', /^tel:\+\d+$/);
  });
});
