import { Locator, Page, expect, test } from '@playwright/test';

import { keepLanguageInBrowser } from './support/language';
import { USERS, login } from './support/login';
import { moreAction, rowAction } from './support/more';

/** Requirement 001: properties and buildings, against the backend with demo data. */
test.describe('properties', { tag: '@core' }, () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function fillAddress(
    page: Page,
    street: string,
    number: string,
    zip: string,
    city: string,
  ) {
    await byTestId(page, 'address-street').fill(street);
    await byTestId(page, 'address-house-number').fill(number);
    await byTestId(page, 'address-zip-code').fill(zip);
    await byTestId(page, 'address-city').fill(city);
  }

  test('lists and searches the demo properties of the own organization', async ({ page }) => {
    await login(page, USERS.adminA, '/properties');
    await page.getByTestId('property-view-list').click();

    await expect(byTestId(page, 'property-table')).toContainText('Wohnanlage Lindenhof');
    await expect(byTestId(page, 'property-table')).not.toContainText('Einfamilienhaus Birkenweg');

    await byTestId(page, 'property-search').fill('Leipzig');
    await expect(byTestId(page, 'property-table')).toContainText('Altbau Gartenstraße');
    await expect(byTestId(page, 'property-table')).not.toContainText('Wohnanlage Lindenhof');
  });

  test('a long country name stays on one line with its flag on a phone (requirements 121, 221)', async ({
    page,
  }) => {
    await keepLanguageInBrowser(page);
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('language-menu').click();
    await page.getByTestId('language-de').click();
    await page.setViewportSize({ width: 390, height: 844 });

    await byTestId(page, 'property-create').click();
    await byTestId(page, 'address-country').click();
    await page.getByRole('option', { name: 'Vereinigtes Königreich' }).click();

    const value = byTestId(page, 'address-country').locator('.ot-flag-value');
    await expect(value.locator('ot-flag img')).toBeVisible();
    const name = value.locator('.ot-flag-name');
    await expect(name).toHaveText('Vereinigtes Königreich');
    const flag = await value.locator('ot-flag').boundingBox();
    const text = await name.boundingBox();
    // One line: flag and name side by side, the name cut with "…".
    expect(
      Math.abs(
        (flag?.y ?? 0) + (flag?.height ?? 0) / 2 - ((text?.y ?? 0) + (text?.height ?? 0) / 2),
      ),
    ).toBeLessThan(6);
    expect(text?.height ?? 0).toBeLessThan(30);
    expect(await name.evaluate((e) => e.scrollWidth > e.clientWidth)).toBe(true);
    await expect(name).toHaveCSS('text-overflow', 'ellipsis');

    await name.hover();
    await expect(page.locator('.mat-mdc-tooltip')).toHaveText('Vereinigtes Königreich');
  });

  test('"Deutschland" stays on one line with its flag at the width of the dialog (requirement 121)', async ({
    page,
  }) => {
    await keepLanguageInBrowser(page);
    await login(page, USERS.managerA, '/properties');
    await page.getByTestId('language-menu').click();
    await page.getByTestId('language-de').click();

    await byTestId(page, 'property-create').click();
    const country = byTestId(page, 'address-country');
    await expect(country.locator('.ot-flag-value .ot-flag-name')).toHaveText('Deutschland');
    await expect(country.locator('ot-flag img')).toBeVisible();
    // The trigger of the country is as high as the trigger of a one-line field of the same dialog.
    // Layout heights: the bounding box is scaled while the dialog opens.
    const height = (field: Locator) =>
      field.locator('.mat-mdc-select-trigger').evaluate((e) => (e as HTMLElement).offsetHeight);
    const oneLine = await height(byTestId(page, 'property-responsible'));
    expect(oneLine).toBeGreaterThan(0);
    expect(Math.abs((await height(country)) - oneLine)).toBeLessThanOrEqual(2);

    // A long name stays on one line too, shortened with "…", the full name in the tooltip.
    await country.click();
    await page.getByRole('option', { name: 'Vereinigtes Königreich' }).click();
    const name = country.locator('.ot-flag-value .ot-flag-name');
    await expect(name).toHaveText('Vereinigtes Königreich');
    expect(Math.abs((await height(country)) - oneLine)).toBeLessThanOrEqual(2);
    await expect(name).toHaveCSS('text-overflow', 'ellipsis');
    expect(await name.evaluate((e) => e.scrollWidth > e.clientWidth)).toBe(true);
    await name.hover();
    await expect(page.locator('.mat-mdc-tooltip')).toHaveText('Vereinigtes Königreich');
  });

  test('manager creates, extends, archives, restores and deletes a property', async ({ page }) => {
    const name = `E2E Property ${Date.now()}`;
    await login(page, USERS.managerA, '/properties');

    // Create: the first building is created automatically and shown as part of the property.
    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(name);
    await fillAddress(page, 'Teststraße', '1', '123', 'Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'address-zip-code-error')).toContainText('5 digits');
    await byTestId(page, 'address-zip-code').fill('10115');
    await byTestId(page, 'property-save').click();

    await expect(byTestId(page, 'property-title')).toHaveText(name);
    await expect(byTestId(page, 'single-building')).toBeVisible();

    try {
      // Building data of the single building.
      await byTestId(page, 'building-edit-single').click();
      await byTestId(page, 'building-year').fill('1998');
      await byTestId(page, 'building-save').click();
      await expect(byTestId(page, 'building-year-value')).toHaveText('1998');

      // A second building: the buildings section appears; duplicate names are rejected.
      await byTestId(page, 'building-add').click();
      await byTestId(page, 'building-name').fill(name);
      await byTestId(page, 'building-save').click();
      await expect(byTestId(page, 'building-name-error')).toContainText('already exists');
      await byTestId(page, 'building-name').fill('Rear building');
      await byTestId(page, 'building-save').click();
      await expect(byTestId(page, 'building-table')).toContainText('Rear building');
      await expect(byTestId(page, 'single-building')).toHaveCount(0);

      // Archive: read-only and hidden from the list until restored.
      await (await moreAction(page, 'property-archive')).click();
      await expect(byTestId(page, 'archived-hint')).toBeVisible();
      await expect(byTestId(page, 'property-edit')).toHaveCount(0);
      await expect(byTestId(page, 'building-add')).toHaveCount(0);

      await byTestId(page, 'back-to-list').click();
      await byTestId(page, 'property-view-list').click();
      await byTestId(page, 'property-search').fill(name);
      await expect(byTestId(page, 'property-table')).toContainText('No properties found.');
      await byTestId(page, 'property-show-archived').click();
      await expect(byTestId(page, 'property-table')).toContainText(name);
      await page.getByRole('row', { name }).click();

      await (await moreAction(page, 'property-restore')).click();
      await expect(byTestId(page, 'property-edit')).toBeVisible();
    } finally {
      await (await moreAction(page, 'property-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/properties$/);
    }

    await byTestId(page, 'property-search').fill(name);
    await expect(byTestId(page, 'property-table')).toContainText('No properties found.');
  });

  test('manager records units; a property with units can only be archived', async ({ page }) => {
    const name = `E2E Units ${Date.now()}`;
    await login(page, USERS.managerA, '/properties');
    await byTestId(page, 'property-create').click();
    await byTestId(page, 'property-name').fill(name);
    await fillAddress(page, 'Teststraße', '2', '10115', 'Berlin');
    await byTestId(page, 'property-save').click();
    await expect(byTestId(page, 'property-title')).toHaveText(name);

    // Apartment: area is required, rooms in half steps, floor as free text.
    await byTestId(page, 'unit-add').click();
    await byTestId(page, 'unit-name').fill('WE 01');
    await byTestId(page, 'unit-floor').fill('Hochparterre');
    await byTestId(page, 'unit-save').click();
    await expect(byTestId(page, 'unit-area-error')).toContainText('required');
    await byTestId(page, 'unit-area').fill('72.5');
    await byTestId(page, 'unit-rooms').fill('2.5');
    await page.getByRole('checkbox', { name: 'Subsidized housing' }).check();
    await byTestId(page, 'unit-subsidy-until').fill('2031-12-31');
    await byTestId(page, 'unit-save').click();
    await expect(byTestId(page, 'unit-table')).toContainText('Hochparterre');
    await expect(byTestId(page, 'unit-table')).toContainText('Subsidized');

    // Parking space: only the basic fields.
    await byTestId(page, 'unit-add').click();
    await byTestId(page, 'unit-type').click();
    await byTestId(page, 'unit-type-PARKING_SPACE').click();
    await expect(byTestId(page, 'unit-living-details')).toHaveCount(0);
    await byTestId(page, 'unit-name').fill('TG 01');
    await byTestId(page, 'unit-save').click();
    await expect(byTestId(page, 'unit-table')).toContainText('Parking space');

    // A property with units cannot be deleted.
    await (await moreAction(page, 'property-delete')).click();
    await byTestId(page, 'confirm-ok').click();
    await expect(page.getByText('Archive it instead')).toBeVisible();

    // Clean up: delete the units, then the property.
    for (const unit of ['WE 01', 'TG 01']) {
      await rowAction(page, page.getByRole('row', { name: new RegExp(unit) }), 'Delete');
      await byTestId(page, 'confirm-ok').click();
      await expect(byTestId(page, 'unit-table')).not.toContainText(unit);
    }
    await (await moreAction(page, 'property-delete')).click();
    await byTestId(page, 'confirm-ok').click();
    await expect(page).toHaveURL(/\/properties$/);
  });

  test('read-only users see properties without actions', async ({ page }) => {
    await login(page, USERS.accountantA, '/properties');
    await page.getByTestId('property-view-list').click();

    await expect(byTestId(page, 'property-table')).toContainText('Wohnanlage Lindenhof');
    await expect(byTestId(page, 'property-create')).toHaveCount(0);

    await page.getByRole('row', { name: /Wohnanlage Lindenhof/ }).click();
    await expect(byTestId(page, 'building-table')).toContainText('Haus B');
    await expect(byTestId(page, 'unit-table')).toContainText('Laden 1');
    await expect(byTestId(page, 'unit-add')).toHaveCount(0);
    await expect(byTestId(page, 'property-edit')).toHaveCount(0);
    await expect(byTestId(page, 'building-add')).toHaveCount(0);
  });

  test('another organization sees only its own properties', async ({ page }) => {
    await login(page, USERS.adminB, '/properties');
    await page.getByTestId('property-view-list').click();

    await expect(byTestId(page, 'property-table')).toContainText('Einfamilienhaus Birkenweg');
    await expect(byTestId(page, 'property-table')).not.toContainText('Wohnanlage Lindenhof');
  });
});
