import { expect, test } from '@playwright/test';

import { callApiJson } from '../e2e/support/api';
import { USERS, login } from '../e2e/support/login';
import { archiveScenarioProperty, createScenarioProperty } from '../e2e/support/scenario-data';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

const PHONE = { width: 390, height: 844 };

/**
 * Screenshots of re-letting (requirement 180): the listing dialog, the listing with viewings and applicants, the
 * public listing page and the applicant's page (on a phone). Each language uses a unit of its own.
 */
forEachLanguage((language) => {
  test('reletting', async ({ page, browser }) => {
    await login(page, USERS.managerA, '/');
    const property = await createScenarioProperty(
      page,
      language === 'de' ? 'Wohnanlage Ulmenhof' : 'Elm Court',
      [{ name: 'WE 04', areaSqm: 68 }],
    );
    const unit = property.units[0];
    await page.goto(`/units/${unit.id}`);
    const dialog = await openDialog(page, page.getByTestId('unit-prepare-listing'));
    const de = language === 'de';
    await page
      .getByTestId('listing-title')
      .fill(de ? 'Helle 2-Zimmer-Wohnung mit Balkon' : 'Bright 2-room flat with balcony');
    await page.getByTestId('listing-base-rent').fill('780');
    await page.getByTestId('listing-deposit').fill('2340');
    await page
      .getByTestId('listing-description')
      .fill(
        de
          ? 'Ruhige Lage im Hinterhaus, Parkett, Tageslichtbad.'
          : 'Quiet location, parquet floors, bathroom with window.',
      );
    await page
      .getByTestId('listing-features')
      .fill(de ? 'Balkon\nEinbauküche\nKeller' : 'Balcony\nFitted kitchen\nCellar');
    await page.getByTestId('listing-energy-value').fill('112.4');
    await page.getByTestId('listing-energy-source').fill(de ? 'Fernwärme' : 'District heating');
    await page.getByTestId('listing-energy-year').fill('1965');
    await shoot(page, language, 'reletting', 'dialog', { area: dialog });
    await page.getByTestId('listing-save').click();
    await expect(page.getByTestId('listing-page-title')).toBeVisible();
    await page.getByTestId('listing-edit').click();
    await page.getByTestId('listing-energy-kind').click();
    await page.getByRole('option').nth(2).click();
    await page.getByTestId('listing-energy-class').click();
    await page.getByRole('option', { name: 'D', exact: true }).click();
    await page.getByTestId('listing-save').click();
    await page.getByTestId('listing-publish').click();
    await expect(page.getByTestId('listing-status')).toHaveText(/Online/);
    const listingId = Number(page.url().split('/').pop());
    const { link } = await callApiJson<{ link: string }>(
      page,
      'GET',
      `/api/v1/listings/${listingId}/link`,
    );

    // Two applicants from the public page.
    const visitor = await browser.newContext({ locale: de ? 'de-DE' : 'en-GB', viewport: PHONE });
    await visitor.addInitScript((value) => localStorage.setItem('ot.language', value), language);
    const publicPage = await visitor.newPage();
    for (const [first, last] of [
      ['Mia', 'Muster'],
      ['Paul', 'Berger'],
    ]) {
      await publicPage.goto(new URL(link).pathname);
      await publicPage.getByTestId('public-first-name').fill(first);
      await publicPage.getByTestId('public-last-name').fill(last);
      await publicPage
        .getByTestId('public-email')
        .fill(`${first.toLowerCase()}.${listingId}@example.org`);
      await publicPage
        .getByTestId('public-preferred-time')
        .fill(de ? 'werktags ab 17 Uhr' : 'weekdays after 5 pm');
      await publicPage.getByTestId('public-consent').locator('input').check();
      if (first === 'Paul') {
        await publicPage.evaluate(() => globalThis.scrollTo({ top: 0 }));
        await settle(publicPage);
        await shoot(publicPage, language, 'reletting', 'public');
      }
      await publicPage.getByTestId('public-apply').click();
      await expect(publicPage.getByTestId('public-apply-sent')).toBeVisible();
    }

    // A group viewing, both invited; Mia books it.
    await page.reload();
    await page.getByTestId('listing-offer-viewing').click();
    const day = new Date(Date.now() + 3 * 86_400_000);
    await page.getByTestId('viewing-day').fill(day.toLocaleDateString(de ? 'de-DE' : 'en-GB'));
    await page.getByTestId('viewing-capacity').fill('6');
    await page.getByTestId('viewing-save').click();
    const applicants = await callApiJson<{ id: number }[]>(
      page,
      'GET',
      `/api/v1/listings/${listingId}/applicants`,
    );
    await callApiJson(page, 'POST', `/api/v1/listings/${listingId}/invitations`, {
      applicantIds: applicants.map((a) => a.id),
    });
    const personal = await callApiJson<{ link: string }>(
      page,
      'GET',
      `/api/v1/applicants/${applicants[0].id}/link`,
    );
    await publicPage.goto(new URL(personal.link).pathname);
    await publicPage.getByTestId('public-viewings').getByRole('button').first().click();
    await expect(publicPage.getByTestId('public-application-message')).toBeVisible();
    await publicPage.reload();
    await expect(publicPage.getByTestId('public-viewings')).toBeVisible();
    await settle(publicPage);
    await shoot(publicPage, language, 'reletting', 'application');

    await page.reload();
    await expect(page.getByTestId('applicants')).toContainText('Berger');
    await shoot(page, language, 'reletting', 'listing');
    await visitor.close();
    await archiveScenarioProperty(page, property.id);
  });
});
