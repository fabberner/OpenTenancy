import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Requirement 096: the check of an import (nothing is imported). */
forEachLanguage((language) => {
  test('property-import', async ({ page }) => {
    const de = language === 'de';
    const csv = [
      de
        ? 'Objekt;Straße;Hausnummer;PLZ;Ort;Gebäude;Wohnung;Art;Wohnfläche;Zimmer'
        : 'Property;Street;House number;Postal code;City;Building;Unit;Type;Area;Rooms',
      `Buchenhof;${de ? 'Buchenweg' : 'Beech road'};4;79100;Freiburg;${de ? 'Haus 1' : 'House 1'};WE 01;${de ? 'Wohnung' : 'Apartment'};68${de ? ',5' : '.5'};3`,
      `Buchenhof;${de ? 'Buchenweg' : 'Beech road'};4;79100;Freiburg;${de ? 'Haus 1' : 'House 1'};WE 02;${de ? 'Wohnung' : 'Apartment'};54;2`,
      `Buchenhof;${de ? 'Buchenweg' : 'Beech road'};4;79100;Freiburg;${de ? 'Haus 1' : 'House 1'};TG 01;${de ? 'Stellplatz' : 'Parking space'};;`,
      `Wohnanlage Lindenhof;;;;;Haus A;WE 01;${de ? 'Wohnung' : 'Apartment'};72,5;3`,
      `Buchenhof;${de ? 'Buchenweg' : 'Beech road'};4;79100;Freiburg;${de ? 'Haus 1' : 'House 1'};WE 03;${de ? 'Wohnung' : 'Apartment'};;2`,
    ].join('\n');
    await login(page, USERS.managerA, '/properties');
    await settle(page);
    const dialog = await openDialog(page, page.getByTestId('property-import'));
    await page.getByTestId('property-import-file').setInputFiles({
      name: de ? 'liegenschaften.csv' : 'properties.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(csv, 'utf-8'),
    });
    await page.getByTestId('property-import-check').click();
    await expect(page.getByTestId('property-import-summary')).toBeVisible();
    await page.setViewportSize({ width: 1280, height: 1000 });
    await shoot(page, language, 'properties', 'import', { area: dialog });
    await page.setViewportSize({ width: 1280, height: 800 });
    await escape(page);
  });
});
