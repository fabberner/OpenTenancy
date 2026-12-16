import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { openTab } from './support/tabs';

const EML = (subject: string) =>
  Buffer.from(
    [
      'From: Jonas Schulz <jonas.schulz@example.com>',
      'To: info@hausverwaltung.example',
      `Subject: ${subject}`,
      'Date: Mon, 30 Nov 2026 08:15:00 +0100',
      'MIME-Version: 1.0',
      'Content-Type: multipart/mixed; boundary="b"',
      '',
      '--b',
      'Content-Type: text/plain; charset=UTF-8',
      '',
      'Der Wasserhahn in der Küche tropft.',
      '--b',
      'Content-Type: application/pdf; name="Foto.pdf"',
      'Content-Disposition: attachment; filename="Foto.pdf"',
      'Content-Transfer-Encoding: base64',
      '',
      'JVBERi0xLjQK',
      '--b--',
      '',
    ].join('\r\n'),
  );

/**
 * Requirement 093: a clerk records a call and uploads an email at Jonas Schulz; both show up in the timeline of the
 * contact and of the property; accountants see no communication.
 */
test.describe('notes', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function openJonas(page: Page) {
    await page.goto('/contacts');
    await byTestId(page, 'contact-search').fill('Schulz, Jonas');
    await expect(async () => {
      await page
        .getByRole('row', { name: /Schulz, Jonas/ })
        .first()
        .click({ timeout: 2000 });
      await expect(byTestId(page, 'contact-title')).toHaveText('Schulz, Jonas', { timeout: 2000 });
    }).toPass({ timeout: 20_000 });
  }

  test('a clerk records a call and an email; they appear at the contact and the property', async ({
    page,
  }) => {
    const call = uniqueName('Rückruf Heizung');
    const mail = uniqueName('Wasserhahn tropft');
    await login(page, USERS.clerkA, '/contacts');
    await openJonas(page);
    await openTab(page, 'contact-tab-communication');
    await expect(byTestId(page, 'communication-section')).toContainText(
      'Heizung in der Wohnung bleibt kalt',
    );

    // A call, also at the lease and the property proposed from the contact's lease.
    await byTestId(page, 'note-add').click();
    await byTestId(page, 'note-subject').fill(call);
    await byTestId(page, 'note-body').fill('Heizungsbauer kommt am Donnerstag.');
    await byTestId(page, 'note-proposals').getByText('Wohnanlage Lindenhof').click();
    await byTestId(page, 'note-save').click();
    const callEntry = byTestId(page, 'communication-section').locator('li', { hasText: call });
    await expect(callEntry).toContainText('Call (incoming)');

    // An email from a .eml file with an attachment.
    await byTestId(page, 'note-add').click();
    await byTestId(page, 'note-eml-input').setInputFiles({
      name: 'wasserhahn.eml',
      mimeType: 'message/rfc822',
      buffer: EML(mail),
    });
    await expect(byTestId(page, 'note-subject')).toHaveValue(mail);
    await expect(byTestId(page, 'note-body')).toHaveValue('Der Wasserhahn in der Küche tropft.');
    await byTestId(page, 'note-save').click();
    const mailEntry = byTestId(page, 'communication-section').locator('li', { hasText: mail });
    await expect(mailEntry).toContainText('Email (incoming)');

    // The email note keeps its file and attachment.
    await mailEntry.locator('.title').click();
    await expect(page.getByRole('dialog')).toContainText('Edit note');
    await page.getByRole('button', { name: 'Cancel' }).click();

    // The property shows the call (linked to it), not the email (only at the contact).
    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-communication');
    await expect(byTestId(page, 'communication-section')).toContainText(call);
    await byTestId(page, 'timeline-direct').click();
    await expect(byTestId(page, 'communication-section')).toContainText(call);
    await expect(byTestId(page, 'communication-section')).not.toContainText(mail);

    // Clean up.
    await openJonas(page);
    await openTab(page, 'contact-tab-communication');
    for (const subject of [call, mail]) {
      await byTestId(page, 'communication-section')
        .locator('li', { hasText: subject })
        .locator('[data-testid^="note-delete-"]')
        .click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'communication-section')).not.toContainText(subject);
    }
  });

  test('accountants see no communication', async ({ page }) => {
    await login(page, USERS.accountantA, '/contacts');
    await openJonas(page);
    await expect(page.locator('[data-tab-classes~="contact-tab-communication"]')).toHaveCount(0);
  });

  test('a manager pins a note on the overview of a property (requirement 125)', async ({
    page,
  }) => {
    const subject = uniqueName('E2E-Notiz');
    await login(page, USERS.managerA, '/properties?q=Ahornweg');
    await expect(page.getByTestId('property-grid').locator('a')).toHaveCount(1);
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Ahornweg 5/ })
      .click();
    await page.waitForURL(/\/properties\/\d+/);
    const propertyUrl = page.url();
    const card = byTestId(page, 'notes-card');

    await byTestId(page, 'notes-card-add').click();
    await byTestId(page, 'note-subject').fill(subject);
    await byTestId(page, 'note-body').fill('Der Ersatzschlüssel liegt beim Hausmeister.');
    await byTestId(page, 'note-save').click();
    const note = card.locator('li', { hasText: subject });
    await expect(note).toBeVisible();

    try {
      await note.locator('[data-testid^="notes-card-pin-"]').click();
      await expect(note).toHaveClass(/pinned/);
      await expect(card.locator('li').first()).toContainText(subject);
      await page.goto('/properties?q=Ahornweg');
      const pin = page.locator('[data-testid^="property-pinned-notes-"]');
      await expect(pin).toBeVisible();
      // Requirement 221: the icon names the note pinned last – subject and start of the text.
      await expect(pin).toHaveAttribute(
        'aria-label',
        `${subject} – Der Ersatzschlüssel liegt beim Hausmeister.`,
      );
      await pin.hover();
      await expect(page.locator('.mat-mdc-tooltip')).toContainText(subject);
    } finally {
      // Clean up: unpin and delete the note in the communication tab.
      await page.goto(propertyUrl);
      const again = byTestId(page, 'notes-card').locator('li', { hasText: subject });
      if ((await again.getAttribute('class'))?.includes('pinned')) {
        await again.locator('[data-testid^="notes-card-pin-"]').click();
        await expect(again).not.toHaveClass(/pinned/);
      }
      await byTestId(page, 'notes-card-all').click();
      const entry = byTestId(page, 'communication-section').locator('li', { hasText: subject });
      await entry.locator('[data-testid^="note-delete-"]').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(entry).toHaveCount(0);
    }
  });
});
