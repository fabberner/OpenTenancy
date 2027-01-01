import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 152: every main page fits a phone in portrait (390 × 844) – nothing makes the page wider than the
 * screen, so it never scrolls sideways. Wide tables scroll inside their own card. Detail pages use the first record of
 * the demo data (ids 1).
 */
const STAFF_PAGES = [
  '/',
  '/properties',
  '/properties/1',
  '/units/1',
  '/contacts',
  '/contacts/1',
  '/leases',
  '/leases/1',
  '/leases/adjustments',
  '/accounting',
  '/accounting/bills',
  '/accounting/dunning',
  '/accounting/statements',
  '/accounting/statements/1',
  '/accounting/statements/deadlines',
  '/accounting/owner-statements',
  '/accounting/loans',
  '/accounting/loans/1',
  '/accounting/deposits',
  '/accounting/tax-overview',
  '/accounting/datev',
  '/communities/1',
  '/budgets/1',
  '/meetings/1',
  '/unit-accounts/1',
  '/handover-protocols/1',
  '/reports',
  '/documents',
  '/tasks',
  '/processes',
  '/tickets',
  '/tickets/1',
  '/requests',
  '/requests/1',
  '/correspondence',
  '/dispatches',
  '/notifications',
  '/search?q=Linden',
  '/settings',
  '/cost-types',
  '/selection-lists',
  '/templates',
  '/process-templates',
  '/letter-layout',
  '/users',
  '/audit-log',
  '/backup',
  '/help',
];
const TENANT_PAGES = [
  '/portal',
  '/portal/documents',
  '/portal/tickets',
  '/portal/tickets/new',
  '/portal/requests',
  '/portal/requests/new',
  '/portal/meter-readings',
  '/portal/profile',
  '/portal/help',
];
const OWNER_PAGES = ['/portal', '/portal/ownership', '/portal/development', '/portal/documents'];

/** The elements that reach beyond the right edge of the screen, by their tag, classes and test id. */
async function overflow(page: Page): Promise<{ width: number; culprits: string[] }> {
  return page.evaluate(() => {
    const limit = document.documentElement.clientWidth;
    // The page scrolls in the content area of the shell, not in the document.
    const scrollers = Array.from(
      document.querySelectorAll<HTMLElement>(
        '.mat-drawer-content, .portal-content, mat-tab-nav-panel',
      ),
    );
    const width = Math.max(
      document.documentElement.scrollWidth,
      ...scrollers.map((s) => s.scrollWidth),
    );
    const culprits: string[] = [];
    for (const element of Array.from(document.querySelectorAll<HTMLElement>('body *'))) {
      const box = element.getBoundingClientRect();
      if (box.width === 0 || box.right <= limit + 1) {
        continue;
      }
      // Material's tab bars page with arrows; inactive tab bodies wait beside the screen.
      if (element.closest('.mat-mdc-tab-header, .mat-mdc-tab-body:not(.mat-mdc-tab-body-active)')) {
        continue;
      }
      // Inside a container of its own that scrolls (a wide table in its card) is fine; clipped content is not.
      let parent = element.parentElement;
      let contained = false;
      while (parent && parent !== document.body && !scrollers.includes(parent)) {
        const style = getComputedStyle(parent);
        if (
          /(auto|scroll)/.test(style.overflowX) &&
          !style.display.includes('table') &&
          parent.getBoundingClientRect().right <= limit + 1
        ) {
          contained = true;
          break;
        }
        parent = parent.parentElement;
      }
      if (!contained) {
        const id = element.getAttribute('data-testid');
        culprits.push(
          `${element.tagName.toLowerCase()}${id ? `[${id}]` : ''}.${String(element.className).split(' ').slice(0, 2).join('.')} → ${Math.round(box.right)}`,
        );
      }
    }
    return { width, culprits: culprits.slice(0, 4) };
  });
}

async function check(page: Page, path: string): Promise<string | null> {
  await page.goto(path);
  await expect(page.locator('main, .portal-content').first()).toBeVisible();
  // Let resources load and @defer blocks render.
  await page.waitForLoadState('networkidle');
  const result = await overflow(page);
  return result.width > 391 || result.culprits.length > 0
    ? `${path}: ${result.width}px – ${result.culprits.join('; ')}`
    : null;
}

test.describe('phone layout', { tag: '@mobile' }, () => {
  test.use({ viewport: { width: 390, height: 844 } });
  test.setTimeout(240_000);

  test('no staff page is wider than the phone', async ({ page }) => {
    await login(page, USERS.adminA, '/');
    const problems: string[] = [];
    for (const path of STAFF_PAGES) {
      const problem = await check(page, path);
      if (problem) problems.push(problem);
    }
    expect(problems).toEqual([]);
  });

  test('no portal page is wider than the phone', async ({ page, browser }) => {
    await login(page, USERS.tenantA, '/portal');
    const problems: string[] = [];
    for (const path of TENANT_PAGES) {
      const problem = await check(page, path);
      if (problem) problems.push(problem);
    }
    const owner = await (
      await browser.newContext({ viewport: { width: 390, height: 844 } })
    ).newPage();
    await login(owner, USERS.ownerA, '/portal');
    for (const path of OWNER_PAGES) {
      const problem = await check(owner, path);
      if (problem) problems.push('owner ' + problem);
    }
    expect(problems).toEqual([]);
  });

  test('the main dialogs fit the phone', async ({ page }) => {
    await login(page, USERS.adminA, '/');
    const dialogs: [string, string][] = [
      ['/properties', 'property-create'],
      ['/contacts', 'contact-create'],
      ['/leases', 'lease-create'],
      ['/accounting/bills', 'bill-add'],
      ['/tasks', 'task-add'],
      ['/tickets', 'ticket-add'],
      ['/dispatches', 'dispatch-create'],
    ];
    const problems: string[] = [];
    for (const [path, button] of dialogs) {
      await page.goto(path);
      await page.getByTestId(button).first().click();
      const dialog = page.locator('mat-dialog-container');
      await expect(dialog).toBeVisible();
      await page.waitForLoadState('networkidle');
      const wide = await dialog.evaluate((element) => {
        const limit = document.documentElement.clientWidth;
        const box = element.getBoundingClientRect();
        const content = element.querySelector(
          'mat-dialog-content, .mat-mdc-dialog-content',
        ) as HTMLElement | null;
        return box.right > limit + 1 ||
          box.left < -1 ||
          (content !== null && content.scrollWidth > content.clientWidth + 1)
          ? `${Math.round(box.left)}–${Math.round(box.right)}, content ${content?.scrollWidth}/${content?.clientWidth}`
          : null;
      });
      if (wide) problems.push(`${path} ${button}: ${wide}`);
      // An open list of suggestions in the dialog takes the first Escape.
      await expect(async () => {
        await page.keyboard.press('Escape');
        await expect(dialog).toHaveCount(0, { timeout: 1_000 });
      }).toPass({ timeout: 15_000 });
    }
    expect(problems).toEqual([]);
  });

  test('the search opens from the header on a phone', async ({ page }) => {
    await login(page, USERS.adminA, '/');
    // Decision 507: a magnifier with the name "Search".
    await expect(page.getByTestId('search-open')).toHaveAccessibleName('Search');
    await page.getByTestId('search-open').click();
    await expect(page.locator('input[type=search]')).toBeFocused();
  });
});
