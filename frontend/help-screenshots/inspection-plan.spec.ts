import { Page, expect, test } from '@playwright/test';

import { callApiJson } from '../e2e/support/api';
import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, openDialog, settle, shoot, shootPdf } from './support/shoot';

/**
 * Screenshots of the inspection plan (requirement 175): the plan, the dialog with the catalogue and the printed plan
 * of Wohnanlage Lindenhof (requirement 224).
 */
forEachLanguage((language) => {
  test('inspection-plan', async ({ page }) => {
    await login(page, USERS.adminA, '/inspections');
    await expect(page.getByTestId('inspections')).toContainText('Rauchwarnmelder');
    await settle(page);
    await shoot(page, language, 'inspection-plan', 'list');

    const dialog = await openDialog(page, page.getByTestId('inspection-create'));
    await page.getByTestId('inspection-catalogue').click();
    await page.getByTestId('inspection-catalogue-SMOKE_ALARMS').click();
    await page.getByTestId('inspection-property').click();
    await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click();
    await shoot(page, language, 'inspection-plan', 'dialog', { area: dialog });

    const properties = await callApiJson<{ items: { id: number; name: string }[] }>(
      page,
      'GET',
      '/api/v1/properties?size=100',
    );
    const lindenhof = properties.items.find((property) => property.name === 'Wohnanlage Lindenhof');
    expect(lindenhof).toBeDefined();
    const pdf = await download(
      page,
      `/api/v1/properties/${lindenhof!.id}/inspection-plan.pdf?language=${language}`,
    );
    await shootPdf(page, language, 'inspection-plan', 'pdf', pdf);
  });
});

/** A file of the API with the access token of the logged-in page (see callApi). */
async function download(page: Page, path: string): Promise<Buffer> {
  const base64 = await page.evaluate(async (url) => {
    let token: string | undefined;
    for (let i = 0; i < sessionStorage.length; i++) {
      const value = sessionStorage.getItem(sessionStorage.key(i) ?? '') ?? '';
      const match = /"access_token":"([^"]+)"/.exec(value);
      if (match) {
        token = match[1];
      }
    }
    const response = await fetch(url, { headers: { Authorization: `Bearer ${token}` } });
    if (!response.ok) {
      throw new Error(`GET ${url}: ${response.status}`);
    }
    const bytes = new Uint8Array(await response.arrayBuffer());
    let binary = '';
    for (const byte of bytes) {
      binary += String.fromCharCode(byte);
    }
    return btoa(binary);
  }, path);
  return Buffer.from(base64, 'base64');
}
