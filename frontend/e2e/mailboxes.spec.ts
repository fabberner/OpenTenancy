import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Mailboxes (requirement 158): the inbox invites to connect one; one test names an unreachable server. */
test.describe('mailboxes', () => {
  test('a clerk tries to connect a mailbox whose server cannot be reached', async ({ page }) => {
    // The clerk may have the mailbox of inbox.spec.ts, so the invitation is checked with another user below.
    await login(page, USERS.clerkA, '/inbox');
    await page.getByTestId('mailbox-connect').click();

    const dialog = page.locator('mat-dialog-container');
    // Clerks connect only their own mailbox.
    await expect(dialog.getByTestId('mailbox-shared')).toHaveCount(0);
    await dialog.getByTestId('mailbox-address').fill('clerk@example.invalid');
    await dialog.getByTestId('mailbox-imap-host').fill('127.0.0.1');
    await dialog.getByTestId('mailbox-imap-port').fill('1');
    await dialog.getByTestId('mailbox-smtp-host').fill('127.0.0.1');
    await dialog.getByTestId('mailbox-smtp-port').fill('1');
    await dialog.getByTestId('mailbox-password').fill('secret');
    await expect(dialog.getByTestId('mailbox-username')).toHaveValue('clerk@example.invalid');

    await dialog.getByTestId('mailbox-test').click();
    await expect(dialog.getByTestId('mailbox-test-result')).toContainText('could not be reached');
  });

  test('a manager without a mailbox is invited to connect one', async ({ page }) => {
    await login(page, USERS.managerA, '/inbox');
    await expect(page.getByTestId('inbox-empty')).toBeVisible();
    await expect(page.getByTestId('mailbox-connect')).toBeVisible();
  });

  test('administrators see the shared mailboxes in the organization settings', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    const section = page.getByTestId('mailbox-settings');
    await expect(section).toBeVisible();
    await section.getByTestId('shared-mailbox-add').click();
    const shared = page.locator('mat-dialog-container').getByTestId('mailbox-shared');
    await expect(shared.getByRole('checkbox')).toBeChecked();
  });
});
