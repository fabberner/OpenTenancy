import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirement 016: letters and sending. Final runs cannot be deleted, so the run uses a period without costs and
 * prepayments (2021/2022, start shifted per test run): sending creates no charges and changes no demo balances.
 */
test.describe('statement letters and sending', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  function period(): { from: string; to: string } {
    const start = new Date(Date.UTC(2021, 0, 1) + (Date.now() % 500) * 86_400_000);
    const end = new Date(start);
    end.setUTCFullYear(end.getUTCFullYear() + 1);
    end.setUTCDate(end.getUTCDate() - 1);
    return { from: start.toISOString().slice(0, 10), to: end.toISOString().slice(0, 10) };
  }

  test('accountant finalizes a run, downloads a letter and records the sending', async ({
    page,
  }) => {
    const { from, to } = period();
    await login(page, USERS.accountantA, '/accounting/statements');

    await byTestId(page, 'run-add').click();
    await byTestId(page, 'run-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await byTestId(page, 'run-from').fill(from);
    await byTestId(page, 'run-to').fill(to);
    await byTestId(page, 'run-save').click();
    await expect(byTestId(page, 'run-title')).toContainText('Wohnanlage Lindenhof');

    // Requirement 147: calculate in step 4, finalize and send in step 6.
    await byTestId(page, 'flow-step-4').click();
    await byTestId(page, 'run-calculate').click();
    await expect(byTestId(page, 'flow-step-4')).toHaveAttribute(
      'data-state',
      /current|warning|done/,
    );
    await byTestId(page, 'flow-step-6').click();
    await expect(byTestId(page, 'run-finalize')).toBeEnabled();
    await byTestId(page, 'run-finalize').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'run-status')).toHaveText('Final');

    const actions = page.locator('[data-testid^="statement-actions-"]').first();
    const statementId = (await actions.getAttribute('data-testid'))!.replace(
      'statement-actions-',
      '',
    );

    // The letter as PDF.
    await actions.click();
    const download = page.waitForEvent('download');
    // Writing the letter changes the statement; it is sent with the version of the list loaded again.
    const reloaded = page.waitForResponse((r) =>
      /\/statement-runs\/\d+\/statements$/.test(r.url()),
    );
    await byTestId(page, 'statement-letter').click();
    expect((await download).suggestedFilename()).toMatch(/^Nebenkostenabrechnung-.*\.pdf$/);
    await (await reloaded).finished();

    // Sending long after the deadline: marked, no additional payment.
    await actions.click();
    await byTestId(page, 'statement-send').click();
    await byTestId(page, 'send-date').fill('2026-11-19');
    await expect(byTestId(page, 'send-late')).toBeVisible();
    const sent = page.waitForResponse((r) => r.url().endsWith('/sending'));
    await byTestId(page, 'send-save').click();
    expect((await sent).status()).toBe(200);
    await expect(byTestId(page, `statement-status-${statementId}`)).toContainText('Sent');
    await expect(byTestId(page, 'run-statements')).toContainText('Sent after the deadline');
  });

  test('reader sees the deadline overview', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/statements');
    await byTestId(page, 'to-deadlines').click();

    await expect(byTestId(page, 'deadlines')).toContainText('Wohnanlage Lindenhof');
    await expect(byTestId(page, 'deadlines')).toContainText('Deadline');
  });
});
