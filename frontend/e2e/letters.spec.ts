import { APIRequestContext, Page, expect, test } from '@playwright/test';

import { chooseLetterTemplate } from './support/letters';
import { USERS, login } from './support/login';

/** Mailpit catches all emails of the local stack (infra/docker-compose.yml, ADR-014). */
const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

interface MailpitSearch {
  readonly messages: readonly {
    readonly Subject: string;
    readonly To: readonly { readonly Address: string }[];
    readonly Attachments: number;
  }[];
}

async function mails(request: APIRequestContext, subject: string): Promise<MailpitSearch> {
  const response = await request.get(`${MAILPIT}/api/v1/search`, {
    params: { query: `subject:"${subject}"` },
  });
  return (await response.json()) as MailpitSearch;
}

/** Requirement 019: letters from templates, sent by email. */
test.describe('letters', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager writes a letter to the tenants and sends it by email', async ({
    page,
    request,
  }) => {
    const subject = `E2E-Brief-${Date.now()}`;
    await login(page, USERS.managerA, '/leases');
    await page.getByRole('row', { name: /M-000001/ }).click();

    await byTestId(page, 'lease-write-letter').click();
    await chooseLetterTemplate(page, 'Schreiben an Mieter');
    await byTestId(page, 'letter-subject').fill(subject);
    const body = byTestId(page, 'letter-body');
    await body.fill(
      (await body.inputValue()).replace('[Ihr Text]', 'die **Hausversammlung** ist am Montag.'),
    );
    await byTestId(page, 'letter-preview').click();
    const preview = byTestId(page, 'letter-preview-content');
    await expect(preview).toContainText('Herr Jonas Schulz');
    await expect(preview).toContainText('Sehr geehrte Frau Schulz, sehr geehrter Herr Schulz,');
    await expect(preview.locator('strong')).toHaveText('Hausversammlung');
    await expect(byTestId(page, 'letter-recipients')).toContainText('jonas.schulz@example.com');

    const written = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/letters') && r.request().method() === 'POST',
    );
    await byTestId(page, 'letter-email').click();
    expect((await written).status()).toBe(201);
    await expect(page.getByText('please send the letter by post')).toBeVisible();

    // The outbox job sends it within seconds, with the letter as PDF.
    await expect
      .poll(async () => (await mails(request, subject)).messages.length, { timeout: 45_000 })
      .toBe(1);
    const [mail] = (await mails(request, subject)).messages;
    expect(mail.To.map((to) => to.Address)).toEqual(['jonas.schulz@example.com']);
    expect(mail.Attachments).toBe(1);

    await page.goto('/correspondence');
    const row = byTestId(page, 'letters').getByRole('row', { name: new RegExp(subject) });
    await expect(row).toContainText('M-000001');
    await expect(row).toContainText('Sent');

    // Requirement 134: the email outbox is searched and filtered; a row opens the email.
    await page.getByRole('tab', { name: 'Email outbox' }).click();
    await byTestId(page, 'email-search').fill(subject);
    await byTestId(page, 'email-status-filter').click();
    await byTestId(page, 'email-status-filter-SENT').click();
    const emails = byTestId(page, 'emails');
    const email = emails.locator('tr[data-testid^="email-"]');
    await expect(email).toHaveCount(1);
    await expect(email).toContainText('jonas.schulz@example.com');
    await email.locator('td').first().click();
    await expect(byTestId(page, 'email-detail-subject')).toHaveText(subject);
    await expect(page.locator('mat-dialog-container')).toContainText('jonas.schulz@example.com');
    await expect(byTestId(page, 'email-detail-status')).toContainText('Sent');
    await byTestId(page, 'email-detail-close').click();
  });

  test('templates are searched and filtered by language and category (requirement 134)', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/correspondence');
    await page.getByRole('tab', { name: 'Templates' }).click();
    const rows = byTestId(page, 'templates').locator('tr.mat-mdc-row');

    /** The distinct texts of a column of the listed templates. */
    const column = async (name: string) => [
      ...new Set(
        (await rows.locator(`td.mat-column-${name}`).allTextContents()).map((t) => t.trim()),
      ),
    ];

    await byTestId(page, 'template-search').fill('Termin');
    await expect(byTestId(page, 'templates')).toContainText('Terminankündigung');
    await expect
      .poll(async () => (await rows.allTextContents()).every((text) => /Termin/i.test(text)))
      .toBe(true);

    await byTestId(page, 'template-search').fill('');
    await byTestId(page, 'template-language-filter').click();
    await byTestId(page, 'template-language-filter-en').click();
    await expect.poll(() => column('language')).toEqual(['English']);

    await byTestId(page, 'template-category-filter').click();
    await byTestId(page, 'template-category-filter-TENANT').click();
    await page.keyboard.press('Escape');
    await expect.poll(() => column('category')).toEqual(['Tenants']);
    await expect.poll(() => column('language')).toEqual(['English']);
  });

  test('templates can be changed by managers and are read-only for readers', async ({ page }) => {
    await login(page, USERS.readerA, '/correspondence');
    await page.getByRole('tab', { name: 'Templates' }).click();
    await expect(byTestId(page, 'template-APPOINTMENT')).toContainText('Terminankündigung');
    await expect(byTestId(page, 'template-add')).toHaveCount(0);
    await expect(page.locator('[data-testid^="template-edit-"]')).toHaveCount(0);
  });

  test('the template editor completes placeholders and marks unknown ones (requirement 054)', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/correspondence');
    await page.getByRole('tab', { name: 'Templates' }).click();
    await byTestId(page, 'template-add').click();
    const body = byTestId(page, 'template-body');
    await expect(body).toBeVisible();
    await body.click();
    await page.keyboard.type('Hallo {{tenant.na');
    const completion = page.locator('.cm-tooltip-autocomplete');
    await completion.getByRole('option', { name: /tenant\.names/ }).click();
    await expect(body).toHaveText('Hallo {{tenant.names}}');

    await page.keyboard.type(' und {{ticket.title}}');
    await expect(page.locator('.cm-lintRange-error')).toHaveText('{{ticket.title}}');
    await expect(byTestId(page, 'template-findings')).toContainText(
      'Line 1: The placeholder ticket.title is not available for this category.',
    );
    await page.getByRole('button', { name: 'Cancel' }).click();
  });

  test('old links lead to the correspondence with its email tab (requirement 159)', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/');
    await page.goto('/letters');
    await expect(page).toHaveURL(/\/correspondence$/);
    await expect(page.getByRole('heading', { name: 'Correspondence' })).toBeVisible();
    await page.getByRole('tab', { name: 'Emails' }).click();
    await expect(byTestId(page, 'received-emails')).toBeVisible();
  });
});
