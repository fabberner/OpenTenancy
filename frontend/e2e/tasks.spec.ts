import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Requirement 017: tasks and generated tasks; inspections in inspections.spec.ts (requirement 175). */
test.describe('tasks', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('manager assigns a task to herself, sees it in the navigation and completes it', async ({
    page,
  }) => {
    const title = `E2E-Aufgabe-${Date.now()}`;
    await login(page, USERS.managerA, '/tasks');

    await byTestId(page, 'task-add').click();
    await byTestId(page, 'task-title').fill(title);
    await byTestId(page, 'task-assignee').click();
    await page.getByRole('option', { name: 'Mia Manager' }).click();
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/tasks') && r.request().method() === 'POST',
    );
    await byTestId(page, 'task-save').click();
    expect((await created).status()).toBe(201);
    await expect(byTestId(page, 'task-badge')).toBeVisible();
    // Requirement 042: the number is readable in light and dark mode.
    for (const colorScheme of ['light', 'dark'] as const) {
      await page.emulateMedia({ colorScheme });
      // The badge is drawn anew with a new number; without its element there are no colours for a moment.
      await expect(async () => {
        expect(await badgeContrast(page)).toBeGreaterThanOrEqual(4.5);
      }).toPass({ timeout: 5_000 });
    }
    await page.emulateMedia({ colorScheme: null });

    await byTestId(page, 'task-scope').click();
    await byTestId(page, 'task-scope-MINE').click();
    const row = byTestId(page, 'tasks').getByRole('row', { name: new RegExp(title) });
    await expect(row).toContainText('Mia Manager');
    await row.getByRole('button', { name: 'Done' }).click();
    await expect(row).toHaveCount(0);

    await page.getByRole('tab', { name: 'Done and cancelled' }).click();
    await expect(byTestId(page, 'tasks')).toContainText(title);
  });

  test('reader sees the tasks without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/tasks');

    await expect(byTestId(page, 'tasks')).toBeVisible();
    await expect(byTestId(page, 'task-add')).toHaveCount(0);
    await expect(page.locator('[data-testid^="task-complete-"]')).toHaveCount(0);
  });
});

/** Contrast ratio (WCAG) of the text and background color of the task badge. */
async function badgeContrast(page: Page): Promise<number> {
  const [fg, bg] = await page.getByTestId('task-badge').evaluate((el) => {
    const style = getComputedStyle(el);
    return [style.color, style.backgroundColor];
  });
  const luminance = (rgb: string) => {
    const [r, g, b] = rgb
      .match(/\d+(\.\d+)?/g)!
      .slice(0, 3)
      .map((c) => {
        const v = Number(c) / 255;
        return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
      });
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
  };
  const [light, dark] = [luminance(fg), luminance(bg)].sort((a, b) => b - a);
  return (light + 0.05) / (dark + 0.05);
}
