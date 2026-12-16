import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Processes" (requirement 062): a "Termination and move-out" on the lease of Jonas and Mia
 * Schulz, started for the pictures and cancelled afterwards, so that the next language can start it again.
 */
forEachLanguage((language) => {
  test('processes', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.managerA, '/leases');
    await page.getByTestId('lease-search').fill('Schulz');
    await settle(page);
    await page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    await openTab(page, 'lease-tab-processes');
    const section = page.getByTestId('process-section');
    await expect(section).toBeVisible();

    const dialog = await openDialog(page, section.getByTestId('process-start'));
    // The select opens only once the templates are loaded.
    await expect(async () => {
      await page.getByTestId('process-start-template').click();
      await expect(page.getByTestId('process-template-TERMINATION')).toBeVisible({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await page.getByTestId('process-template-TERMINATION').click();
    const year = new Date().getFullYear() + 1;
    await page.getByTestId('process-start-reference').fill(`${year}-03-31`);
    await page.getByTestId('process-start-reference').press('Tab');
    await expect(page.getByTestId('process-start-preview')).toBeVisible();
    await shoot(page, language, 'processes', 'start', { area: dialog });
    await page.getByTestId('process-start-save').click();
    await expect(dialog).toHaveCount(0);

    // The first step done by hand, so that the picture shows the progress.
    await expect(section.getByTestId('process-step-0')).toBeVisible();
    await section.getByTestId('process-step-done-0').click();
    await expect(section.getByTestId('process-progress')).toContainText('1');
    await settle(page);
    await shoot(page, language, 'processes', 'section', { area: section });

    await page.goto('/processes');
    await expect(page.getByTestId('processes').getByRole('link').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'processes', 'overview', { area: main });

    // Starting from the overview: first the object.
    const objectDialog = await openDialog(page, page.getByTestId('process-start'));
    await page.getByTestId('process-object-type-PROPERTY').click();
    await page.getByTestId('process-object-search').fill('Lindenhof');
    await page.locator('[data-testid^="process-object-option-"]').first().click();
    await expect(page.getByTestId('process-object-next')).toBeEnabled();
    await shoot(page, language, 'processes', 'start-object', { area: objectDialog });
    await escape(page);
    await expect(objectDialog).toHaveCount(0);

    await page.goto('/settings/process-templates/TERMINATION');
    await expect(page.getByTestId('process-template-step-0')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'processes', 'template-editor');

    // Cancel the process again.
    await page.goto('/processes');
    await page.getByTestId('processes').getByRole('link').first().click();
    await page.getByTestId('process-cancel').click();
    await page.getByTestId('process-reason').fill('Screenshot');
    await page.getByTestId('process-reason-save').click();
    await expect(page.getByTestId('process-status')).toContainText(
      language === 'de' ? 'Abgebrochen' : 'Cancelled',
    );
  });
});
