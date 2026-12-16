import { Page } from '@playwright/test';

/**
 * Keeps a language switch in the browser: the choice is not stored for the shared demo user (requirement 087), so
 * other tests running at the same time keep their language. Returns the languages the application tried to store.
 */
export async function keepLanguageInBrowser(page: Page): Promise<string[]> {
  const stored: string[] = [];
  await page.route('**/api/v1/me/language', async (route) => {
    stored.push((route.request().postDataJSON() as { language: string }).language);
    await route.fulfill({ status: 204 });
  });
  return stored;
}
