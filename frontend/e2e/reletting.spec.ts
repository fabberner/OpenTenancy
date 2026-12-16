import { Page, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { archiveScenarioProperty, createScenarioProperty } from './support/scenario-data';

/**
 * Requirement 180: prepare a listing, apply through the public page without login, offer a viewing, book it with the
 * personal link, select the applicant → draft lease.
 */
test.describe('re-letting', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('from the listing to the draft lease', async ({ page, browser }) => {
    await login(page, USERS.managerA, '/');
    const property = await createScenarioProperty(page, uniqueName('Wiedervermietung'), [
      { name: 'WE 01', areaSqm: 62 },
    ]);
    const unit = property.units[0];

    // Prepare the listing on the unit.
    await page.goto(`/units/${unit.id}`);
    await byTestId(page, 'unit-prepare-listing').click();
    await byTestId(page, 'listing-title').fill('Helle Wohnung mit Balkon');
    await byTestId(page, 'listing-base-rent').fill('780');
    await byTestId(page, 'listing-deposit').fill('2340');
    await expect(byTestId(page, 'listing-energy-warning')).toBeVisible();
    await byTestId(page, 'listing-save').click();
    await expect(byTestId(page, 'listing-page-title')).toHaveText('Helle Wohnung mit Balkon');
    await expect(byTestId(page, 'listing-page-energy-warning')).toBeVisible();

    // Publish and open the public page without login.
    await byTestId(page, 'listing-publish').click();
    await expect(byTestId(page, 'listing-status')).toHaveText(/Online/);
    const listingId = Number(page.url().split('/').pop());
    const { link } = await callApiJson<{ link: string }>(
      page,
      'GET',
      `/api/v1/listings/${listingId}/link`,
    );
    const visitor = await browser.newContext();
    const applicantPage = await visitor.newPage();
    await applicantPage.goto(new URL(link).pathname);
    await expect(byTestId(applicantPage, 'public-listing-title')).toHaveText(
      'Helle Wohnung mit Balkon',
    );
    await byTestId(applicantPage, 'public-first-name').fill('Mia');
    await byTestId(applicantPage, 'public-last-name').fill('Muster');
    await byTestId(applicantPage, 'public-email').fill(
      `${uniqueName('mia')}@example.org`.toLowerCase(),
    );
    await expect(byTestId(applicantPage, 'public-apply')).toBeDisabled();
    await byTestId(applicantPage, 'public-consent').locator('input').check();
    await byTestId(applicantPage, 'public-apply').click();
    await expect(byTestId(applicantPage, 'public-apply-sent')).toBeVisible();

    // Staff offer a viewing and invite the applicant.
    await page.reload();
    const applicant = page.getByTestId('applicants').getByRole('row', { name: /Muster, Mia/ });
    await expect(applicant).toBeVisible();
    await byTestId(page, 'listing-offer-viewing').click();
    const tomorrow = new Date(Date.now() + 2 * 86_400_000);
    await byTestId(page, 'viewing-day').fill(tomorrow.toLocaleDateString('en-GB'));
    await byTestId(page, 'viewing-capacity').fill('5');
    await byTestId(page, 'viewing-save').click();
    await expect(byTestId(page, 'listing-viewings')).toContainText('0 of 5');
    await applicant.locator('mat-checkbox input').check();
    await expect(byTestId(page, 'applicants-invite')).toBeEnabled();
    await byTestId(page, 'applicants-invite').click();
    await expect(page.locator('mat-snack-bar-container')).toContainText(/Invited|Eingeladen/);
    await expect(applicant).toContainText(/Invited|eingeladen/);

    // The applicant books the viewing with the personal link.
    const applicants = await callApiJson<{ id: number }[]>(
      page,
      'GET',
      `/api/v1/listings/${listingId}/applicants`,
    );
    const personal = await callApiJson<{ link: string }>(
      page,
      'GET',
      `/api/v1/applicants/${applicants[0].id}/link`,
    );
    await applicantPage.goto(new URL(personal.link).pathname);
    await expect(byTestId(applicantPage, 'public-viewings')).toBeVisible();
    await byTestId(applicantPage, 'public-viewings').getByRole('button').first().click();
    await expect(byTestId(applicantPage, 'public-application-message')).toBeVisible();
    await page.reload();
    await expect(byTestId(page, 'listing-viewings')).toContainText('1 of 5');

    // Select the applicant: draft lease with the listing's amounts.
    await page
      .getByTestId('applicants')
      .getByRole('row', { name: /Muster, Mia/ })
      .getByRole('button', { name: /More actions|Weitere/ })
      .click();
    await page.getByRole('menuitem', { name: /^Select$|Auswählen/ }).click();
    await byTestId(page, 'select-confirm').click();
    await expect(byTestId(page, 'listing-let')).toBeVisible();
    await page.getByTestId('listing-let').getByRole('link').click();
    await expect(page).toHaveURL(/\/leases\/\d+/);
    await expect(page.getByText('Muster').first()).toBeVisible();

    await visitor.close();
    await archiveScenarioProperty(page, property.id);
  });
});
