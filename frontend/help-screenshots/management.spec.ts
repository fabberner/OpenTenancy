import { expect, test } from '@playwright/test';

import { writeBackupStatus } from '../e2e/support/backup-status';
import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, shoot } from './support/shoot';
import { moreAction } from '../e2e/support/more';

/** Screenshots of the professional management chapters (requirement 039). */
forEachLanguage((language) => {
  test('management', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/settings/users');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'users-and-roles', 'list', { area: main });
    // Requirement 077: the invitation dialog with "All roles" ticked.
    const invite = await openDialog(page, page.getByTestId('user-invite'));
    await page.getByTestId('invite-email').fill('kollegin@example.com');
    await page.getByTestId('role-ALL').click();
    await shoot(page, language, 'users-and-roles', 'dialog', { area: invite });
    await escape(page);
    await expect(invite).toHaveCount(0);

    // An owner statement of the previous month for the demo property, deleted again at the end.
    const month = new Date();
    month.setMonth(month.getMonth() - 1);
    const startMonth = `${month.getFullYear()}-${String(month.getMonth() + 1).padStart(2, '0')}`;
    await page.goto('/accounting/owner-statements');
    await openDialog(page, page.getByTestId('owner-statement-add'));
    await page.getByTestId('owner-statement-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await page.getByTestId('owner-statement-kind').click();
    await page.getByRole('option', { name: language === 'de' ? 'Monat' : 'Month' }).click();
    await page.getByTestId('owner-statement-start').fill(startMonth);
    await page.getByTestId('owner-statement-save').click();
    await expect(page.getByTestId('owner-statement-title')).toBeVisible();
    await shoot(page, language, 'owner-statements', 'page');
    await (await moreAction(page, 'owner-statement-delete')).click();
    await page.getByTestId('confirm-ok').click();
    await expect(page.getByTestId('owner-statements')).toBeVisible();

    await page.goto('/accounting/datev');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'datev-export', 'page', { area: main });

    await page.goto('/settings/audit-log');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'audit-log', 'page', { area: main });

    writeBackupStatus();
    await page.goto('/settings/backup');
    await expect(page.getByTestId('backup-level')).toHaveAttribute('data-level', 'GREEN');
    await shoot(page, language, 'installation-and-operation', 'backup-status', { area: main });

    // Requirement 146: the email settings with a sent test email.
    await page.goto('/settings');
    await page.getByTestId('email-test').click();
    await expect(page.getByTestId('email-test-result')).not.toBeEmpty();
    const section = page.getByTestId('email-section');
    await section.scrollIntoViewIfNeeded();
    await shoot(page, language, 'installation-and-operation', 'email', { area: section });

    await page.goto('/bulk-runs');
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await shoot(page, language, 'bulk-runs', 'page', { area: main });
  });
});
