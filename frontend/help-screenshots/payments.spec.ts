import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { forEachLanguage, shoot } from './support/shoot';

/** A fictitious export in the savings bank format (CSV-CAMT), ISO-8859-1. */
const SAVINGS_BANK_CSV = [
  '"Auftragskonto";"Buchungstag";"Valutadatum";"Beguenstigter/Zahlungspflichtiger";"Kontonummer/IBAN";"Verwendungszweck";"Betrag"',
  '"DE02120300000000202051";"01.12.26";"01.12.26";"Schulz, Jonas";"DE89370400440532013000";"Miete Dezember M-000001";"1.155,00"',
  '"DE02120300000000202051";"02.12.26";"02.12.26";"Weber, Anna";"DE75512108001245126199";"Miete 12/2026";"890,00"',
  '"DE02120300000000202051";"03.12.26";"03.12.26";"Stadtwerke Musterstadt";"DE44500105175407324931";"Abschlag Allgemeinstrom";"-64,00"',
  '"DE02120300000000202051";"04.12.26";"04.12.26";"Hausmeisterservice Müller";"DE12500105170648489890";"Rechnung 2026-118";"-238,00"',
  '',
].join('\r\n');

/** Screenshots of the payment and dunning chapters (requirement 036). */
forEachLanguage((language) => {
  test('payments', async ({ page }) => {
    const main = page.locator('main.content');
    await login(page, USERS.adminA, '/accounting');

    await expect(page.getByTestId('open-payments')).toBeVisible();
    await shoot(page, language, 'payments', 'check', { area: main });

    // Requirement 214, L20: splitting the open payment of the demo between two leases (not saved).
    await page
      .getByTestId('open-payments')
      .getByRole('row', { name: /Unbekannter Absender/ })
      .getByRole('button', { name: language === 'de' ? 'Zuordnen' : 'Assign' })
      .click();
    const splitDialog = page.locator('mat-dialog-container');
    await splitDialog.getByTestId('allocation-split').click();
    await splitDialog.getByTestId('split-debtor-0').fill('Neumann');
    await page.getByRole('option', { name: /Neumann, Lena/ }).click();
    await splitDialog.getByTestId('split-amount-0').fill('24.99');
    await splitDialog.getByTestId('split-debtor-1').fill('Schulz');
    await page
      .getByRole('option', { name: /Schulz, Jonas/ })
      .first()
      .click();
    await splitDialog.getByTestId('split-amount-1').fill('25');
    await expect(splitDialog.getByTestId('split-save')).toBeEnabled();
    await shoot(page, language, 'payments', 'split', { area: splitDialog });
    await page.keyboard.press('Escape');
    await expect(splitDialog).toHaveCount(0);
    await page.getByTestId('import-open').click();
    const importDialog = page.locator('mat-dialog-container');
    await expect(importDialog).toBeVisible();
    await shoot(page, language, 'payments', 'import', { area: importDialog });
    await page.getByTestId('import-close').click();
    await expect(importDialog).toHaveCount(0);

    // Requirement 122: incoming and outgoing payments with their direction.
    await page
      .getByRole('tab', { name: language === 'de' ? 'Alle Zahlungen' : 'All payments' })
      .click();
    await expect(page.getByTestId('all-payments')).toBeVisible();
    await shoot(page, language, 'payments', 'list', { area: main, mobile: true });

    await page
      .getByRole('tab', { name: language === 'de' ? 'Bankkonten' : 'Bank accounts' })
      .click();
    await expect(page.getByTestId('account-table')).toBeVisible();
    await shoot(page, language, 'payments', 'accounts', { area: main });

    // Requirement 214, L19: testing the CSV mapping with a small fictitious savings bank file.
    await page.getByTestId('account-add').click();
    const accountDialog = page.locator('mat-dialog-container');
    await accountDialog.getByTestId('account-name').fill('Sparkasse Musterstadt');
    await accountDialog.getByTestId('account-iban').fill('DE02120300000000202051');
    await accountDialog.getByTestId('account-csv').locator('input').check();
    await accountDialog.getByTestId('account-csv-preset').click();
    await accountDialog.getByTestId('account-preview-file').setInputFiles({
      name: 'umsaetze.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(SAVINGS_BANK_CSV, 'latin1'),
    });
    await expect(accountDialog.getByTestId('account-preview-rows')).toBeVisible();
    // The preview is at the end of the dialog: show the test buttons and the rows.
    await accountDialog
      .locator('mat-dialog-content')
      .evaluate((content) => (content.scrollTop = content.scrollHeight));
    await shoot(page, language, 'payments', 'csv-mapping', { area: accountDialog });
    await page.keyboard.press('Escape');
    // The filled-in dialog asks before it discards the changes.
    await page.getByTestId('confirm-ok').click();
    await expect(accountDialog).toHaveCount(0);

    await page.getByTestId('to-dunning').click();
    await expect(page.getByTestId('open-items')).toBeVisible();
    await shoot(page, language, 'dunning', 'open-items', { area: main });

    await page.getByRole('tab', { name: language === 'de' ? /Entwürfe/ : /Drafts/ }).click();
    await page.getByTestId('dunning-propose').click();
    // The run reports its result in a snack bar; the picture is taken after it has gone.
    const snackBar = page.locator('mat-snack-bar-container');
    await expect(snackBar).toBeVisible();
    await expect(snackBar).toHaveCount(0, { timeout: 15_000 });
    await expect(page.getByTestId('dunning-propose')).toBeEnabled();
    await shoot(page, language, 'dunning', 'drafts', { area: main });
  });
});
