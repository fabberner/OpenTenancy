import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { escape, forEachLanguage, openDialog, settle, shoot } from './support/shoot';
import { openTab } from '../e2e/support/tabs';
import { demoPhoto } from '../e2e/support/photos';
import { rowAction } from '../e2e/support/more';

const PDF = {
  name: 'Grundriss-EG.pdf',
  mimeType: 'application/pdf',
  buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
};

/** Screenshots of the master data chapters (requirement 034). */
forEachLanguage((language) => {
  test('master-data', async ({ page }) => {
    const dialog = page.locator('mat-dialog-container');
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/properties');

    // Requirement 137: picture tiles by default, then the same properties as list for the following shots.
    await expect(page.getByTestId('property-grid')).toBeVisible();
    await shoot(page, language, 'properties', 'grid', { area: main });
    await page.getByTestId('property-view-list').click();
    await expect(page.getByRole('row', { name: /Wohnanlage Lindenhof/ })).toBeVisible();
    await shoot(page, language, 'properties', 'list', { area: main });

    await openDialog(page, page.getByTestId('property-create'));
    await page.getByTestId('property-name').fill('Wohnanlage Lindenhof');
    await shoot(page, language, 'properties', 'form', { area: dialog });
    await escape(page);
    await expect(dialog).toHaveCount(0);
    await expect(page.locator('.cdk-overlay-backdrop')).toHaveCount(0);

    await settle(page);
    await page.getByRole('row', { name: /Wohnanlage Lindenhof/ }).click();
    await page.waitForURL(/\/properties\/\d+$/);
    await expect(page.getByTestId('property-title')).toBeVisible();
    await shoot(page, language, 'properties', 'detail');

    // The demo data have no files; the upload creates one for the document screenshots.
    await openTab(page, 'property-tab-documents');
    const documents = page.getByTestId('document-section');
    // Asked before the dialog opens: a modal dialog hides the list behind it from the accessibility tree, and the
    // list must have loaded.
    await settle(page);
    await expect(
      documents.locator('[data-testid^="document-row-"], td.empty').first(),
    ).toBeVisible();
    const alreadyUploaded = (await documents.getByRole('row', { name: PDF.name }).count()) > 0;
    await openDialog(page, page.getByTestId('document-add'));
    await page.getByTestId('document-file-input').setInputFiles([PDF]);
    await page.getByTestId('document-category').click();
    await page.getByTestId('document-category-PLAN').click();
    await shoot(page, language, 'documents', 'upload', { area: dialog });
    // Uploaded once; the second language finds it.
    if (!alreadyUploaded) {
      await page.getByTestId('document-upload').click();
    } else {
      await escape(page);
    }
    await expect(dialog).toHaveCount(0);
    await expect(documents.getByRole('row', { name: PDF.name })).toHaveCount(1);
    await shoot(page, language, 'documents', 'section', { area: documents });

    // Pictures (requirement 049): added once, the second language finds them. The demo data bring a photo of the
    // property as cover (requirement 105) and the photo of an approved meter reading (requirement 225); four more
    // pictures show the types and a unit.
    await openTab(page, 'property-tab-pictures');
    const gallery = page.getByTestId('picture-gallery');
    await expect(gallery.getByTestId('picture-grid')).toBeVisible();
    if ((await gallery.locator('.tile').count()) < 6) {
      await page
        .getByTestId('picture-file-input')
        .setInputFiles([
          await demoPhoto(page, 'Fassade-Strasse.jpg', 'facade', 210),
          await demoPhoto(page, 'Fassade-Hof.jpg', 'facade', 190),
        ]);
      await page.getByTestId('picture-upload-type').click();
      await page.getByTestId('picture-upload-type-EXTERIOR').click();
      await page.getByTestId('picture-upload-save').click();
      await expect(dialog).toHaveCount(0);
      await page
        .getByTestId('picture-file-input')
        .setInputFiles([
          await demoPhoto(page, 'Wohnzimmer.jpg', 'room', 40),
          await demoPhoto(page, 'Kueche.jpg', 'room', 200),
        ]);
      await page.getByTestId('picture-upload-type').click();
      await page.getByTestId('picture-upload-type-INTERIOR').click();
      await page.getByTestId('picture-upload-unit').click();
      await page.getByRole('option', { name: 'WE 01' }).click();
      await page.getByTestId('picture-upload-save').click();
      await expect(dialog).toHaveCount(0);
      await expect(gallery.locator('.tile')).toHaveCount(6);
    }
    await expect(gallery.locator('.tile img')).toHaveCount(6);
    // All thumbnails loaded, so that the gallery does not change its height while the phone picture is taken.
    await expect
      .poll(() =>
        gallery
          .locator('.tile img')
          .evaluateAll((images) =>
            images.every(
              (image) =>
                (image as HTMLImageElement).complete &&
                (image as HTMLImageElement).naturalWidth > 0,
            ),
          ),
      )
      .toBe(true);
    await shoot(page, language, 'properties', 'pictures', { area: gallery, mobile: true });
    // By type: exterior, interior and the meter photo of the demo reading.
    await page.getByTestId('picture-view-BY_TYPE').click();
    await expect(gallery.locator('.group')).toHaveCount(3);
    await shoot(page, language, 'properties', 'pictures-by-type', { area: gallery });
    await page.getByTestId('picture-view-GRID').click();

    await openTab(page, 'property-tab-overview');
    await openDialog(page, page.getByTestId('unit-add'));
    await shoot(page, language, 'units', 'form', { area: dialog });
    await escape(page);
    await expect(dialog).toHaveCount(0);
    await expect(page.locator('.cdk-overlay-backdrop')).toHaveCount(0);

    await openTab(page, 'property-tab-meters');
    const components = page.getByTestId('component-section');
    await shoot(page, language, 'units', 'components', { area: components });

    await openTab(page, 'property-tab-owners');
    const owners = page.getByTestId('ownership-section');
    await shoot(page, language, 'ownership', 'section', { area: owners });

    await page.getByTestId('nav-documents').click();
    await expect(
      page.getByTestId('document-table').getByRole('row', { name: PDF.name }),
    ).toBeVisible();
    await shoot(page, language, 'documents', 'list', { area: main });

    // The first page of the contacts sorted by name; Erika Musterfrau, opened below, is found by the search.
    await page.getByTestId('nav-contacts').click();
    await expect(page.locator('[data-testid^="contact-row-"]').first()).toBeVisible();
    await shoot(page, language, 'contacts', 'list', { area: main });

    // Import preview (requirement 045): a valid row, an invalid email and a duplicate of the first row.
    const importDialog = await openDialog(page, page.getByTestId('contact-import'));
    await page.getByTestId('import-file').setInputFiles({
      name: 'contacts.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        [
          'Vorname;Nachname;E-Mail;Straße;Hausnummer;PLZ;Ort',
          'Lena;Neu;lena.neu@example.com;Ahornweg;7;10115;Berlin',
          'Max;Kaputt;max@kaputt;;;;',
          'Lena;Neu;LENA.NEU@example.com;;;;',
        ].join('\n'),
        'utf-8',
      ),
    });
    await page.getByTestId('import-check').click();
    await expect(page.getByTestId('import-summary')).toBeVisible();
    await shoot(page, language, 'contacts', 'import', { area: importDialog });
    await escape(page);
    await expect(importDialog).toHaveCount(0);

    await page.getByTestId('contact-search').fill('Musterfrau');
    await page.getByRole('row', { name: /Musterfrau, Erika/ }).click();
    await expect(page.getByTestId('contact-title')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'contacts', 'detail');

    await page.getByTestId('nav-settings').click();
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    // The settings show how far the text of the uploaded file has been read; a job does it once a minute and the page
    // reads the state once, so it is opened again (inside the app – a reload would sign out) until the text is read.
    await expect(async () => {
      await page.getByTestId('nav-help').click();
      await page.getByTestId('nav-settings').click();
      await expect(page.getByTestId('colour-scheme')).toBeVisible();
      await expect(page.getByTestId('document-text-progress')).toBeVisible();
      await expect(page.locator('mat-progress-bar')).toHaveCount(0, { timeout: 5_000 });
    }).toPass({ timeout: 150_000, intervals: [10_000] });
    await shoot(page, language, 'organization-settings', 'page', { area: main });
    // Requirement 126: the colour schemes of the organization.
    await page.getByTestId('colour-scheme').scrollIntoViewIfNeeded();
    await shoot(page, language, 'organization-settings', 'appearance', {
      area: page.getByTestId('colour-scheme'),
    });
    // Requirement 155: the full export and import.
    await page.getByTestId('transfer-section').scrollIntoViewIfNeeded();
    await shoot(page, language, 'organization-settings', 'data', {
      area: page.getByTestId('transfer-section'),
    });
    // Requirement 206: the automatic export into a folder.
    const schedule = await openDialog(page, page.getByTestId('export-schedule-edit'));
    await shoot(page, language, 'organization-settings', 'automatic-export', { area: schedule });
    await escape(page);
    await expect(schedule).toHaveCount(0);
    await page.getByTestId('settings-tab-lists').click();
    await expect(page.getByTestId('entries-COUNTRY')).toContainText(
      language === 'de' ? 'Deutschland' : 'Germany',
    );
    await settle(page);
    await shoot(page, language, 'organization-settings', 'selection-lists', { area: main });

    // Requirement 055: the letter layout of the demo organization with preview, own HTML and images.
    await page.goto('/settings/letter-layout');
    await expect(page.getByTestId('layout-preview-page-1')).toBeVisible({ timeout: 30_000 });
    await settle(page);
    await shoot(page, language, 'templates', 'layout', { area: main });
    await page
      .getByRole('tab', {
        name: language === 'de' ? 'Erweitert (HTML und CSS)' : 'Advanced (HTML and CSS)',
      })
      .click();
    await page.getByTestId('layout-customize-footer').click();
    await expect(page.getByTestId('layout-footer-html')).toContainText('footerColumns');
    await settle(page);
    await shoot(page, language, 'templates', 'layout-advanced', { area: main });
    await page
      .getByRole('tab', { name: language === 'de' ? 'Bilderbibliothek' : 'Image library' })
      .click();
    await expect(page.getByTestId('template-image-logo').locator('img')).toHaveJSProperty(
      'complete',
      true,
    );
    await settle(page);
    await shoot(page, language, 'templates', 'images', { area: main });

    // Requirement 056: the document templates; the demo organization changed its dunning letter.
    await page.goto('/settings/templates');
    await expect(page.getByTestId('template-status-DUNNING_LETTER-de')).toBeVisible();
    await settle(page);
    await shoot(page, language, 'templates', 'documents', { area: main });
    await page.getByTestId('document-template-DUNNING_LETTER-de').click();
    await expect(page.getByTestId('document-template-page-0')).toBeVisible({ timeout: 30_000 });
    await settle(page);
    await shoot(page, language, 'templates', 'document-edit', { area: main });

    // The next language starts with the same demo data again.
    await page.getByTestId('nav-documents').click();
    await page.getByTestId('document-table').getByRole('link').first().click();
    const uploaded = page.getByTestId('document-section').getByRole('row', { name: PDF.name });
    await rowAction(page, uploaded, language === 'de' ? 'Löschen' : 'Delete');
    await page.getByTestId('confirm-ok').click();
    await expect(uploaded).toHaveCount(0);
  });
});
