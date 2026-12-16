import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Screenshots of the section "Creating the lease contract" (requirement 065), on the demo draft lease. */
forEachLanguage((language) => {
  test('lease-contracts', async ({ page }) => {
    await login(page, USERS.adminA, '/leases?status=DRAFT');
    await page
      .getByRole('row', { name: /Yilmaz/ })
      .first()
      .click();
    await page.waitForURL(/\/leases\/\d+$/);
    await openTab(page, 'lease-tab-documents');
    const section = page.getByTestId('contract-section');
    await expect(section).toBeVisible();

    const dialog = await openDialog(page, section.getByTestId('contract-create-open'));
    await dialog.getByTestId('contract-next').click();
    await expect(dialog.getByTestId('contract-clause-PETS')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'leases', 'contract-wizard', { area: dialog });
    await dialog.getByTestId('contract-next').click();
    await dialog.getByTestId('contract-condition-RENOVATED').click();
    await dialog.getByTestId('contract-next').click();
    await dialog.getByTestId('contract-create').click();
    await expect(dialog).toHaveCount(0);

    await expect(section.getByTestId('contract-list')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'leases', 'contract-section', { area: section });
  });
});
