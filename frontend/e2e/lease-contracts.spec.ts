import { expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 065: the lease contract of the demo draft lease (Altbau Gartenstraße, Deniz Yilmaz). */
test.describe('lease contracts', () => {
  test('manager creates the lease contract of a draft lease', async ({ page }) => {
    await login(page, USERS.managerA, '/leases?status=DRAFT');
    await page
      .getByRole('row', { name: /Yilmaz/ })
      .first()
      .click();
    await page.waitForURL(/\/leases\/\d+$/);
    await openTab(page, 'lease-tab-documents');
    const section = page.getByTestId('contract-section');
    await expect(section).toBeVisible();

    await section.getByTestId('contract-create-open').click();
    const dialog = page.locator('mat-dialog-container');
    await expect(dialog.getByTestId('contract-facts')).toContainText('Yilmaz');
    await dialog.getByTestId('contract-next').click();
    // Clauses: pets and small repairs are preselected.
    await expect(dialog.getByTestId('contract-clause-PETS').locator('input')).toBeChecked();
    await dialog.getByTestId('contract-next').click();
    await dialog.getByTestId('contract-condition-RENOVATED').click();
    await dialog.getByTestId('contract-key-add').click();
    await dialog.getByTestId('contract-key-kind-0').fill('Wohnungsschlüssel');
    await dialog.getByTestId('contract-next').click();
    await dialog.getByTestId('contract-create').click();
    await expect(dialog).toHaveCount(0);

    await expect(section.getByTestId('contract-list').locator('li').first()).toBeVisible();
    // The new contract is also a document of the lease.
    await page.reload();
    await openTab(page, 'lease-tab-documents');
    await expect(page.getByTestId('document-section')).toContainText('Mietvertrag');
  });

  test('accountants see no contract actions', async ({ page }) => {
    await login(page, USERS.accountantA, '/leases?status=DRAFT');
    await page
      .getByRole('row', { name: /Yilmaz/ })
      .first()
      .click();
    await page.waitForURL(/\/leases\/\d+$/);
    await openTab(page, 'lease-tab-documents');
    await expect(page.getByTestId('contract-create-open')).toHaveCount(0);
  });
});
