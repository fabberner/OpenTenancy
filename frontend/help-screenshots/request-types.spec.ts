import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** Screenshots of co-residents, the portal request form (requirement 061) and the sublease review (requirement 220). */
forEachLanguage((language) => {
  test('request-types', async ({ page }) => {
    await login(page, USERS.managerA, '/leases');
    await page.getByTestId('lease-search').fill('Schulz');
    await page.getByRole('row', { name: /Schulz, Jonas; Schulz, Mia/ }).click();
    await openTab(page, 'lease-tab-parties');
    const section = page.getByTestId('occupant-section');
    await section.getByTestId('occupant-add').click();
    await section.getByTestId('occupant-first-name').fill('Emil');
    await section
      .getByTestId('occupant-last-name')
      .fill(language === 'de' ? 'Schulz' : 'Schulz ' + 'Jr.');
    await section.getByTestId('occupant-relationship').click();
    await page.getByRole('option').nth(2).click();
    await section.getByTestId('occupant-save').click();
    await expect(
      section.locator('[data-testid^="occupant-"]').filter({ hasText: 'Emil' }),
    ).toBeVisible();
    await shoot(page, language, 'leases', 'occupants', { area: section });
  });

  test('request-types-portal', async ({ page }) => {
    await login(page, USERS.tenantA, '/portal/requests/new');
    await page.getByTestId('portal-request-type-CO_RESIDENT').locator('input').check();
    await page.getByTestId('request-co-first-name').fill('Lea');
    await page.getByTestId('request-co-last-name').fill('Berg');
    await page.getByTestId('request-co-relationship').click();
    await page.getByRole('option').nth(1).click();
    await expect(page.getByTestId('request-co-permission-hint')).toBeVisible();
    await shoot(page, language, 'portal-tenant', 'request-new', { mobile: true });
  });

  test('request-types-sublease', async ({ page }) => {
    // The open sublease request of Jonas Schulz from the demo data (requirement 225); a lease has one open sublease
    // request at a time (decision 172), so the tenant cannot ask a second time.
    await login(page, USERS.managerA, '/requests?status=OPEN&type=SUBLEASE');
    await page.getByTestId('requests').getByRole('link').first().click();
    await expect(page.getByTestId('review-rent')).toBeVisible();
    await expect(page.getByTestId('review-permissions')).toBeVisible();
    await page
      .getByTestId('request-surcharge-note')
      .fill(
        language === 'de'
          ? 'Untermietzuschlag von 50,00 € monatlich ab dem 01.09.2027 (§ 553 Abs. 2 BGB)'
          : 'Subletting surcharge of 50.00 € a month from 01/09/2027 (§ 553 (2) BGB)',
      );
    await settle(page);
    await shoot(page, language, 'requests', 'sublease', {
      area: page.getByTestId('request-content'),
    });
  });
});
