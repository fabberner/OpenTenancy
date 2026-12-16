import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 056: document templates with check, preview, comparison and reset. */
test.describe('document templates', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('the changed dunning letter of the demo organization is shown read-only to managers', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/settings');
    await byTestId(page, 'settings-tab-templates').click();
    await byTestId(page, 'settings-page-document-templates').click();
    await expect(byTestId(page, 'template-status-DUNNING_LETTER-de')).toHaveText('Changed');
    await expect(byTestId(page, 'template-status-UTILITY_STATEMENT-de')).toHaveText('Shipped');
    await byTestId(page, 'document-template-DUNNING_LETTER-de').click();
    await expect(byTestId(page, 'document-template-status')).toContainText(
      'Your own copy is used.',
    );
    await expect(byTestId(page, 'document-template-body')).toHaveAttribute(
      'contenteditable',
      'false',
    );
    await expect(byTestId(page, 'document-template-save')).toHaveCount(0);
    await page.getByRole('tab', { name: 'Variables' }).click();
    await expect(byTestId(page, 'document-template-variables')).toContainText('rows.amount');
  });

  test('an administrator changes a template, sees errors and the comparison, and resets it', async ({
    page,
  }) => {
    await login(page, USERS.adminB, '/settings/templates/DUNNING_LETTER/de');
    const editor = byTestId(page, 'document-template-body');
    await expect(editor).toContainText('<!DOCTYPE html>');
    await expect(byTestId(page, 'document-template-page-0')).toBeVisible();

    // Back to the shipped template if a former run left a copy.
    if (await byTestId(page, 'document-template-reset').isVisible()) {
      await byTestId(page, 'document-template-reset').click();
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'document-template-reset')).toHaveCount(0);
    }

    // A short template of its own; the editor only draws the visible lines, so the test writes it as a whole.
    const own = (deadline: string) => `<html><body>
<h1 th:text="\${title}">Mahnung</h1>
<table><tr th:each="row : \${rows}"><td th:text="\${row.item}">Miete</td><td th:text="\${row.amount}">0</td></tr></table>
<p>Gesamt <span th:text="\${total}">0</span>, zu zahlen bis <span th:text="\${${deadline}}">01.01.</span>.</p>
<p>Bürozeiten: Montag bis Freitag.</p>
</body></html>`;
    // Required content missing: the deadline.
    await editor.fill(own('date'));
    await expect(byTestId(page, 'document-template-findings')).toContainText(
      'Required content is missing: deadline.',
    );
    await expect(byTestId(page, 'document-template-save')).toBeDisabled();

    await editor.fill(own('deadline'));
    await expect(byTestId(page, 'document-template-findings')).toHaveCount(0);
    await byTestId(page, 'document-template-save').click();
    await expect(byTestId(page, 'document-template-status')).toContainText(
      'Your own copy is used.',
    );

    await byTestId(page, 'template-compare-toggle').click();
    await expect(byTestId(page, 'template-compare')).toContainText('Bürozeiten');

    await byTestId(page, 'document-template-reset').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'document-template-status')).toContainText(
      'The shipped template is used.',
    );
    await expect(editor).toContainText('<!DOCTYPE html>');
  });

  test('email templates show subject and text in the preview', async ({ page }) => {
    await login(page, USERS.adminB, '/settings/templates');
    await expect(page.getByTestId('template-group-EMAILS')).toContainText('Portal notification');
    await page.getByTestId('document-template-EMAIL_PORTAL_NOTIFICATION-de').click();
    const email = page.getByTestId('document-template-email');
    await expect(email).toContainText('Subject:');
    await expect(email).toContainText('Guten Tag,');
  });
});
