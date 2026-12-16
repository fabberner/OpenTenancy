import { Page, expect, test } from '@playwright/test';

import { chooseLetterTemplate } from './support/letters';
import { USERS, login } from './support/login';

/** Requirement 057: letters in the correspondence language of the recipient, switchable in the preview. */
test.describe('correspondence language', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a letter to the English tenant is previewed in English and can be switched to German', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/leases');
    await byTestId(page, 'lease-search').fill('Hoffmann');
    // The search is written into the address first; a click before that would be undone by it.
    await expect(page).toHaveURL(/q=Hoffmann/);
    await page
      .getByRole('row', { name: /Hoffmann, Tim/ })
      .getByRole('cell')
      .first()
      .click();
    await byTestId(page, 'lease-write-letter').click();
    await chooseLetterTemplate(page, 'Letter to tenants');

    await expect(byTestId(page, 'letter-recipient-language')).toContainText(
      'Correspondence language of the recipient: English',
    );
    await expect(byTestId(page, 'letter-subject')).toHaveValue(/Your lease/);
    await byTestId(page, 'letter-preview').click();
    const preview = byTestId(page, 'letter-preview-content');
    await expect(preview).toContainText('Dear Mr Hoffmann,');
    await expect(byTestId(page, 'letter-german-copy')).toBeVisible();

    await byTestId(page, 'letter-language-de').click();
    await expect(byTestId(page, 'letter-subject')).toHaveValue(/Ihr Mietverhältnis/);
    await byTestId(page, 'letter-preview').click();
    await expect(preview).toContainText('Sehr geehrter Herr Hoffmann,');
    await expect(byTestId(page, 'letter-german-copy')).toHaveCount(0);
    await page.getByRole('button', { name: 'Cancel' }).click();
  });

  test('the contact shows its language', async ({ page }) => {
    await login(page, USERS.managerA, '/contacts');
    await byTestId(page, 'contact-search').fill('Hoffmann');
    await expect(page).toHaveURL(/q=Hoffmann/);
    await page
      .getByRole('row', { name: /Hoffmann, Tim/ })
      .getByRole('cell')
      .first()
      .click();
    await expect(byTestId(page, 'contact-language-value')).toHaveText('English');
  });

  test('a tenant changes the language of letters in the portal profile', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/profile');
    const language = byTestId(page, 'portal-profile-language');
    await expect(language).toContainText('Language of the management');
    await language.click();
    await page.getByRole('option', { name: 'English' }).click();
    // Reload only after the profile is stored; the select shows the choice before.
    const saved = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/portal/profile') && r.request().method() === 'PUT',
    );
    await byTestId(page, 'portal-profile-save').click();
    expect((await saved).ok()).toBe(true);
    await expect(language).toContainText('English');
    await page.reload();
    await expect(byTestId(page, 'portal-profile-language')).toContainText('English');

    // Back to the language of the management.
    await byTestId(page, 'portal-profile-language').click();
    await page.getByRole('option', { name: 'Language of the management' }).click();
    const reset = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/portal/profile') && r.request().method() === 'PUT',
    );
    await byTestId(page, 'portal-profile-save').click();
    expect((await reset).ok()).toBe(true);
    await page.reload();
    await expect(byTestId(page, 'portal-profile-language')).toContainText(
      'Language of the management',
    );
  });
});
