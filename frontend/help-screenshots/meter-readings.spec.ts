import { Page, expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { openTab } from '../e2e/support/tabs';
import { forEachLanguage, settle, shoot } from './support/shoot';

/** A 1×1 PNG standing in for the photo of a meter. */
const PHOTO = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
  'base64',
);

/** Well above the usual consumption: 0.6 m³ a day since the last reading of 31/12/2025 (demo data). */
function highValue(last: number): string {
  const days = Math.round((Date.now() - Date.UTC(2025, 11, 31)) / 86_400_000);
  return (last + 0.6 * days).toFixed(3);
}

async function report(page: Page, language: string): Promise<void> {
  // The first meter of WE 01 is the cold water meter.
  const card = page.locator('mat-card').first();
  const subtitle = (await card.locator('mat-card-subtitle').textContent()) ?? '';
  const lastText = /(\d[\d.,]*)\s*m³/.exec(subtitle)?.[1] ?? '0';
  const last = Number(
    language === 'de' ? lastText.replace(/\./g, '').replace(',', '.') : lastText.replace(/,/g, ''),
  );
  const value = card.locator('input[inputmode="decimal"]');
  const high = highValue(last);
  await value.fill(language === 'de' ? high.replace('.', ',') : high);
  await value.blur();
  await expect(card.locator('ot-notice')).toBeVisible();
  await card.locator('input[type="file"]').setInputFiles({
    name: 'kaltwasser.png',
    mimeType: 'image/png',
    buffer: PHOTO,
  });
}

/** Screenshots of meter readings by tenants and reading requests (requirement 060). */
forEachLanguage((language) => {
  test('meter-readings', async ({ page, browser, baseURL }) => {
    const tenant = await (
      await browser.newContext({
        storageState: {
          cookies: [],
          origins: [{ origin: baseURL!, localStorage: [{ name: 'ot.tour', value: 'off' }] }],
        },
        locale: language === 'de' ? 'de-DE' : 'en-GB',
      })
    ).newPage();
    await tenant.addInitScript((lang) => localStorage.setItem('ot.language', lang), language);
    await login(tenant, USERS.tenantA, '/portal/meter-readings');
    await report(tenant, language);
    await shoot(tenant, language, 'portal-tenant', 'meter-readings', { mobile: true });
    // Not sent: a lease has one open report at a time (requirement 060), and the demo data hold an open report of
    // Jonas Schulz with a photo and an unusually high value (requirement 225), which the review below shows.
    await tenant.context().close();

    await login(page, USERS.managerA, '/requests?status=OPEN&type=METER_READING');
    await page.getByTestId('requests').getByRole('link').first().click();
    await expect(page.locator('ot-meter-reading-review')).toBeVisible();
    // Requirement 220: the earlier readings below the reported value.
    await expect(page.locator('[data-testid^="review-previous-"]').first()).toBeVisible();
    await settle(page);
    await shoot(page, language, 'meters', 'tenant-review', {
      area: page.getByTestId('request-content'),
    });

    await page.goto('/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-meters');
    const section = page.getByTestId('reading-request-section');
    await section.getByTestId('reading-request-add').click();
    await section
      .getByTestId('reading-request-deadline')
      .fill(language === 'de' ? '15.01.2027' : '15/01/2027');
    await section.getByTestId('reading-request-save').click();
    await expect(section.locator('[data-testid^="reading-request-counts-"]').first()).toBeVisible();
    await shoot(page, language, 'meters', 'reading-request', { area: section });
    // Closed, so that the next language shows one open request of its own (waited for: the test ends here).
    const close = section.locator('[data-testid^="reading-request-close-"]');
    const open = await close.count();
    await close.first().click();
    await expect(close).toHaveCount(open - 1);
  });
});
