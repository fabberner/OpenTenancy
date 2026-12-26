import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Walking skeleton: UI → API → database → UI, against the demo data of the dev profile. */
test.describe('organization settings', () => {
  // The tests change the shared demo organization A, so they must not run in parallel.
  test.describe.configure({ mode: 'serial' });

  const nameInput = (page: Page) => page.getByTestId('organization-name');

  /** "Save" is disabled while saving already, so the test waits for the answer: other tests read the name. */
  async function restoreName(page: Page, name: string): Promise<void> {
    await nameInput(page).fill(name);
    const saved = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/organization') && r.request().method() === 'PUT',
    );
    await page.getByTestId('save').click();
    expect((await saved).status()).toBe(200);
    await expect(nameInput(page)).toHaveValue(name);
  }

  test('admin changes the organization name and it survives a reload', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    await expect(nameInput(page)).not.toHaveValue('');
    const originalName = await nameInput(page).inputValue();
    const newName = `Demo Property Management A ${Date.now()}`;

    try {
      await nameInput(page).fill(newName);
      await page.getByTestId('save').click();
      await expect(page.getByText('Changes saved.')).toBeVisible();

      await page.reload();
      await expect(nameInput(page)).toHaveValue(newName);
    } finally {
      await restoreName(page, originalName);
    }
  });

  test('a concurrent change is detected and can be reloaded', async ({ page, browser }) => {
    await login(page, USERS.adminA, '/settings');
    await expect(nameInput(page)).not.toHaveValue('');
    const originalName = await nameInput(page).inputValue();
    const otherContext = await browser.newContext();
    const otherPage = await otherContext.newPage();
    const otherName = `Changed elsewhere ${Date.now()}`;

    try {
      // Someone else saves while the first page still shows the old version.
      await login(otherPage, USERS.adminA, '/settings');
      await nameInput(otherPage).fill(otherName);
      await otherPage.getByTestId('save').click();
      await expect(otherPage.getByText('Changes saved.')).toBeVisible();

      await nameInput(page).fill('My change');
      await page.getByTestId('save').click();
      await expect(page.getByText('changed this record in the meantime')).toBeVisible();

      await page.getByRole('button', { name: 'Reload' }).click();
      await expect(nameInput(page)).toHaveValue(otherName);
    } finally {
      await otherContext.close();
      await restoreName(page, originalName);
    }
  });

  for (const user of [USERS.managerA, USERS.accountantA, USERS.readerA]) {
    test(`${user.username} sees the organization but cannot change it`, async ({ page }) => {
      await login(page, user, '/settings');

      await expect(nameInput(page)).toHaveValue(/^Demo Property Management A/);
      await expect(nameInput(page)).toBeDisabled();
      await expect(page.getByTestId('save')).toHaveCount(0);
      await expect(page.getByTestId('read-only-hint')).toBeVisible();
    });
  }

  test('leaving the settings with a change asks first (requirement 138)', async ({ page }) => {
    await login(page, USERS.adminA, '/settings');
    await expect(nameInput(page)).not.toHaveValue('');
    const originalName = await nameInput(page).inputValue();
    await nameInput(page).fill(`${originalName} (unsaved)`);

    // "Keep editing" stays on the page with the change.
    // The settings page and its tab frame are both left: one question, not one per route.
    await page.getByTestId('nav-properties').click();
    await expect(page.getByText('Discard changes?')).toHaveCount(1);
    await page.getByTestId('confirm-cancel').click();
    await expect(page.locator('mat-dialog-container')).toHaveCount(0);
    await expect(page).toHaveURL(/\/settings/);
    await expect(nameInput(page)).toHaveValue(`${originalName} (unsaved)`);

    // "Discard" leaves; nothing was saved.
    await page.getByTestId('nav-properties').click();
    await expect(page.getByText('Discard changes?')).toHaveCount(1);
    await page.getByTestId('confirm-ok').click();
    await expect(page).toHaveURL(/\/properties/);
    await page.goto('/settings');
    await expect(nameInput(page)).toHaveValue(originalName);
  });

  test('each organization sees only its own name', async ({ page }) => {
    await login(page, USERS.adminB, '/settings');

    await expect(nameInput(page)).toHaveValue('Demo Landlord B');
  });
  test('admin chooses a colour scheme for the whole organization (requirement 126)', async ({
    page,
    browser,
  }) => {
    await login(page, USERS.adminA, '/settings');
    await expect(nameInput(page)).not.toHaveValue('');
    const html = page.locator('html');
    try {
      await page.getByTestId('colour-scheme-TEAL').click();
      await page.getByTestId('save').click();
      await expect(page.getByText('Changes saved.')).toBeVisible();
      await expect(html).toHaveClass(/scheme-teal/);

      // Other users of the organization and the portal see the scheme after their next start.
      const other = await browser.newContext();
      const tenant = await other.newPage();
      await login(tenant, USERS.tenantA, '/portal');
      await expect(tenant.locator('html')).toHaveClass(/scheme-teal/);
      await other.close();
    } finally {
      await page.getByTestId('colour-scheme-BLUE').click();
      await page.getByTestId('save').click();
      await expect(html).not.toHaveClass(/scheme-/);
    }
  });
});
