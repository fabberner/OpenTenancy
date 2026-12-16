import { Locator, Page, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Setup" (requirement 154): one picture per step (requirement 224) and the standard
 * templates of the templates step (requirement 222). The steps are opened by their titles; nothing is saved and
 * **Next** is never clicked, which would mark a step as done.
 */
forEachLanguage((language) => {
  test('setup', async ({ page }) => {
    await login(page, USERS.adminA, '/setup');
    await expect(page.getByTestId('setup-next-ORGANIZATION')).toBeVisible();
    await expect(page.getByTestId('organization-name')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'setup', 'management');

    await openStep(page, page.getByTestId('setup-label-USERS'), 'setup-next-USERS');
    await expect(page.getByTestId('user-table').locator('tr.mat-mdc-row').first()).toBeVisible();
    await shoot(page, language, 'setup', 'users');

    // Requirement 222: the standard templates of the templates step, each with its switch.
    await openStep(page, page.getByTestId('setup-label-TEMPLATES'), 'setup-next-TEMPLATES');
    const templates = page.getByTestId('setup-templates');
    await expect(templates.getByRole('switch').first()).toBeVisible();
    await templates.scrollIntoViewIfNeeded();
    await shoot(page, language, 'setup', 'templates', { area: templates });

    await openStep(page, page.getByTestId('setup-label-EMAIL'), 'setup-next-EMAIL');
    await expect(page.getByTestId('setup-mailbox-hint')).toBeVisible();
    await shoot(page, language, 'setup', 'email');

    await openStep(
      page,
      page.locator('.mat-step-header', { hasText: language === 'de' ? 'Fertig' : 'Done' }),
      'setup-finish',
    );
    await shoot(page, language, 'setup', 'done');
  });
});

/** Opens a step by its title and shows it from its title on. */
async function openStep(page: Page, title: Locator, visible: string): Promise<void> {
  await title.click();
  await expect(page.getByTestId(visible)).toBeVisible();
  await settle(page);
  await title.evaluate((element) =>
    (element.closest('.mat-step-header') ?? element).scrollIntoView({ block: 'start' }),
  );
}
