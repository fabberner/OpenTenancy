import { Page, expect } from '@playwright/test';

/**
 * Chooses a template in the letter dialog. The templates load after the dialog opens, and a list opened before
 * shows none: the list is opened again until the template is there (as in help-screenshots/email.spec.ts).
 */
export async function chooseLetterTemplate(page: Page, name: string | RegExp): Promise<void> {
  const template = page.getByRole('option', { name });
  await expect(async () => {
    if (!(await page.getByRole('listbox').isVisible())) {
      await page.getByTestId('letter-template').click();
    }
    await template.first().click({ timeout: 2000 });
  }).toPass({ timeout: 30_000 });
}
