import { readFileSync } from 'node:fs';

import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 197, decision 571: a walk over every page reachable by links – one page per route pattern – as admin,
 * tenant and owner. Each page is checked at 1,440 px and again at 390 px for the rules of the interface guideline
 * (`docs/developer/ui-guidelines.md`):
 *
 * - a page header (`ot-page-header`),
 * - at most one filled button in it,
 * - at most one row of tabs,
 * - tables on the card surface (or inside a card),
 * - nothing that scrolls the page sideways on a phone.
 *
 * Routes that no link reaches with the demo data are listed in {@link UNREACHED}; a new route must be reachable or be
 * added there with a reason.
 */

/** Pages the walk does not open: other areas, files, actions. */
const SKIPPED = [
  /^\/help/,
  /^\/portal\/help/,
  /^\/dev\//,
  /^\/api\//,
  /^\/signed-out/,
  /^\/setup/,
  // Public pages without login (ADR-054, ADR-058) and the entry of a portal invitation.
  /^\/(listing|application|order|confirm)\//,
  /^\/portal\/join/,
];

/**
 * Route patterns no link reaches as admin, tenant or owner on the demo data – reached by buttons, dialogs, emails or
 * data the demo does not have.
 */
const UNREACHED = new Set<string>([
  // Redirects to other pages.
  '/letters',
  '/document-inbox',
  // Entry points outside links: the search field (Enter), the bell, the invitation email.
  '/search',
  '/notifications',
  '/invitation',
  // Detail pages opened by clicking a table row or a button (otRowLink, dialogs), not by an <a> link.
  '/accounting/owner-statements/:id',
  '/accounting/statements/:id',
  '/budgets/:id',
  '/bulk-runs/:id',
  '/communities/:id',
  '/community-statements/:id',
  '/handover-protocols/:id',
  '/listings/:id',
  '/meetings/:id',
  '/processes/:id',
  '/sales/:id',
  '/site-inspections/:id',
  '/unit-accounts/:id',
]);

/**
 * Route patterns of the app (`app.routes.ts`) with their parameters (`:id`). A route is the child of the routes whose
 * objects are still open where it stands; brackets inside strings do not occur in the file.
 */
function routePatterns(): string[] {
  const source = readFileSync('src/app/app.routes.ts', 'utf8');
  const open: { depth: number; path: string }[] = [];
  const patterns: string[] = [];
  let depth = 0;
  const pathAt = /path: '([^']*)'/y;
  for (let i = 0; i < source.length; i++) {
    const char = source[i];
    if (char === '{' || char === '[' || char === '(') {
      depth++;
    } else if (char === '}' || char === ']' || char === ')') {
      depth--;
      while (open.length && open[open.length - 1].depth > depth) {
        open.pop();
      }
    } else if (char === 'p') {
      pathAt.lastIndex = i;
      const match = pathAt.exec(source);
      if (match) {
        const parents = open.map((entry) => entry.path).filter(Boolean);
        patterns.push('/' + [...parents, match[1]].filter(Boolean).join('/'));
        open.push({ depth, path: match[1] });
        i = pathAt.lastIndex - 1;
      }
    }
  }
  return patterns;
}

const ROUTES = routePatterns();

/**
 * The route pattern of a path: the route whose fixed segments match it (the most fixed segments win), else the path
 * with numbers and ids as `:id`.
 */
function patternOf(path: string): string {
  const segments = (path.split(/[?#]/)[0].replace(/\/+$/, '') || '/').split('/');
  let best: string | null = null;
  let bestFixed = -1;
  for (const route of ROUTES) {
    const parts = route.split('/');
    if (parts.length !== segments.length || route.includes('**')) {
      continue;
    }
    if (parts.every((part, i) => part.startsWith(':') || part === segments[i])) {
      const fixed = parts.filter((part) => !part.startsWith(':')).length;
      if (fixed > bestFixed) {
        best = route;
        bestFixed = fixed;
      }
    }
  }
  return best ?? normalize(path);
}

/** A path with numbers and ids as `:id`, for paths no route matches. */
function normalize(path: string): string {
  const clean = path.split(/[?#]/)[0].replace(/\/+$/, '') || '/';
  return clean
    .split('/')
    .map((segment) =>
      /^\d+$/.test(segment) || /^[0-9a-f-]{20,}$/i.test(segment) || segment.startsWith(':')
        ? ':id'
        : segment,
    )
    .join('/');
}

interface Finding {
  readonly path: string;
  readonly width: number;
  readonly rule: string;
}

/** Waits until loading bars are gone and the page is quiet. */
async function settle(page: Page): Promise<void> {
  await page
    .locator('main mat-progress-bar')
    .first()
    .waitFor({ state: 'detached', timeout: 8_000 })
    .catch(() => undefined);
  // Lazy pages render their header after their code has loaded.
  await page
    .locator('main ot-page-header')
    .first()
    .waitFor({ timeout: 5_000 })
    .catch(() => undefined);
  await page.waitForTimeout(300);
}

/** The rules of one page at the current width. */
async function check(page: Page, path: string, width: number): Promise<Finding[]> {
  const found = await page.evaluate((phone) => {
    const main = document.querySelector('main');
    if (!main) {
      return ['no main area'];
    }
    const visible = (element: Element) => {
      const box = element.getBoundingClientRect();
      return box.width > 0 && box.height > 0 && getComputedStyle(element).visibility !== 'hidden';
    };
    const rules: string[] = [];
    const headers = Array.from(main.querySelectorAll('ot-page-header'));
    if (headers.length === 0) {
      rules.push('no page header');
    }
    for (const header of headers) {
      const filled = Array.from(
        header.querySelectorAll('.actions .mat-mdc-unelevated-button'),
      ).filter(visible);
      if (filled.length > 1) {
        rules.push(`${filled.length} filled buttons in the page header`);
      }
    }
    const tabRows = Array.from(main.querySelectorAll('.mat-mdc-tab-header, .mat-mdc-tab-nav-bar'))
      .filter(visible)
      // The tabs of one page shown as segments are the second level (decision 564).
      .filter((row) => !row.closest('.ot-segment-tabs'));
    if (tabRows.length > 1) {
      rules.push(`${tabRows.length} rows of tabs`);
    }
    if (!phone) {
      for (const table of Array.from(main.querySelectorAll('table')).filter(visible)) {
        // The table itself or an area around it inside the main area has the card surface.
        let onSurface = false;
        for (let e: Element | null = table; e && e !== main; e = e.parentElement) {
          if (getComputedStyle(e).backgroundColor !== 'rgba(0, 0, 0, 0)') {
            onSurface = true;
            break;
          }
        }
        const inCard =
          table.closest(
            'mat-card, .mat-mdc-card, mat-expansion-panel, ot-info-card, mat-dialog-container',
          ) ?? table.parentElement?.closest('table');
        if (!onSurface && !inCard) {
          const name = table.getAttribute('data-testid') ?? table.className;
          rules.push(`table "${name}" not on the card surface`);
        }
      }
    }
    if (phone && document.documentElement.scrollWidth > document.documentElement.clientWidth) {
      rules.push(
        `scrolls sideways (${document.documentElement.scrollWidth} > ${document.documentElement.clientWidth})`,
      );
    }
    return rules;
  }, width < 600);
  return found.map((rule) => ({ path, width, rule }));
}

/** Links of the page to other pages of the app. */
async function links(page: Page): Promise<string[]> {
  return page.evaluate(() =>
    Array.from(document.querySelectorAll('a[href]'))
      .filter((a) => !a.hasAttribute('download') && a.getAttribute('target') !== '_blank')
      .map((a) => new URL((a as HTMLAnchorElement).href, location.href))
      .filter((url) => url.origin === location.origin)
      .map((url) => url.pathname),
  );
}

/** Walks from the start page; returns the findings and the patterns it reached. */
async function walk(
  page: Page,
  start: string,
  limit: number,
): Promise<{ findings: Finding[]; reached: Set<string> }> {
  const reached = new Set<string>();
  const queue = [start];
  const findings: Finding[] = [];
  while (queue.length && reached.size < limit) {
    const path = queue.shift()!;
    const pattern = patternOf(path);
    if (reached.has(pattern) || SKIPPED.some((skip) => skip.test(path))) {
      continue;
    }
    reached.add(pattern);
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto(path);
    await settle(page);
    // A route may redirect (e.g. to its first tab); the page shown counts.
    reached.add(patternOf(new URL(page.url()).pathname));
    findings.push(...(await check(page, path, 1440)));
    for (const next of await links(page)) {
      if (!reached.has(patternOf(next))) {
        queue.push(next);
      }
    }
    await page.setViewportSize({ width: 390, height: 844 });
    await settle(page);
    findings.push(...(await check(page, path, 390)));
  }
  return { findings, reached };
}

test(
  'every page follows the interface rules, and every route is reached',
  { tag: '@core' },
  async ({ browser }) => {
    test.setTimeout(45 * 60_000);
    const use = test.info().project.use;
    const reachedByAll = new Set<string>();
    for (const { name, user, start } of [
      { name: 'admin', user: USERS.adminA, start: '/' },
      { name: 'tenant', user: USERS.tenantA, start: '/portal' },
      { name: 'owner', user: USERS.ownerA, start: '/portal' },
    ]) {
      await test.step(`walk as ${name}`, async () => {
        // A context of its own per user: the walks do not share a login.
        const context = await browser.newContext({
          baseURL: use.baseURL,
          storageState: use.storageState,
          serviceWorkers: 'block',
        });
        const page = await context.newPage();
        await login(page, user, start);
        const { findings, reached } = await walk(page, start, 250);
        await context.close();
        reached.forEach((pattern) => reachedByAll.add(pattern));
        const report = [...new Set(findings.map((f) => `${f.path} @${f.width}: ${f.rule}`))];
        expect.soft(report, `${name}:\n${report.join('\n')}`).toEqual([]);
      });
    }

    const unreached = [...new Set(ROUTES)]
      .filter((pattern) => !SKIPPED.some((skip) => skip.test(pattern)))
      .filter((pattern) => !pattern.includes('**') && !reachedByAll.has(pattern))
      .filter((pattern) => !UNREACHED.has(pattern))
      .sort();
    expect.soft(unreached, `unreached routes:\n${unreached.join('\n')}`).toEqual([]);
  },
);
