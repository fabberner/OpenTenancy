import { Page, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { uniqueName } from './support/names';

/**
 * The inbox against a real IMAP and SMTP server (requirement 218, decision 623): GreenMail of the local stack
 * (`docker compose -f infra/docker-compose.yml up -d greenmail`), IMAP 3143 and SMTP 3025 without TLS. The E2E backend
 * allows mailboxes in its own network (profile dev, APP_OUTBOUND_CHECK of the stack).
 */
const ADDRESS = 'clerk.a@opentenancy.test';
// The backend container of the stack (E2E_BASE_URL) reaches GreenMail by its service name, bootRun on localhost.
const GREENMAIL =
  process.env['GREENMAIL_HOST'] ?? (process.env['E2E_BASE_URL'] ? 'greenmail' : 'localhost');

test.describe.configure({ mode: 'serial' });

test.describe('inbox', () => {
  test('a clerk replies, forwards, moves and takes over emails of a real mailbox', async ({
    page,
  }) => {
    test.setTimeout(180_000);
    await login(page, USERS.clerkA, '/inbox');
    const mailboxId = await connectMailbox(page);

    // The sender is a contact, so replies and taken-over emails are kept at it.
    const contactId = await existingContact(page);
    const { id: documentId, fileName } = (
      await callApiJson<{ items: { document: { id: number; fileName: string } }[] }>(
        page,
        'GET',
        '/api/v1/documents?size=1',
      )
    ).items[0].document;
    const first = uniqueName('Heizung kalt');
    const second = uniqueName('Zählerstand');
    const third = uniqueName('Treppenhaus');
    // Emails to the own address arrive in the own inbox; the first one carries a document.
    for (const [subject, documentIds] of [
      [first, [documentId]],
      [second, []],
      [third, []],
    ] as const) {
      const status = await page.evaluate(
        async ([url, payload]) => {
          let token = '';
          for (let i = 0; i < sessionStorage.length; i++) {
            const value = sessionStorage.getItem(sessionStorage.key(i) ?? '') ?? '';
            token = /"access_token":"([^"]+)"/.exec(value)?.[1] ?? token;
          }
          const response = await fetch(url, {
            method: 'POST',
            headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
            body: JSON.stringify(payload),
          });
          return `${response.status} ${await response.text()}`;
        },
        [
          `/api/v1/mailboxes/${mailboxId}/send`,
          {
            to: [ADDRESS],
            subject,
            text: `Text von ${subject}`,
            documentIds,
            places: [{ contactId }],
          },
        ] as const,
      );
      expect(status).toMatch(/^200/);
    }

    await page.reload();
    const list = page.getByTestId('inbox-messages');
    await expect(list).toContainText(third, { timeout: 30_000 });

    // Reply: kept in "Sent" and in the correspondence.
    await list.getByRole('button', { name: first }).click();
    await expect(page.getByTestId('inbox-subject')).toContainText(first);
    await page.getByTestId('inbox-reply').click();
    let dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('send-subject')).toHaveValue(`Re: ${first}`);
    await expect(dialog.getByTestId('send-to')).toHaveValue(ADDRESS);
    await dialog.getByTestId('send-submit').click();
    await expect(dialog).toHaveCount(0);

    // Forward with the attachment of the email to a second address.
    await page.getByTestId('inbox-forward').click();
    dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('send-subject')).toHaveValue(`Fwd: ${first}`);
    await expect(dialog.getByTestId('send-to')).toHaveValue('');
    await expect(dialog.getByTestId('send-text')).toHaveValue(/Forwarded message/);
    await expect(dialog.getByTestId('send-forward-attachments')).toContainText(fileName);
    await dialog.getByTestId('send-to').fill('hausmeister@opentenancy.test');
    await dialog.getByTestId('send-submit').click();
    await expect(dialog).toHaveCount(0);

    await chooseFolder(page, 'Sent');
    await expect(list).toContainText(`Re: ${first}`);
    await list.getByRole('button', { name: `Fwd: ${first}` }).click();
    await expect(page.getByTestId('inbox-attachment-0')).toContainText(fileName);
    await page.goto('/correspondence?tab=received');
    await expect(page.getByTestId('received-emails')).toContainText(`Re: ${first}`);

    // Move the second email out of the inbox.
    await page.goto('/inbox');
    await list.getByRole('button', { name: second }).click();
    await page.getByTestId('inbox-move').click();
    await page.getByTestId('inbox-move-Sent').click();
    await expect(
      page.locator('mat-snack-bar-container').filter({ hasText: 'moved to Sent' }),
    ).toBeVisible();
    await expect(list).not.toContainText(second);
    await chooseFolder(page, 'Sent');
    await expect(list).toContainText(second);

    // Take over two emails at once.
    await chooseFolder(page, 'Inbox');
    for (const subject of [first, third]) {
      await list.getByRole('checkbox', { name: `Select “${subject}”`, exact: true }).check();
    }
    await page.getByTestId('inbox-take-over-selected').click();
    for (const index of [1, 2]) {
      dialog = page.locator('mat-dialog-container');
      await expect(dialog.getByTestId('note-dialog-title')).toContainText(
        `Take over email ${index} of 2`,
      );
      await expect(dialog.getByTestId('note-links')).not.toBeEmpty();
      await dialog.getByTestId('note-save').click();
    }
    await expect(
      page.locator('mat-snack-bar-container').filter({ hasText: 'taken over: 2, skipped: 0' }),
    ).toBeVisible();
  });
});

/** Connects the clerk's own mailbox at GreenMail through the dialog; returns its ID. */
async function connectMailbox(page: Page): Promise<number> {
  await expect(page.getByTestId('inbox-empty')).toBeVisible();
  await page.getByTestId('mailbox-connect').click();
  const dialog = page.locator('mat-dialog-container');
  await dialog.getByTestId('mailbox-address').fill(ADDRESS);
  await dialog.getByTestId('mailbox-name').fill('Clara Clerk');
  await dialog.getByTestId('mailbox-imap-host').fill(GREENMAIL);
  await dialog.getByTestId('mailbox-imap-port').fill('3143');
  await dialog.getByTestId('mailbox-imap-security').click();
  await page.getByRole('option', { name: 'None' }).click();
  await dialog.getByTestId('mailbox-smtp-host').fill(GREENMAIL);
  await dialog.getByTestId('mailbox-smtp-port').fill('3025');
  await dialog.getByTestId('mailbox-smtp-security').click();
  await page.getByRole('option', { name: 'None' }).click();
  // GreenMail creates the account on its first login, with any password.
  await dialog.getByTestId('mailbox-password').fill('secret');
  await dialog.getByTestId('mailbox-test').click();
  await expect(dialog.getByTestId('mailbox-test-result')).toContainText('worked');
  await dialog.getByTestId('mailbox-save').click();
  await expect(dialog).toHaveCount(0);
  const mailboxes = await callApiJson<{ id: number; address: string }[]>(
    page,
    'GET',
    '/api/v1/mailboxes',
  );
  return mailboxes.find((m) => m.address === ADDRESS)!.id;
}

/** A contact with the mailbox's address. */
async function existingContact(page: Page): Promise<number> {
  const { id } = await callApiJson<{ id: number }>(page, 'POST', '/api/v1/contacts', {
    kind: 'PERSON',
    salutation: 'MS',
    firstName: 'Clara',
    lastName: uniqueName('Clerk'),
    email: ADDRESS,
  });
  return id;
}

async function chooseFolder(page: Page, name: string): Promise<void> {
  await page.getByTestId('inbox-folder').click();
  await page.getByRole('option', { name, exact: true }).click();
}
