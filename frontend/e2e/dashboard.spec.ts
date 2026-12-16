import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/**
 * Requirements 021 and 172: the start page shows the key figures, which match the lists behind them, and "To do"
 * by urgency for what the user may work on.
 */
test.describe('dashboard', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('figures link to their lists and match them', async ({ page }) => {
    await login(page, USERS.accountantA, '/');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Overview');
    for (const figure of ['vacancy', 'open-items', 'tickets', 'tasks']) {
      await expect(byTestId(page, `kpi-${figure}`)).toBeVisible();
    }
    await expect(byTestId(page, 'deadlines')).toBeVisible();
    // An accountant works on tasks, accounting and the Paperless inbox, not on tickets or requests (decision 461).
    // Which rows appear depends on what other tests left open, so only the kinds are checked.
    const rows = byTestId(page, 'todo').locator('[data-testid^="todo-"]');
    await expect(rows.first()).toBeVisible();
    const kinds = await rows.evaluateAll((links) =>
      links.map((l) => l.getAttribute('data-testid')),
    );
    const accountant = [
      'myTasks',
      'overdueTasks',
      'unassignedTasks',
      'dunningDrafts',
      'payments',
      'documentInbox',
      'done',
    ];
    expect(kinds.filter((k) => !accountant.includes(k!.replace('todo-', '')))).toEqual([]);

    // Leases in arrears = rows of the open items list.
    const arrears = Number((await byTestId(page, 'leases-in-arrears').innerText()).split(' ')[0]);
    await byTestId(page, 'kpi-open-items').click();
    await expect(page).toHaveURL(/\/accounting\/dunning$/);
    await expect(byTestId(page, 'open-items').locator('tbody tr.mat-mdc-row')).toHaveCount(arrears);
  });

  test('"To do" leads to the urgent tickets', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await expect(byTestId(page, 'dashboard-greeting')).toContainText('need your attention today');

    // Urgent tickets: the demo heating failure, in the list filtered by priority.
    await byTestId(page, 'todo-urgentTickets').click();
    await expect(page).toHaveURL(/\/tickets\?priority=URGENT/);
    await expect(byTestId(page, 'tickets')).toContainText('Heizung in Haus A ausgefallen');
    await expect(byTestId(page, 'tickets')).not.toContainText('Wasserhahn in der Küche tropft');
  });

  test('readers see the figures and deadlines, but no "To do"', async ({ page }) => {
    await login(page, USERS.readerA, '/');
    await expect(byTestId(page, 'figures')).toBeVisible();
    await expect(byTestId(page, 'deadlines')).toBeVisible();
    await expect(byTestId(page, 'todo')).toHaveCount(0);
  });

  test('the property filter is remembered', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    await byTestId(page, 'dashboard-property').click();
    const loaded = page.waitForResponse((r) => r.url().includes('/api/v1/dashboard?propertyId='));
    // Requirement 193: the property is a filter chip with a menu.
    await page.getByRole('menuitemradio', { name: 'Wohnanlage Lindenhof' }).click();
    await loaded;
    await page.reload();
    await expect(byTestId(page, 'dashboard-property')).toContainText('Wohnanlage Lindenhof');

    // Back to all properties for other tests in this browser.
    await byTestId(page, 'dashboard-property-remove').click();
  });
});

/** Requirement 172 on a phone: two figures per row, then "To do", the deadlines and the charts in one column. */
test.describe('dashboard on a phone', { tag: '@mobile' }, () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('stacks the figures two by two and "To do" first', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const box = async (id: string) => (await page.getByTestId(id).boundingBox())!;

    const vacancy = await box('kpi-vacancy');
    const openItems = await box('kpi-open-items');
    const tickets = await box('kpi-tickets');
    expect(Math.abs(vacancy.y - openItems.y)).toBeLessThan(2);
    expect(tickets.y).toBeGreaterThan(vacancy.y + vacancy.height - 2);

    const todo = await box('todo');
    const deadlines = await box('deadlines');
    const chart = await box('tile-vacancy-chart');
    expect(todo.y).toBeLessThan(deadlines.y);
    expect(deadlines.y).toBeLessThan(chart.y);
    expect(todo.x + todo.width).toBeLessThanOrEqual(391);
  });
});
