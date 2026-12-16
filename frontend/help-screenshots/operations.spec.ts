import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { demoPhoto } from '../e2e/support/photos';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/** Screenshots of the operations chapters (requirement 038). */
forEachLanguage((language) => {
  test('operations', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA);
    // Requirement 172: the overview is also used on phones.
    await shoot(page, language, 'dashboard', 'page', { mobile: true });

    // Requirement 208: the demo data has no problems, so the answer of the API is replaced.
    await page.route('**/api/v1/operating-problems', (route) =>
      route.fulfill({
        json: [
          { problem: 'CHARGES', since: '2026-12-14T01:10:00Z', failed: 1, recordId: 1 },
          { problem: 'OWNER_REPORTS', since: '2026-12-05T05:40:00Z', failed: 0 },
        ],
      }),
    );
    await page.reload();
    await expect(page.getByTestId('operating-problems')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'installation-and-operation', 'problems', {
      area: page.getByTestId('operating-problems'),
    });
    await page.unroute('**/api/v1/operating-problems');

    await page.getByTestId('nav-tasks').click();
    await expect(page.getByTestId('tasks')).toBeVisible();
    await shoot(page, language, 'tasks', 'list', { area: main });

    await page.getByTestId('nav-concerns').click();
    await expect(page.getByTestId('tickets')).toBeVisible();
    // The rows, not the empty state shown while the list loads.
    await expect(page.getByTestId('tickets').getByRole('link', { name: 'T-000002' })).toBeVisible();
    await settle(page);
    await shoot(page, language, 'tickets', 'list', { area: main });
    await page.getByTestId('tickets').getByRole('row').nth(1).getByRole('link').first().click();
    await expect(page.getByTestId('ticket-heading')).toBeVisible();
    // Requirement 224: a ticket with a photo of the damage, also on the phone. The demo tickets have none; the
    // photo is uploaded once (the run of the other language finds it).
    const documents = page.getByTestId('document-section');
    const photo = 'wasserschaden.jpg';
    // The list shows its empty row while it loads, so the photo of the other run is waited for a moment.
    const uploaded = await documents
      .getByText(photo)
      .waitFor({ timeout: 5000 })
      .then(() => true)
      .catch(() => false);
    if (!uploaded) {
      await page.getByTestId('document-add').click();
      await page
        .getByTestId('document-file-input')
        .setInputFiles([await demoPhoto(page, photo, 'damage', 30)]);
      await page.getByTestId('document-upload').click();
      await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    }
    await expect(documents.getByText(photo)).toHaveCount(1);
    await shoot(page, language, 'tickets', 'detail', { mobile: true });
    await shoot(page, language, 'tickets', 'photo', { area: documents, mobile: true });

    await page.goto('/leases');
    await settle(page);
    await page.getByRole('row', { name: /M-000001/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    const letter = await openDialog(page, page.getByTestId('lease-write-letter'));
    // The templates load with the dialog; open the selection until they are there.
    const option = page.getByRole('option', { name: /Mieter/ }).first();
    await expect(async () => {
      if (!(await option.isVisible())) {
        await page.getByTestId('letter-template').click({ timeout: 2000 });
      }
      await expect(option).toBeVisible({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await option.click();
    await page.getByTestId('letter-preview').click();
    await expect(page.getByTestId('letter-preview-content')).toBeVisible();
    await shoot(page, language, 'letters', 'write', { area: letter });
    await escape(page);
    await expect(letter).toHaveCount(0);

    // Requirement 057: a letter to the tenant with English as correspondence language.
    await page.goto('/leases');
    await page.getByTestId('lease-search').fill('Hoffmann');
    await page.getByRole('row', { name: /Hoffmann, Tim/ }).click();
    await page.waitForURL(/\/leases\/\d+$/);
    const english = await openDialog(page, page.getByTestId('lease-write-letter'));
    await expect(page.getByTestId('letter-recipient-language')).toBeVisible();
    const tenantLetter = page.getByRole('option', { name: 'Letter to tenants' });
    await expect(async () => {
      if (!(await tenantLetter.isVisible())) {
        await page.getByTestId('letter-template').click({ timeout: 2000 });
      }
      await expect(tenantLetter).toBeVisible({ timeout: 2000 });
    }).toPass({ timeout: 30_000 });
    await tenantLetter.click();
    await page.getByTestId('letter-preview').click();
    await expect(page.getByTestId('letter-preview-content')).toContainText('Dear Mr Hoffmann');
    await english.locator('mat-dialog-content').evaluate((element) => element.scrollTo(0, 0));
    await shoot(page, language, 'templates', 'language', { area: english });
    await escape(page);
    await expect(english).toHaveCount(0);

    await page.getByTestId('nav-communication').click();
    await page.getByTestId('area-tab-correspondence').click();
    await page
      .getByRole('tab', { name: language === 'de' ? 'Postausgang E-Mail' : 'Email outbox' })
      .click();
    await expect(page.getByTestId('emails')).toBeVisible();
    await shoot(page, language, 'letters', 'emails', { area: main });

    await page.getByRole('tab', { name: language === 'de' ? 'Vorlagen' : 'Templates' }).click();
    await expect(page.getByTestId('templates')).toBeVisible();
    const template = await openDialog(
      page,
      page
        .getByTestId('templates')
        .getByRole('row', { name: /Mieter/ })
        .first()
        .locator('[data-testid^="template-edit-"]'),
    );
    await expect(template.locator('.cm-content')).toBeVisible();
    await shoot(page, language, 'letters', 'template', { area: template });

    // Requirement 054: the editor suggests the placeholders of the category.
    await template.getByTestId('template-body').click();
    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.type(' {{lea');
    await expect(page.locator('.cm-tooltip-autocomplete')).toBeVisible();
    await shoot(page, language, 'templates', 'editor', { area: template });
    await escape(page);
    await escape(page);
  });
});
