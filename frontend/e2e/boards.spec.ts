import { Locator, Page, expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { uniqueName } from './support/names';

/**
 * Requirement 094: tasks and tickets as boards. Cards move by drag and drop or with the menu "Move to"; a task in
 * progress stays open, done is the completion; the ticket board allows only the ticket transitions.
 */
test.describe('boards', { tag: '@core' }, () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  /** Opens the menu "Move to" of the card and chooses the column; again if the board reloaded meanwhile. */
  async function moveWithMenu(
    page: Page,
    card: Locator,
    item: RegExp,
    column: Locator,
    title: string,
  ): Promise<void> {
    await expect(async () => {
      if ((await page.getByRole('menu').count()) > 0) {
        await page.keyboard.press('Escape');
      }
      await card.locator('[data-testid*="-board-move-"]').first().click({ timeout: 2000 });
      await page.getByRole('menuitem', { name: item }).click({ timeout: 2000 });
      await expect(column).toContainText(title, { timeout: 3000 });
    }).toPass({ timeout: 30_000 });
  }

  /** The columns are as high as the longest one: the card is dropped beside itself in the target column. */
  async function drag(page: Page, source: Locator, target: Locator): Promise<void> {
    await source.scrollIntoViewIfNeeded();
    const from = (await source.boundingBox())!;
    const to = (await target.boundingBox())!;
    const y = from.y + from.height / 2;
    await page.mouse.move(from.x + from.width / 2, y);
    await page.mouse.down();
    await page.mouse.move(from.x + from.width / 2 + 10, y + 10, { steps: 5 });
    await page.mouse.move(to.x + to.width / 2, y, { steps: 20 });
    await page.mouse.up();
  }

  test('a task moves from open to in progress to done on the board', async ({ page }) => {
    const title = uniqueName('Board-Aufgabe');
    await login(page, USERS.managerA, '/tasks');
    const today = new Date().toISOString().slice(0, 10);
    expect(
      await callApi(page, 'POST', '/api/v1/tasks', { type: 'CALL', title, dueDate: today }),
    ).toBe(201);

    await byTestId(page, 'task-view-board').click();
    const card = byTestId(page, 'task-board').locator('li', { hasText: title });
    await expect(byTestId(page, 'task-board-OPEN')).toContainText(title);

    // Drag and drop to "in progress": the CDK needs several mouse moves to start dragging.
    await drag(page, card, byTestId(page, 'task-board-IN_PROGRESS'));
    await expect(byTestId(page, 'task-board-IN_PROGRESS')).toContainText(title);
    // Still an open task in the list.
    await byTestId(page, 'task-view-list').click();
    await byTestId(page, 'task-search').fill(title);
    await expect(byTestId(page, 'tasks')).toContainText('In progress');

    // With the menu to "done".
    await byTestId(page, 'task-view-board').click();
    await moveWithMenu(page, card, /Done/, byTestId(page, 'task-board-DONE'), title);
    await expect(byTestId(page, 'task-board-IN_PROGRESS')).not.toContainText(title);

    // The choice of the view is remembered.
    await page.reload();
    await expect(byTestId(page, 'task-board')).toBeVisible();
  });

  test('a ticket moves to waiting; a done ticket can only be reopened', async ({ page }) => {
    const title = uniqueName('Board-Ticket');
    await login(page, USERS.managerA, '/tickets');
    const properties = await callApiJson<{ items: { id: number; name: string }[] }>(
      page,
      'GET',
      '/api/v1/properties?q=Lindenhof',
    );
    await callApiJson(page, 'POST', '/api/v1/tickets', {
      propertyId: properties.items[0].id,
      title,
      priority: 'NORMAL',
      reportedAt: new Date().toISOString().slice(0, 10),
    });

    await page.goto('/tickets');
    await byTestId(page, 'ticket-view-board').click();
    await byTestId(page, 'ticket-search').fill(title);
    // The search reloads the board; the demo ticket in progress disappears.
    await expect(byTestId(page, 'ticket-board-count-IN_PROGRESS')).toHaveText('0');
    const card = byTestId(page, 'ticket-board').locator('li', { hasText: title });
    await expect(byTestId(page, 'ticket-board-NEW')).toContainText(title);

    await moveWithMenu(page, card, /Waiting/, byTestId(page, 'ticket-board-WAITING'), title);
    await moveWithMenu(page, card, /Done/, byTestId(page, 'ticket-board-DONE'), title);

    await card.locator('[data-testid^="ticket-board-move-"]').first().click();
    await expect(page.getByRole('menuitem', { name: /Waiting/ })).toBeDisabled();
    await expect(page.getByRole('menuitem', { name: /In progress/ })).toBeEnabled();
    await page.keyboard.press('Escape');
  });

  test('read-only users see the board without moving', async ({ page }) => {
    await login(page, USERS.readerA, '/tasks');
    await byTestId(page, 'task-view-board').click();
    await expect(byTestId(page, 'task-board')).toBeVisible();
    await expect(page.locator('[data-testid^="task-board-move-"]')).toHaveCount(0);
  });
});
