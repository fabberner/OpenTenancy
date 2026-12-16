import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of the service contracts (requirement 174): the list and a contract with its price history. */
forEachLanguage((language) => {
  test('service-contracts', async ({ page }) => {
    await login(page, USERS.adminA, '/service-contracts');
    await expect(page.getByTestId('contracts')).toContainText('Hausmeisterdienst');
    await settle(page);
    await shoot(page, language, 'service-contracts', 'list');

    await page.getByRole('link', { name: 'Hausmeisterdienst' }).click();
    await expect(page.getByTestId('contract-amounts')).toContainText('395');
    await settle(page);
    await shoot(page, language, 'service-contracts', 'contract');
  });
});
