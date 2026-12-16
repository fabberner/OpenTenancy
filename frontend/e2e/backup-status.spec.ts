import { expect, test } from '@playwright/test';

import { writeBackupStatus } from './support/backup-status';
import { USERS, login } from './support/login';

/** Requirement 083: the backup status for administrators, nothing for other roles. */
test.describe('backup status', () => {
  test('administrators see the traffic light, the cards and the problems', async ({ page }) => {
    writeBackupStatus();
    await login(page, USERS.adminA, '/settings');
    await page.getByTestId('settings-tab-operation').click();
    await expect(page.getByTestId('backup-level')).toHaveAttribute('data-level', 'GREEN');
    await expect(page.getByTestId('backup-card-database')).toContainText('50 MB');
    await expect(page.getByTestId('backup-card-restore-test')).toContainText('6 of 6');
    await expect(page.getByTestId('backup-card-storage')).toContainText('S3');
    await expect(page.getByTestId('backup-problems')).toHaveCount(0);

    // Without a target the page is red and says what to do.
    writeBackupStatus((status) => {
      status['target'] = 'none';
    });
    await page.reload();
    await expect(page.getByTestId('backup-level')).toHaveAttribute('data-level', 'RED');
    await expect(page.getByTestId('backup-problem-NO_TARGET')).toContainText(
      'No backup target configured',
    );
    writeBackupStatus();
  });

  test('other roles neither see the entry nor the page', async ({ page }) => {
    await login(page, USERS.managerA, '/settings');
    await expect(page.getByTestId('settings-tab-users')).toHaveCount(0);
    // The manager reads the audit log under "Operation", but not the backup status.
    await page.getByTestId('settings-tab-operation').click();
    await expect(page).toHaveURL(/\/settings\/audit-log$/);
    await expect(page.getByTestId('settings-page-backup')).toHaveCount(0);
    const status = await page.evaluate(async () => {
      const response = await fetch('/api/v1/system/backup-status');
      return response.status;
    });
    expect([401, 403]).toContain(status);
  });
});
