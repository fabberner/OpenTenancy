import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { chooseLoadedOption } from './support/select';
import { openTab } from './support/tabs';

/** Cancels the running processes of a template, so that a repeated run can start it again. */
async function cancelRunning(page: Page, templateCode: string): Promise<void> {
  for (;;) {
    await page.goto(`/processes?status=RUNNING&templateCode=${templateCode}`);
    const list = page.getByTestId('processes');
    await expect(list).toBeVisible();
    await page.waitForLoadState('networkidle');
    const link = list.locator('[data-testid^="process-link-"]').first();
    if ((await link.count()) === 0) {
      return;
    }
    await link.click();
    await page.getByTestId('process-cancel').click();
    await page.getByTestId('process-reason').fill('E2E cleanup');
    await page.getByTestId('process-reason-save').click();
    await expect(page.getByTestId('process-status')).toHaveText(/Cancelled|Abgebrochen/);
  }
}

/** Requirement 062: process templates and running processes. */
test.describe('processes', () => {
  test('manager runs "Termination and move-out" on a lease', async ({ page }) => {
    await login(page, USERS.managerA, '/processes');
    await cancelRunning(page, 'TERMINATION');

    await page.goto('/leases');
    await page.getByRole('row', { name: /M-000001/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    await openTab(page, 'lease-tab-processes');
    const section = page.getByTestId('process-section');

    await section.getByTestId('process-start').click();
    await chooseLoadedOption(
      page,
      'process-start-template',
      page.getByTestId('process-template-TERMINATION'),
    );
    const year = new Date().getFullYear() + 1;
    await page.getByTestId('process-start-reference').fill(`${year}-03-31`);
    const preview = page.getByTestId('process-start-preview');
    // Step 3 (announce the pre-inspection) is due 30 days before the end, step 6 (handover) on the end.
    await expect(preview.locator('li').nth(2)).toContainText(`01/03/${year}`);
    await expect(preview.locator('li').nth(5)).toContainText(`31/03/${year}`);
    // Earlier letters of the demo data may make steps look done; here every step starts open.
    for (const done of await preview.locator('[data-testid^="process-start-done-"] input').all()) {
      await done.uncheck();
    }
    await page.getByTestId('process-start-save').click();

    await expect(section.getByTestId('process-progress')).toBeVisible();
    // Step 10 waits for the handover; the demo copy of the template adds an 11th step (requirement 225).
    await expect(section.getByTestId('process-step-9')).toContainText(
      'waits for the previous step',
    );

    // Step 2 writes the confirmation letter from its button; the letter completes the step by itself.
    const step = section.getByTestId('process-step-1');
    await step.getByTestId('process-step-action-1').click();
    await expect(page.getByTestId('letter-template')).toContainText(
      /Letter to tenants|Schreiben an Mieter/,
    );
    const written = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/letters') && r.request().method() === 'POST',
    );
    await page.getByTestId('letter-pdf').click();
    expect((await written).status()).toBe(201);
    await expect(step).toContainText('Completed automatically');

    // A step done by hand, an optional step skipped with a reason.
    await section.getByTestId('process-step-done-0').click();
    await expect(section.getByTestId('process-step-0')).toContainText('Done on');
    await section.getByTestId('process-step-more-2').click();
    await page.getByTestId('process-step-skip-2').click();
    await page.getByTestId('process-reason').fill('No pre-inspection needed');
    await page.getByTestId('process-reason-save').click();
    await expect(section.getByTestId('process-step-2')).toContainText(
      'Skipped: No pre-inspection needed',
    );
    await expect(section.getByTestId('process-progress')).toContainText('3 of 11 steps');

    // The open steps are tasks that link back to the process.
    await page.goto('/processes');
    const row = page
      .getByTestId('processes')
      .getByRole('row', { name: /Termination and move-out|Kündigung und Auszug/ });
    await expect(row).toContainText('3 of 11 steps');
    await expect(row).toContainText('M-000001');
    await row.getByRole('link').first().click();
    await expect(page.getByTestId('process-name')).toHaveText(
      /Termination and move-out|Kündigung und Auszug/,
    );
    await page.getByTestId('process-cancel').click();
    await page.getByTestId('process-reason').fill('E2E done');
    await page.getByTestId('process-reason-save').click();
    await expect(page.getByTestId('process-status')).toHaveText('Cancelled');
  });

  test('admin changes a shipped template and resets it', async ({ page }) => {
    await login(page, USERS.adminA, '/settings/process-templates');
    await page.getByTestId('process-template-link-SHUT_OFF_VALVES').click();
    const title = page.getByTestId('process-step-title-1');
    await expect(title).not.toHaveValue('');
    await title.fill('Operate all shut-off valves twice');
    await page.getByTestId('process-template-save').click();
    await expect(page.getByTestId('process-template-reset')).toBeVisible();

    await page.goto('/settings/process-templates');
    await expect(page.getByTestId('process-template-state-SHUT_OFF_VALVES')).toHaveText('Own copy');

    await page.getByTestId('process-template-link-SHUT_OFF_VALVES').click();
    await page.getByTestId('process-template-reset').click();
    await page.getByTestId('confirm-ok').click();
    await expect(page.getByTestId('process-template-reset')).toHaveCount(0);
    await expect(page.getByTestId('process-step-title-1')).not.toHaveValue(
      'Operate all shut-off valves twice',
    );
  });

  test('readers see processes but cannot start them', async ({ page }) => {
    await login(page, USERS.readerA, '/leases');
    await page.getByRole('row', { name: /M-000001/ }).click();
    await openTab(page, 'lease-tab-processes');
    await expect(page.getByTestId('process-section')).toBeVisible();
    await expect(page.getByTestId('process-start')).toHaveCount(0);
  });
  test('manager starts a meter reading from the overview and enters the required date', async ({
    page,
  }) => {
    await login(page, USERS.managerA, '/processes');
    await cancelRunning(page, 'METER_READING');
    await page.goto('/processes');

    // First the object: the property by search.
    await page.getByTestId('process-start').click();
    await page.getByTestId('process-object-type-PROPERTY').click();
    await page.getByTestId('process-object-search').fill('Lindenhof');
    await page.locator('[data-testid^="process-object-option-"]').first().click();
    await page.getByTestId('process-object-next').click();

    // The property has no reading date: the field is required, "Start" waits for it.
    await chooseLoadedOption(
      page,
      'process-start-template',
      page.getByTestId('process-template-METER_READING'),
    );
    await expect(page.getByTestId('process-start-reference-hint')).toContainText('Required');
    await expect(page.getByTestId('process-start-error')).toHaveCount(0);
    await expect(page.getByTestId('process-start-save')).toBeDisabled();
    const year = new Date().getFullYear() + 1;
    await page.getByTestId('process-start-reference').fill(`${year}-03-31`);
    await page.getByTestId('process-start-reference').press('Tab');
    await expect(page.getByTestId('process-start-preview')).toBeVisible();
    await page.getByTestId('process-start-save').click();

    // The new process opens; clean up.
    await page.waitForURL(/\/processes\/\d+$/);
    await expect(page.getByTestId('process-status')).toHaveText(/Running|Läuft/);
    await cancelRunning(page, 'METER_READING');
  });
});
