import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 134 (gap L80 of requirement 225): accounting shows one tab bar on all its pages, and deep links still
 * work. Each page of `app.routes.ts` under `accounting/` (without the detail pages of a record) is opened directly.
 */
const HEADINGS: Readonly<Record<string, string>> = {
  '/accounting': 'Payments',
  '/accounting/dunning': 'Open items and dunning',
  '/accounting/direct-debits': 'Direct debits',
  '/accounting/deposits': 'Deposits',
  '/accounting/bills': 'Bills',
  '/accounting/loans': 'Loans',
  '/accounting/statements': 'Utility statements',
  '/accounting/statements/deadlines': 'Statement deadlines',
  '/accounting/owner-statements': 'Owner statements',
  '/accounting/owner-reports': 'Owner reports',
  '/accounting/tax-overview': 'Tax overview',
  '/accounting/datev': 'DATEV export',
};

/** The addresses of `app.routes.ts` under accounting/, without parameters (`:id`). */
function accountingRoutes(): string[] {
  const routes = readFileSync(resolve(__dirname, '../src/app/app.routes.ts'), 'utf8');
  return Array.from(routes.matchAll(/path: '(accounting(?:\/[^':]*)?)'/g), (m) => `/${m[1]}`)
    .filter((path) => !path.includes(':'))
    .sort();
}

test.describe('accounting tabs', () => {
  test('every accounting page lists its expected heading here', () => {
    expect(accountingRoutes()).toEqual(Object.keys(HEADINGS).sort());
  });

  test('a direct link to each accounting page shows the tab bar once with one active entry', async ({
    page,
  }) => {
    // The administrator sees every tab (finances, DATEV and owner reports included).
    await login(page, USERS.adminA, '/');
    const found: string[] = [];
    for (const [path, heading] of Object.entries(HEADINGS)) {
      await page.goto(path);
      await expect(page.getByRole('heading', { level: 1 }).first(), path).toHaveText(heading);
      const tabs = page.getByTestId('accounting-tabs');
      await expect(tabs, path).toHaveCount(1);
      const activeGroups = await tabs.locator('a[aria-current="page"]').count();
      const activePages = await page.locator('nav.ot-segments a.ot-segment.active').count();
      if (activeGroups !== 1 || activePages !== 1) {
        found.push(`${path}: ${activeGroups} active areas, ${activePages} active pages`);
      }
    }
    expect(found).toEqual([]);
  });
});
