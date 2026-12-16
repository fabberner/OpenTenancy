import { Page } from '@playwright/test';

/**
 * Opens an entry of the portal menu (requirement 195): on phones the menu lies behind the menu button and is opened
 * first; on wider screens it stands beside the page.
 */
export async function portalNav(page: Page, key: string): Promise<void> {
  const entry = page.getByTestId(`portal-nav-${key}`);
  if (!(await entry.isVisible())) {
    await page.getByTestId('portal-menu').click();
  }
  await entry.click();
}
