import { Page, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { rowAction } from './support/more';

/**
 * Requirement 009: open items, dunning drafts, approval and the letters. The approved notice is cancelled again, so
 * the next run proposes level 1 again.
 */
test.describe('dunning', () => {
  // The tests share the drafts of the demo lease of Café Linde GmbH: one after another.
  test.describe.configure({ mode: 'default' });
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('accountant sees the arrears, creates proposals and discards a draft', async ({ page }) => {
    await login(page, USERS.accountantA, '/accounting');
    await byTestId(page, 'to-dunning').click();

    // The commercial demo tenant paid only the first month. A charge counts as open once it is more than the
    // "missing after" days past its due date (requirement 142): early in a month the current rent is not open yet,
    // so the expected amount follows the due dates of the demo charges.
    const missing = await missingRent(page, 'M-000004');
    expect(missing.months).toBeGreaterThanOrEqual(1);
    const cafe = byTestId(page, 'open-items').getByRole('row', { name: /Café Linde GmbH/ });
    await expect(cafe).toContainText(money(missing.amount));
    // Two consecutive months in arrears by more than one monthly rent (§ 543 BGB).
    if (missing.months >= 2) {
      await expect(cafe).toContainText('Check termination');
    } else {
      await expect(cafe).not.toContainText('Check termination');
    }

    await page.getByRole('tab', { name: /Drafts/ }).click();
    const proposed = page.waitForResponse((r) => r.url().endsWith('/dunning-notices/proposals'));
    await byTestId(page, 'dunning-propose').click();
    expect((await proposed).status()).toBe(200);
    const draft = byTestId(page, 'dunning-drafts').getByRole('row', { name: /Café Linde GmbH/ });
    await expect(draft).toContainText('Level 1');

    const discarded = page.waitForResponse((r) => r.url().endsWith('/discard'));
    await draft.getByRole('button', { name: 'Discard' }).click();
    expect((await discarded).status()).toBe(200);
    await expect(draft).toHaveCount(0);
  });

  test('accountant approves a draft, downloads the letters and cancels the notice (requirement 225)', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting/dunning');

    await page.getByRole('tab', { name: /Drafts/ }).click();
    const proposed = page.waitForResponse((r) => r.url().endsWith('/dunning-notices/proposals'));
    await byTestId(page, 'dunning-propose').click();
    expect((await proposed).status()).toBe(200);
    const draft = byTestId(page, 'dunning-drafts').getByRole('row', { name: /Café Linde GmbH/ });
    await expect(draft).toContainText('Level 1');
    const fee = (await draft.locator('td.mat-column-fee').innerText()).trim();

    const approving = page.waitForResponse(
      (r) => r.url().endsWith('/approve') && r.request().method() === 'POST',
    );
    await draft.getByRole('button', { name: 'Approve' }).click();
    const approvedResponse = await approving;
    expect(approvedResponse.status()).toBe(200);
    const notice = (await approvedResponse.json()) as {
      id: number;
      leaseId: number;
      version: number;
      fee: number;
    };
    await expect(draft).toHaveCount(0);

    let cancelled = false;
    try {
      // "Notices sent" lists it with its level; its fee is charged to the lease when the level has one.
      await page.getByRole('tab', { name: 'Notices sent' }).click();
      const row = byTestId(page, `notice-${notice.id}`);
      await expect(row).toContainText('Café Linde GmbH');
      await expect(row).toContainText('Level 1');
      const charges = await callApiJson<{ items: { type: string; amount: number }[] }>(
        page,
        'GET',
        `/api/v1/leases/${notice.leaseId}/charges?size=100`,
      );
      expect(fee).toBe(money(notice.fee));
      if (notice.fee > 0) {
        expect(charges.items.some((c) => c.type === 'DUNNING_FEE' && c.amount === notice.fee)).toBe(
          true,
        );
      }

      // All letters of the page as one PDF.
      const letters = page.waitForResponse((r) => r.url().includes('/dunning-notices/letters'));
      const download = page.waitForEvent('download');
      await byTestId(page, 'dunning-letters').click();
      expect((await letters).status()).toBe(200);
      expect((await download).suggestedFilename()).toBe('Mahnungen.pdf');

      await rowAction(page, row, 'Cancel notice');
      const cancelling = page.waitForResponse((r) => r.url().endsWith('/cancel'));
      await byTestId(page, 'confirm-ok').click();
      expect((await cancelling).status()).toBe(200);
      cancelled = true;
      await expect(row).toHaveCount(0);
    } finally {
      if (!cancelled) {
        // Clean-up of a failed run: the next run proposes level 1 again.
        await callApiJson(page, 'POST', `/api/v1/dunning-notices/${notice.id}/cancel`, {
          version: notice.version,
        });
      }
    }
  });

  test('open items are filtered by property with the total per property (requirement 214)', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/accounting/dunning');

    const cafe = byTestId(page, 'open-items').getByRole('row', { name: /Café Linde GmbH/ });
    await expect(cafe).toBeVisible();
    const property = (await cafe.locator('td.mat-column-property').innerText())
      .split('\n')[0]
      .trim();
    await expect(byTestId(page, 'open-items-totals')).toContainText(property);

    await byTestId(page, 'open-items-property-filter').click();
    await page.getByRole('menuitemradio', { name: property }).click();
    await expect(page).toHaveURL(/openPropertyId=\d+/);
    // The totals follow the filter: one property and the total.
    const totals = byTestId(page, 'open-items-totals');
    await expect(totals.locator('tbody tr')).toHaveCount(1);
    await expect(totals.locator('tbody tr')).toContainText(property);
    const rows = byTestId(page, 'open-items').locator('tbody tr.mat-mdc-row');
    await expect(rows.first()).toContainText(property);
    for (const text of await rows.allInnerTexts()) {
      expect(text).toContain(property);
    }
    await expect(byTestId(page, 'open-items-total')).toContainText(String(await rows.count()));

    // Sorting by age keeps the filter.
    await byTestId(page, 'open-items').getByRole('button', { name: 'Age' }).click();
    await expect(page).toHaveURL(/openSort=daysOverdue/);
    await expect(page).toHaveURL(/openPropertyId=\d+/);
  });

  test('reader sees open items and settings without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/accounting/dunning');

    await expect(byTestId(page, 'open-items')).toContainText('Café Linde GmbH');
    await page.getByRole('tab', { name: 'Settings' }).click();
    await expect(byTestId(page, 'dunning-minimum')).toBeDisabled();
    await expect(byTestId(page, 'dunning-settings-save')).toHaveCount(0);
  });
});

/** The open rent of a lease that is "missing" today, i.e. more than the configured days past its due date. */
async function missingRent(
  page: Page,
  reference: string,
): Promise<{ amount: number; months: number }> {
  const leases = await callApiJson<{ items: { id: number; reference?: string }[] }>(
    page,
    'GET',
    `/api/v1/leases?q=${reference}`,
  );
  const lease = leases.items.find((l) => l.reference === reference)!;
  const { rentMissingAfterDays } = await callApiJson<{ rentMissingAfterDays?: number }>(
    page,
    'GET',
    '/api/v1/dunning-settings',
  );
  const charges = await callApiJson<{
    items: { type: string; dueDate: string; openAmount: number; periodFrom: string }[];
  }>(page, 'GET', `/api/v1/leases/${lease.id}/charges?size=100`);
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
  const missing = charges.items.filter((c) => {
    if (c.type !== 'RENT' || c.openAmount <= 0) {
      return false;
    }
    const due = new Date(`${c.dueDate}T00:00:00Z`);
    due.setUTCDate(due.getUTCDate() + (rentMissingAfterDays ?? 3));
    return due.toISOString().slice(0, 10) < todayIso;
  });
  return {
    amount: missing.reduce((sum, c) => sum + c.openAmount, 0),
    months: new Set(missing.map((c) => c.periodFrom.slice(0, 7))).size,
  };
}

function money(amount: number): string {
  return `€${amount.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}
