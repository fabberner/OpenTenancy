import { Page, expect } from '@playwright/test';

/** Chooses an option of a select whose options are loaded: while it is empty, a click does not open it. */
export async function chooseLoadedOption(
  page: Page,
  testId: string,
  name: string | RegExp,
): Promise<void> {
  const option = page.getByRole('option', { name });
  await expect(async () => {
    await page.getByTestId(testId).click();
    await expect(option).toBeVisible({ timeout: 1_000 });
  }).toPass({ timeout: 30_000 });
  await option.click();
}
