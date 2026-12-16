import { Locator, Page } from '@playwright/test';

/**
 * An action of the "More" menu of the page header (requirement 192): opens the menu and returns the item, e.g.
 * `await (await moreAction(page, 'property-delete')).click()`.
 */
export async function moreAction(page: Page, testId: string): Promise<Locator> {
  await page.getByTestId('page-more').click();
  return page.getByRole('menu').getByTestId(testId);
}

/** "More actions" in both languages: the "⋮" button of a row or the page header. */
export const MORE = /More actions|Weitere Aktionen/;

/**
 * Runs an action of a table row (requirement 194): the button itself when the row shows it, otherwise the item of the
 * row's "⋮" menu.
 */
export async function rowAction(_page: Page, row: Locator, name: string | RegExp): Promise<void> {
  // The page of the row: a test may drive several pages (staff and portal).
  const page = row.page();
  const direct = row.getByRole('button', { name, exact: typeof name === 'string' });
  if ((await direct.count()) > 0) {
    await direct.first().click();
    return;
  }
  await row.getByRole('button', { name: MORE }).first().click();
  // The name of a menu item includes the ligature of its icon ("delete Delete").
  await page.getByRole('menuitem', { name, exact: false }).click();
}
