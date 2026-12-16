import { expect, test } from '@playwright/test';

import { callApiJson } from '../e2e/support/api';
import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

interface Page<T> {
  readonly items: T[];
}

interface Item {
  readonly id: number;
  readonly version: number;
  readonly status: string;
}

/**
 * Requirement 094: the task and the ticket board. Two demo tasks are moved to "in progress" and "waiting" for the
 * picture and back to open afterwards.
 */
forEachLanguage((language) => {
  test('boards', async ({ page }) => {
    await login(page, USERS.managerA, '/tasks');
    await settle(page);
    const tasks = await callApiJson<Page<Item>>(page, 'GET', '/api/v1/tasks?size=2&sort=dueDate');
    const moved: Item[] = [];
    for (const [index, status] of ['IN_PROGRESS', 'WAITING'].entries()) {
      const task = tasks.items[index];
      moved.push(
        await callApiJson<Item>(page, 'PUT', `/api/v1/tasks/${task.id}/status`, {
          status,
          version: task.version,
        }),
      );
    }
    try {
      await page.reload();
      await page.getByTestId('task-view-board').click();
      await expect(page.getByTestId('task-board-WAITING').locator('li.card')).toHaveCount(1);
      await settle(page);
      await shoot(page, language, 'tasks', 'board');

      await page.goto('/tickets');
      await page.getByTestId('ticket-view-board').click();
      await expect(
        page.getByTestId('ticket-board-IN_PROGRESS').locator('li.card').first(),
      ).toBeVisible();
      await settle(page);
      await shoot(page, language, 'tickets', 'board');
      await page.getByTestId('ticket-view-list').click();
      await page.goto('/tasks');
      await page.getByTestId('task-view-list').click();
    } finally {
      for (const task of moved) {
        await callApiJson(page, 'PUT', `/api/v1/tasks/${task.id}/status`, {
          status: 'OPEN',
          version: task.version,
        });
      }
    }
  });
});
