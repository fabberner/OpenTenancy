import { Page, Route, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { demoPhoto } from './support/photos';
import { archiveScenarioProperty, createScenarioProperty } from './support/scenario-data';

/**
 * Requirement 179: a walk-through on the phone – results and a photo while offline stay on the device and are sent
 * after the reconnect; completing turns the defect into a ticket and stores the protocol.
 */
test.describe('site inspections', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a walk-through works offline and is completed with a ticket @mobile', async ({
    page,
    context,
  }) => {
    await login(page, USERS.managerA, '/');
    const property = await createScenarioProperty(page, uniqueName('Begehung'), [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    await page.goto(`/properties/${property.id}?tab=inspections`);
    await byTestId(page, 'site-inspection-new').click();
    await expect(byTestId(page, 'site-inspection-template')).toContainText(/\d+/);
    await byTestId(page, 'site-inspection-start').click();
    await expect(byTestId(page, 'site-inspection-title')).toHaveText(property.name);
    await expect(byTestId(page, 'site-inspection-synced')).toBeVisible();

    // Phone layout: one section at a time, buttons at least 48 px high.
    const first = byTestId(page, 'site-inspection-item').first();
    for (const result of ['OK', 'DEFECT', 'NOT_CHECKED']) {
      const box = await first.getByTestId(`site-inspection-result-${result}`).boundingBox();
      expect(box!.height).toBeGreaterThanOrEqual(48);
    }
    const sections = await byTestId(page, 'site-inspection-section').count();
    expect(sections).toBe(1);

    // Without network: a defect with note and photo, and a second result.
    await context.setOffline(true);
    await first.getByTestId('site-inspection-result-DEFECT').click();
    await first.getByTestId('site-inspection-note').fill('Handlauf lose');
    await first
      .getByTestId('site-inspection-photo-input')
      .setInputFiles(await demoPhoto(page, 'handlauf.jpg', 'damage'));
    await byTestId(page, 'site-inspection-item')
      .nth(1)
      .getByTestId('site-inspection-result-OK')
      .click();
    await expect(byTestId(page, 'site-inspection-offline')).toContainText(/1/);
    await expect(byTestId(page, 'site-inspection-progress')).toContainText('2');

    // Back online: everything is sent.
    await context.setOffline(false);
    await expect(byTestId(page, 'site-inspection-synced')).toBeVisible({ timeout: 15_000 });

    // The server has the entries: reloading shows them (from the device), and the list shows the progress.
    await page.reload();
    await expect(
      byTestId(page, 'site-inspection-item').first().getByTestId('site-inspection-result-DEFECT'),
    ).toHaveAttribute('aria-pressed', 'true');

    // To the last section and complete with a ticket.
    await byTestId(page, 'site-inspection-section-select').click();
    await page.getByRole('option').last().click();
    await byTestId(page, 'site-inspection-complete').click();
    await expect(byTestId(page, 'site-inspection-defects')).toContainText('Handlauf lose');
    await byTestId(page, 'site-inspection-participants').fill('Frau Kurz');
    await byTestId(page, 'site-inspection-complete-confirm').click();

    await expect(page).toHaveURL(new RegExp(`/properties/${property.id}\\?tab=inspections`));
    await expect(byTestId(page, 'site-inspections')).toContainText(/Completed|Abgeschlossen/);
    await expect(page.getByTestId(/^site-inspection-protocol-/)).toBeVisible();

    await page.goto('/tickets');
    await expect(page.getByText(property.name).first()).toBeVisible();
    await archiveScenarioProperty(page, property.id);
  });

  // Requirement 223 (gap L35): after the app was closed, the installation opens without network at "/"; "No
  // connection" lists the walk-throughs kept on this device. The installed web app gets index.html and the scripts from
  // its service worker; here the development server serves them, and the installation itself does not answer.
  test('a walk-through kept on this device opens from "No connection"', async ({ page }) => {
    await login(page, USERS.managerA, '/');
    const property = await createScenarioProperty(page, uniqueName('Begehung offline'), [
      { name: 'WE 01', areaSqm: 60 },
    ]);
    await page.goto(`/properties/${property.id}?tab=inspections`);
    await byTestId(page, 'site-inspection-new').click();
    await byTestId(page, 'site-inspection-start').click();
    await expect(byTestId(page, 'site-inspection-synced')).toBeVisible();
    const walkThrough = page.url();

    const unreachable = (route: Route) => route.abort('internetdisconnected');
    await page.route('**/config.json', unreachable);
    await page.route('**/api/**', unreachable);
    await page.route(/:8180\//, unreachable);
    await page.goto('/');
    const list = byTestId(page, 'offline-site-inspections');
    await expect(list).toContainText(/No connection|Keine Verbindung/);
    await list.getByTestId('offline-site-inspection').filter({ hasText: property.name }).click();
    await expect(page).toHaveURL(walkThrough);
    await expect(byTestId(page, 'site-inspection-title')).toHaveText(property.name);
    const first = byTestId(page, 'site-inspection-item').first();
    await first.getByTestId('site-inspection-result-OK').click();
    const offline = byTestId(page, 'site-inspection-offline');
    await expect(offline).toBeVisible({ timeout: 15_000 });

    // The connection is back: "Try again" starts the application, which sends the entry.
    await page.unrouteAll();
    await offline.getByRole('button').click();
    await expect(byTestId(page, 'site-inspection-synced')).toBeVisible({ timeout: 30_000 });
    await expect(
      byTestId(page, 'site-inspection-item').first().getByTestId('site-inspection-result-OK'),
    ).toHaveAttribute('aria-pressed', 'true');
    await archiveScenarioProperty(page, property.id);
  });
});
