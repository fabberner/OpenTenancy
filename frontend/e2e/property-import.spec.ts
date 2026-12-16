import { Page, expect, test } from '@playwright/test';

import { callApi, callApiJson } from './support/api';
import { USERS, login } from './support/login';

/**
 * Requirement 096: a CSV with two new properties, a row of the existing "Wohnanlage Lindenhof" unit WE 01 (skipped)
 * and an invalid row; the template downloads. The new properties are deleted again.
 */
test.describe('property import', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('a manager imports properties from CSV; existing and invalid rows are shown', async ({
    page,
  }) => {
    const stamp = Date.now();
    const csv = [
      'Objekt;Straße;Hausnummer;PLZ;Ort;Gebäude;Wohnung;Art;Wohnfläche;Zimmer',
      `E2E Import A ${stamp};Ahornstraße;1;10115;Berlin;Haus 1;WE 01;Wohnung;70;3`,
      `E2E Import A ${stamp};Ahornstraße;1;10115;Berlin;Haus 1;TG 01;Stellplatz;;`,
      `E2E Import B ${stamp};Birkenweg;2;04109;Leipzig;;Laden;Gewerbe;95;`,
      'Wohnanlage Lindenhof;;;;;Haus A;WE 01;Wohnung;72;2',
      `E2E Import C ${stamp};Weg;3;123;Berlin;;WE 01;Wohnung;;2,3`,
    ].join('\n');
    await login(page, USERS.managerA, '/properties');

    await byTestId(page, 'property-import').click();
    const download = page.waitForEvent('download');
    await byTestId(page, 'property-import-template-xlsx').click();
    expect((await download).suggestedFilename()).toMatch(/template|Vorlage/);

    await byTestId(page, 'property-import-file').setInputFiles({
      name: 'objekte.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(csv, 'utf-8'),
    });
    await expect(byTestId(page, 'property-import-map-PROPERTY_NAME')).toContainText('Objekt');
    await expect(byTestId(page, 'property-import-map-AREA')).toContainText('Wohnfläche');
    await byTestId(page, 'property-import-check').click();

    await expect(byTestId(page, 'property-import-summary')).toContainText(
      'New – properties: 2, buildings: 2, units: 3. Existing (skipped): 1. Invalid: 1.',
    );
    await expect(byTestId(page, 'property-import-row-5')).toContainText('Exists');
    await expect(byTestId(page, 'property-import-row-6')).toContainText('Area');
    const invalid = page.waitForEvent('download');
    await byTestId(page, 'property-import-download-invalid').click();
    expect((await invalid).suggestedFilename()).toBe('properties-invalid.csv');

    try {
      await byTestId(page, 'property-import-run').click();
      await expect(byTestId(page, 'property-import-result')).toContainText(
        'Created – properties: 2, buildings: 2, units: 3.',
      );
      await byTestId(page, 'property-import-close').click();
      await byTestId(page, 'property-search').fill(`E2E Import A ${stamp}`);
      await expect(byTestId(page, 'property-grid')).toContainText('Ahornstraße');
    } finally {
      await removeImported(page, stamp);
    }
  });

  /** Deletes the imported units and properties through the API. */
  async function removeImported(page: Page, stamp: number) {
    const found = await callApiJson<{ items: { id: number; version: number }[] }>(
      page,
      'GET',
      `/api/v1/properties?q=${encodeURIComponent(`E2E Import`)}&includeArchived=true&size=100`,
    );
    for (const property of found.items) {
      const detail = await callApiJson<{ name: string; version: number }>(
        page,
        'GET',
        `/api/v1/properties/${property.id}`,
      );
      if (!detail.name.endsWith(String(stamp))) {
        continue;
      }
      const units = await callApiJson<{ id: number; version: number }[]>(
        page,
        'GET',
        `/api/v1/properties/${property.id}/units`,
      );
      for (const unit of units) {
        await callApi(
          page,
          'DELETE',
          `/api/v1/properties/${property.id}/units/${unit.id}?version=${unit.version}`,
        );
      }
      expect(
        await callApi(
          page,
          'DELETE',
          `/api/v1/properties/${property.id}?version=${detail.version}`,
        ),
      ).toBe(204);
    }
  }
});
