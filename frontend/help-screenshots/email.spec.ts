import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the chapter "Email and mailboxes" (requirement 158): connecting a mailbox with a provider. */
forEachLanguage((language) => {
  test('email', async ({ page }) => {
    await login(page, USERS.adminA, '/inbox');
    await expect(page.getByTestId('inbox-empty')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'email', 'inbox-empty');

    await page.getByTestId('inbox-empty').getByRole('button').click();
    const dialog = page.locator('mat-dialog-container');
    await dialog.getByTestId('mailbox-address').fill('info@hausverwaltung.example');
    await dialog.getByTestId('mailbox-name').fill('Hausverwaltung Muster');
    await dialog.getByTestId('mailbox-preset').click();
    await page.getByRole('option', { name: 'IONOS' }).click();
    await dialog.getByTestId('mailbox-password').fill('app-password');
    await settle(page);
    await shoot(page, language, 'email', 'connect', { area: dialog });
  });

  test('email-send', async ({ page }) => {
    // A personal mailbox of the manager; saving does not sign in, so no mail server is needed.
    await login(page, USERS.managerA, '/inbox');
    await page.getByTestId('mailbox-connect').click();
    const connect = page.locator('mat-dialog-container');
    await connect.getByTestId('mailbox-address').fill('mia.manager@hausverwaltung.example');
    await connect.getByTestId('mailbox-name').fill('Mia Manager');
    await connect.getByTestId('mailbox-preset').click();
    await page.getByRole('option', { name: 'IONOS' }).click();
    await connect.getByTestId('mailbox-password').fill('app-password');
    await connect.getByTestId('mailbox-save').click();
    await expect(connect).toHaveCount(0);

    // A letter to the tenants of a lease, then sent by email from the mailbox.
    await page.goto('/leases');
    await page.getByRole('row', { name: /M-000001/ }).click();
    await page.getByTestId('lease-write-letter').click();
    // The templates load after the window opens; open the list again until they are there.
    const template = page.getByRole('option', { name: /Schreiben an Mieter|Letter to tenants/ });
    await expect(async () => {
      if (!(await page.getByRole('listbox').isVisible())) {
        await page.getByTestId('letter-template').click();
      }
      await template.first().click({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await page.getByTestId('letter-subject').fill('Hausversammlung am 15. Dezember');
    const written = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/letters') && r.request().method() === 'POST',
    );
    await page.getByTestId('letter-email').click();
    await written;

    await page.goto('/correspondence');
    await page.locator('[data-testid^="letter-send-"]').first().click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('send-attachments')).toBeVisible();
    const proposal = dialog.getByTestId('send-proposals').locator('mat-chip').first();
    await expect(proposal).toBeVisible();
    await proposal.click();
    await settle(page);
    await shoot(page, language, 'letters', 'send', { area: dialog });
  });
});
