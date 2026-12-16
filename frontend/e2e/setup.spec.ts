import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { moreAction } from './support/more';
import { uniqueName } from './support/names';

/** The setup assistant (requirement 154), opened from the organization settings and walked through to the end. */
test.describe('setup assistant', () => {
  test('an administrator goes through the steps and finishes', async ({ page }) => {
    await login(page, USERS.adminB, '/settings');
    await page.getByTestId('open-setup').click();
    await expect(page).toHaveURL(/\/setup$/);

    // The assistant continues at the first open step; an earlier run may have done some, so start at the first.
    const first = page.getByTestId('setup-next-ORGANIZATION');
    if (!(await first.isVisible())) {
      await page.getByTestId('setup-label-ORGANIZATION').click();
    }
    // "Next" marks the step and opens the following one; the email step offers the test email of the installation.
    for (const step of ['ORGANIZATION', 'USERS', 'TEMPLATES', 'EMAIL']) {
      if (step === 'EMAIL') {
        await expect(page.getByTestId('email-test')).toBeVisible();
      }
      await page.getByTestId('setup-next-' + step).click();
    }

    await page.getByTestId('setup-finish').click();
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByTestId('setup-card')).toHaveCount(0);
  });

  test('a standard template switched off in the assistant is not offered for letters (requirement 222)', async ({
    page,
  }) => {
    const contact = uniqueName('Einrichtung');
    await login(page, USERS.adminB, '/setup');
    await page.getByTestId('setup-label-TEMPLATES').click();
    const toggle = page.getByTestId('setup-template-CONTACT_LETTER').getByRole('switch');
    const switchTo = async (active: boolean) => {
      const saved = page.waitForResponse(
        (r) =>
          r.url().endsWith('/letter-templates/shipped/CONTACT_LETTER/active') &&
          r.request().method() === 'PUT',
      );
      await toggle.click();
      expect((await saved).status()).toBe(204);
      await expect(toggle).toHaveAttribute('aria-checked', String(active));
    };
    await expect(toggle).toHaveAttribute('aria-checked', 'true');
    await switchTo(false);
    let contactUrl: string | undefined;

    try {
      await page.goto('/contacts');
      await page.getByTestId('contact-create').click();
      await page.getByTestId('contact-last-name').fill(contact);
      await page.getByTestId('contact-save').click();
      await expect(page.getByTestId('contact-title')).toHaveText(contact);
      contactUrl = page.url();

      await page.getByTestId('contact-write-letter').click();
      // The other contact template is offered, the switched-off one is not.
      await expect(async () => {
        if (!(await page.getByRole('listbox').isVisible())) {
          await page.getByTestId('letter-template').click();
        }
        await expect(
          page.getByRole('option', {
            name: /Zugang zum Online-Portal|Access to the online portal/,
          }),
        ).toBeVisible({ timeout: 2000 });
      }).toPass({ timeout: 30_000 });
      await expect(
        page.getByRole('option', { name: /Schreiben an Kontakt|Letter to a contact/ }),
      ).toHaveCount(0);
      await page.keyboard.press('Escape');
    } finally {
      await page.goto('/setup');
      await page.getByTestId('setup-label-TEMPLATES').click();
      await switchTo(true);
      if (contactUrl) {
        await page.goto(contactUrl);
        await (await moreAction(page, 'contact-delete')).click();
        await page.getByTestId('confirm-ok').click();
        await expect(page).toHaveURL(/\/contacts$/);
      }
    }
  });
});
