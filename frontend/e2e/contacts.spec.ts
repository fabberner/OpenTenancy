import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { uniqueName } from './support/names';
import { moreAction } from './support/more';

/** Requirement 003: contacts with addresses, bank accounts and protected personal details. */
test.describe('contacts', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function fillAddress(page: Page, street: string, zip: string, city: string) {
    await byTestId(page, 'address-street').fill(street);
    await byTestId(page, 'address-house-number').fill('12a');
    await byTestId(page, 'address-zip-code').fill(zip);
    await byTestId(page, 'address-city').fill(city);
  }

  test('manager records a person with personal details, addresses and a bank account', async ({
    page,
  }) => {
    const lastName = uniqueName('Kontakt');
    await login(page, USERS.managerA, '/contacts');

    await byTestId(page, 'contact-create').click();
    await byTestId(page, 'contact-first-name').fill('Erika');
    await byTestId(page, 'contact-last-name').fill(lastName);
    await byTestId(page, 'contact-email').fill('erika@example.com');
    await byTestId(page, 'contact-date-of-birth').fill('1980-05-17');
    await byTestId(page, 'contact-id-card').fill('L01X00T47');
    // Phone numbers are checked and shown in the international format (decision 129).
    await byTestId(page, 'contact-landline').fill('see note');
    await byTestId(page, 'contact-mobile').fill('0171 7654321');
    await byTestId(page, 'contact-mobile').blur();
    await expect(byTestId(page, 'contact-mobile')).toHaveValue('+49 171 7654321');
    await byTestId(page, 'contact-save').click();
    await expect(byTestId(page, 'contact-landline-error')).toContainText('valid phone number');
    await byTestId(page, 'contact-landline').fill('030 1234567');
    await byTestId(page, 'contact-save').click();
    await expect(byTestId(page, 'contact-title')).toHaveText(`${lastName}, Erika`);
    await expect(byTestId(page, 'personal-details')).toContainText('L01X00T47');

    try {
      // Only one current address.
      await byTestId(page, 'address-add').click();
      await fillAddress(page, 'Gartenstraße', '04107', 'Leipzig');
      await byTestId(page, 'address-save').click();
      await expect(byTestId(page, 'address-table')).toContainText('04107 Leipzig');

      await byTestId(page, 'address-add').click();
      await fillAddress(page, 'Ring', '10115', 'Berlin');
      await byTestId(page, 'address-save').click();
      await expect(byTestId(page, 'address-type-error')).toContainText(
        'already has a current address',
      );
      await byTestId(page, 'address-type').click();
      await byTestId(page, 'address-type-FORWARDING').click();
      await byTestId(page, 'address-save').click();
      await expect(byTestId(page, 'address-table')).toContainText('Forwarding address');

      // IBAN checksum, display in groups of four.
      await byTestId(page, 'bank-add').click();
      await byTestId(page, 'bank-iban').fill('DE89 3704 0044 0532 0130 01');
      await byTestId(page, 'bank-save').click();
      await expect(byTestId(page, 'bank-iban-error')).toContainText('Invalid IBAN');
      await byTestId(page, 'bank-iban').fill('de89370400440532013000');
      await byTestId(page, 'bank-save').click();
      await expect(byTestId(page, 'bank-table')).toContainText('DE89 3704 0044 0532 0130 00');

      // The list finds the contact by city and shows no personal details.
      await byTestId(page, 'back-to-list').click();
      await byTestId(page, 'contact-search').fill(lastName);
      await expect(byTestId(page, 'contact-table')).toContainText('Leipzig');
      await expect(byTestId(page, 'contact-table')).toContainText('+49 171 7654321');
      await expect(byTestId(page, 'contact-table')).not.toContainText('L01X00T47');
      await page.getByRole('row', { name: new RegExp(lastName) }).click();
    } finally {
      await (await moreAction(page, 'contact-delete')).click();
      await byTestId(page, 'confirm-ok').click();
      await expect(page).toHaveURL(/\/contacts$/);
    }
  });

  test('accountant sees contacts without personal details and without actions', async ({
    page,
  }) => {
    await login(page, USERS.accountantA, '/contacts');

    // More demo contacts than one page: search first.
    await byTestId(page, 'contact-search').fill('Mustermann');
    await page.waitForURL(/q=Mustermann/);
    await page.waitForLoadState('networkidle');
    await page.getByRole('row', { name: /Mustermann, Max/ }).click();
    await expect(byTestId(page, 'contact-title')).toHaveText('Mustermann, Max');
    await expect(byTestId(page, 'bank-table')).toContainText('DE89 3704 0044 0532 0130 00');
    await expect(byTestId(page, 'personal-details')).toHaveCount(0);
    await expect(byTestId(page, 'contact-edit')).toHaveCount(0);
    await expect(byTestId(page, 'address-add')).toHaveCount(0);
  });

  test('another organization sees only its own contacts', async ({ page }) => {
    await login(page, USERS.adminB, '/contacts');

    await expect(byTestId(page, 'contact-table')).toContainText('Beispielmann, Bernd');
    await expect(byTestId(page, 'contact-table')).not.toContainText('Mustermann');
  });
});
