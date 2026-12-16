import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { noTourState } from './support/no-tour';

/**
 * Requirement 059: a tenant sends an "other request" with an attachment, the management asks a question and writes an
 * internal note, the tenant answers, the management approves with an answer and the tenant sees it.
 */
test.describe('requests', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a request is asked, answered and approved', async ({ page, browser, baseURL }) => {
    const stamp = Date.now();
    const text = `E2E Briefkastenschild ${stamp}`;

    const tenant = await (
      await browser.newContext({ storageState: noTourState(baseURL!) })
    ).newPage();
    await login(tenant, USERS.tenantA, '/portal/requests');
    await byTestId(tenant, 'portal-request-new').click();
    await byTestId(tenant, 'portal-request-type-OTHER').locator('input').check();
    await byTestId(tenant, 'portal-request-text').fill(text);
    await byTestId(tenant, 'portal-request-files').setInputFiles({
      name: 'nachweis.pdf',
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n%%EOF\n'),
    });
    await byTestId(tenant, 'portal-request-submit').click();
    await tenant.waitForURL(/\/portal\/requests\/\d+/);
    await expect(byTestId(tenant, 'portal-request-text')).toHaveText(text);
    const requestUrl = tenant.url();
    const id = requestUrl.split('/').pop()!.split('?')[0];

    // Staff: the request is in the list; a clerk-like manager asks a question and adds a note.
    await login(page, USERS.managerA, '/requests');
    await byTestId(page, 'request-search').fill('Schulz');
    // Requirement 151: the row shows the start of the message, not only the kind of request.
    await expect(byTestId(page, `request-preview-${id}`)).toContainText('E2E Briefkastenschild');
    await byTestId(page, `request-link-${id}`).click();
    await expect(byTestId(page, 'request-text')).toHaveText(text);
    await expect(byTestId(page, 'request-status')).toContainText('In review');
    await expect(page.getByText('nachweis.pdf')).toBeVisible();

    await byTestId(page, 'request-message-text').fill('Interne Notiz: Schild bestellen');
    await byTestId(page, 'request-message-internal').click();
    await byTestId(page, 'request-message-send').click();
    await expect(page.getByText('Interne Notiz: Schild bestellen')).toBeVisible();

    await byTestId(page, 'request-message-text').fill('Welcher Name soll auf das Schild?');
    await byTestId(page, 'request-message-question').click();
    await byTestId(page, 'request-message-send').click();
    await expect(byTestId(page, 'request-status')).toContainText('Waiting for the requester');

    // Tenant: sees the question, not the note, and answers.
    await tenant.goto(requestUrl);
    await expect(byTestId(tenant, 'portal-request-status')).toContainText('Waiting for you');
    await expect(tenant.getByText('Welcher Name soll auf das Schild?')).toBeVisible();
    await expect(tenant.getByText('Interne Notiz')).toHaveCount(0);
    await byTestId(tenant, 'portal-request-reply').fill('Schulz / Wagner');
    await byTestId(tenant, 'portal-request-reply-send').click();
    await expect(byTestId(tenant, 'portal-request-status')).toContainText('In review');

    // Staff: a rejection needs an answer; the approval carries one.
    await page.reload();
    await expect(page.getByText('Schulz / Wagner')).toBeVisible();
    await byTestId(page, 'request-reject').click();
    await expect(byTestId(page, 'request-answer-missing')).toBeVisible();
    await byTestId(page, 'request-answer-text').fill('Das Schild wird nächste Woche angebracht.');
    await byTestId(page, 'request-approve').click();
    // Requirement 151: one follow-up task keeps the request "in progress" for staff.
    await byTestId(page, 'follow-up-chosen-0').locator('input').check();
    await byTestId(page, 'follow-up-approve').click();
    await expect(byTestId(page, 'request-status')).toContainText('In progress');
    await expect(byTestId(page, 'request-follow-ups')).toContainText('Order a craftsman');
    await expect(byTestId(page, 'request-decision')).toHaveCount(0);

    // Tenant: the decision and the answer.
    await tenant.reload();
    await expect(byTestId(tenant, 'portal-request-status')).toContainText('Approved');
    await expect(byTestId(tenant, 'portal-request-answer')).toContainText('nächste Woche');
    await expect(byTestId(tenant, 'portal-request-reply')).toHaveCount(0);
    await tenant.context().close();
  });
});
