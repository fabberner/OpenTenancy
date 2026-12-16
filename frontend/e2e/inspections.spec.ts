import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';

/** Requirement 175: inspections from the catalogue, completed through the task or with defects and proof. */
test.describe('inspection plan', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  function isoDate(offsetDays: number, offsetMonths = 0): string {
    const date = new Date();
    date.setMonth(date.getMonth() + offsetMonths);
    date.setDate(date.getDate() + offsetDays);
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
  }

  test('an inspection from the catalogue is completed through its task', async ({ page }) => {
    const name = `E2E-Blitzschutz-${Date.now()}`;
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await openTab(page, 'property-tab-inspections');

    // Last done almost four years ago, every 48 months: due within 30 days, so the task exists right away.
    await byTestId(page, 'inspection-create').click();
    await byTestId(page, 'inspection-catalogue').click();
    await byTestId(page, 'inspection-catalogue-LIGHTNING_PROTECTION').click();
    await expect(byTestId(page, 'inspection-interval')).toHaveValue('48');
    await expect(byTestId(page, 'inspection-legal-basis')).toHaveValue('DIN EN 62305-3');
    await byTestId(page, 'inspection-name').fill(name);
    await byTestId(page, 'inspection-last').fill(isoDate(5, -48));
    await byTestId(page, 'inspection-save').click();
    const row = byTestId(page, 'inspections').getByRole('row', { name: new RegExp(name) });
    await expect(row).toContainText('Due soon');

    try {
      await openTab(page, 'property-tab-tickets');
      const task = byTestId(page, 'section-tasks').getByRole('row', { name: new RegExp(name) });
      await expect(task).toContainText('Inspection');
      await task.getByRole('button', { name: 'Done' }).click();
      await byTestId(page, 'maintenance-date').fill(isoDate(0));
      const completed = page.waitForResponse((r) => r.url().endsWith('/completion'));
      await byTestId(page, 'maintenance-save').click();
      expect((await completed).status()).toBe(200);
      await expect(task).toHaveCount(0);

      await openTab(page, 'property-tab-inspections');
      await expect(row).toContainText('Planned');
      await expect(row).toContainText('In order');
      await expect(row).toContainText(String(new Date().getFullYear() + 4));
    } finally {
      await openTab(page, 'property-tab-inspections');
      await row.getByRole('button', { name: 'More actions' }).click();
      await page.getByRole('menuitem', { name: 'Delete' }).click();
      const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
      await byTestId(page, 'confirm-ok').click();
      expect((await deleted).status()).toBe(204);
    }
  });

  test('defects with proof become a ticket', async ({ page }) => {
    const name = `E2E-Spielplatz-${Date.now()}`;
    await login(page, USERS.managerA, '/inspections');
    await byTestId(page, 'inspection-create').click();
    // The properties load with the dialog; an empty select does not open.
    await expect(async () => {
      await byTestId(page, 'inspection-property').click();
      await page.getByRole('option', { name: 'Wohnanlage Lindenhof' }).click({ timeout: 1000 });
    }).toPass();
    await byTestId(page, 'inspection-name').fill(name);
    await byTestId(page, 'inspection-save').click();

    const row = byTestId(page, 'inspections').getByRole('row', { name: new RegExp(name) });
    // Never inspected: due today.
    await expect(row).toContainText('Due soon');
    await row.getByRole('button', { name: 'Record inspection' }).click();
    await byTestId(page, 'inspection-result-defects').click();
    await byTestId(page, 'inspection-note').fill('Schaukelkette verschlissen');
    await byTestId(page, 'inspection-proof-input').setInputFiles({
      name: 'Pruefbericht.pdf',
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n%%EOF\n'),
    });
    await expect(byTestId(page, 'inspection-proof-upload')).toContainText('Pruefbericht.pdf');
    await byTestId(page, 'inspection-complete-save').click();

    await page.waitForURL(/\/tickets\/\d+$/);
    await expect(page.getByRole('heading', { level: 1 })).toContainText(`Defect: ${name}`);
  });

  test('readers see the plan without actions', async ({ page }) => {
    await login(page, USERS.readerA, '/inspections');
    await expect(byTestId(page, 'inspections')).toBeVisible();
    await expect(byTestId(page, 'inspection-create')).toHaveCount(0);
  });
});
