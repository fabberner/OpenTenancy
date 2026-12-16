import { Route, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { demoPhoto } from '../e2e/support/photos';
import { archiveScenarioProperty, createScenarioProperty } from '../e2e/support/scenario-data';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

const PHONE = { width: 390, height: 844 };

/**
 * Screenshots of the site inspection (requirement 179) on a phone: a section with a defect and its photo, the
 * offline banner, the completion dialog and the checklists in the settings. Each language walks through a property
 * of its own, because a property has one running walk-through at a time.
 */
forEachLanguage((language) => {
  test('site-inspection', async ({ page, context }) => {
    await login(page, USERS.adminA, '/settings/checklists');
    await expect(page.getByTestId('checklists')).toContainText(/37/);
    await settle(page);
    await shoot(page, language, 'site-inspection', 'checklists');

    const property = await createScenarioProperty(
      page,
      language === 'de' ? 'Wohnanlage Birkenhof' : 'Birch Court',
      [
        { name: 'WE 01', areaSqm: 62 },
        { name: 'WE 02', areaSqm: 75 },
      ],
    );
    await page.goto(`/properties/${property.id}?tab=inspections`);
    await openDialog(page, page.getByTestId('site-inspection-new'));
    await expect(page.getByTestId('site-inspection-template')).toContainText(/37/);
    await page.getByTestId('site-inspection-start').click();
    await expect(page.getByTestId('site-inspection-synced')).toBeVisible();

    await page.setViewportSize(PHONE);
    const items = page.getByTestId('site-inspection-item');
    await items.nth(0).getByTestId('site-inspection-result-DEFECT').click();
    await items
      .nth(0)
      .getByTestId('site-inspection-note')
      .fill(language === 'de' ? 'Handlauf im 2. OG lose' : 'Handrail loose on the 2nd floor');
    await items
      .nth(0)
      .getByTestId('site-inspection-photo-input')
      .setInputFiles(await demoPhoto(page, 'handlauf.jpg', 'damage', 25));
    await items.nth(1).getByTestId('site-inspection-result-OK').click();
    await items.nth(2).getByTestId('site-inspection-result-OK').click();
    await expect(page.getByTestId('site-inspection-synced')).toBeVisible({ timeout: 15_000 });
    // The first point with its photo, details closed, from the top of the page.
    await items.nth(0).getByTestId('site-inspection-details').click();
    await page
      .getByTestId('site-inspection-title')
      .evaluate((e) => e.scrollIntoView({ block: 'end' }));
    await shoot(page, language, 'site-inspection', 'walk');

    // In the cellar: no network.
    await page.getByTestId('site-inspection-section-select').click();
    await page.getByRole('option', { name: /Keller|Cellar/ }).click();
    await context.setOffline(true);
    await items.nth(0).getByTestId('site-inspection-result-DEFECT').click();
    await items
      .nth(0)
      .getByTestId('site-inspection-note')
      .fill(language === 'de' ? 'Feuchte Wand im Kellerflur' : 'Damp wall in the cellar corridor');
    await items
      .nth(0)
      .getByTestId('site-inspection-photo-input')
      .setInputFiles(await demoPhoto(page, 'keller.jpg', 'damage', 200));
    await items.nth(1).getByTestId('site-inspection-result-OK').click();
    await expect(page.getByTestId('site-inspection-offline')).toContainText(/1/);
    await items.nth(0).getByTestId('site-inspection-details').click();
    await page
      .getByTestId('site-inspection-title')
      .evaluate((e) => e.scrollIntoView({ block: 'end' }));
    await shoot(page, language, 'site-inspection', 'offline');

    // The app closed and opened again without network (requirement 223): "No connection" lists the walk-throughs
    // kept on this device. The development server stands in for the service worker; the installation does not answer.
    const walkThrough = page.url();
    const unreachable = (route: Route) => route.abort('internetdisconnected');
    await page.route('**/config.json', unreachable);
    await page.route('**/api/**', unreachable);
    await page.route(/:8180\//, unreachable);
    await context.setOffline(false);
    await page.setViewportSize({ width: 1280, height: 900 });
    await page.goto('/');
    await expect(page.getByTestId('offline-site-inspection-photos')).toContainText(/1/);
    await shoot(page, language, 'site-inspection', 'offline-list', { mobile: true });
    await page.unrouteAll();
    await page.goto(walkThrough);
    await expect(page.getByTestId('site-inspection-synced')).toBeVisible({ timeout: 15_000 });

    await page.setViewportSize({ width: 1280, height: 900 });
    await page.getByTestId('site-inspection-section-select').click();
    await page.getByRole('option').last().click();
    const dialog = await openDialog(page, page.getByTestId('site-inspection-complete'));
    await page
      .getByTestId('site-inspection-participants')
      .fill(language === 'de' ? 'Frau Kurz (Hausmeisterin)' : 'Ms Kurz (caretaker)');
    await page
      .getByTestId('site-inspection-weather')
      .fill(language === 'de' ? 'bewölkt, 8 °C' : 'cloudy, 8 °C');
    await expect(page.getByTestId('site-inspection-defects')).toContainText(/Handlauf|Handrail/);
    await shoot(page, language, 'site-inspection', 'complete', { area: dialog });
    await page.getByTestId('site-inspection-complete-confirm').click();
    await expect(page.getByTestId('site-inspections')).toBeVisible();
    await archiveScenarioProperty(page, property.id);
  });
});
