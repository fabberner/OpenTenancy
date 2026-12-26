import { Locator, Page, expect } from '@playwright/test';

/** Chooses an option of a select whose options are loaded: while it is empty, a click does not open it. */
export async function chooseLoadedOption(
  page: Page,
  testId: string,
  nameOrOption: string | RegExp | Locator,
): Promise<void> {
  const option =
    typeof nameOrOption === 'string' || nameOrOption instanceof RegExp
      ? page.getByRole('option', { name: nameOrOption })
      : nameOrOption;
  await expect(async () => {
    await page.getByTestId(testId).click();
    await expect(option).toBeVisible({ timeout: 1_000 });
  }).toPass({ timeout: 30_000 });
  await option.click();
}
