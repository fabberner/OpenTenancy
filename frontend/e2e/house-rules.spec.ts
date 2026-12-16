import { Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { portalNav } from './support/portal-nav';

/**
 * Requirements 079 and 173: house rules from the sample for Lindenhof, the text edited, seen by its tenant in the
 * portal, then revised as a new version.
 */
test.describe('house rules', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  async function deleteNewest(page: Page): Promise<void> {
    await byTestId(page, 'house-rules-delete').click();
    const deleted = page.waitForResponse((r) => r.request().method() === 'DELETE');
    await byTestId(page, 'confirm-ok').click();
    expect((await deleted).status()).toBe(204);
  }

  test('a manager creates house rules for Lindenhof and tenant.a sees them in the portal', async ({
    page,
    browser,
  }) => {
    await login(page, USERS.managerA, '/properties');
    await page
      .getByTestId('property-grid')
      .getByRole('link', { name: /Wohnanlage Lindenhof/ })
      .click();
    await page.waitForURL(/\/properties\/\d+$/);
    await openTab(page, 'property-tab-documents');
    await expect(byTestId(page, 'house-rules')).toBeVisible();

    await byTestId(page, 'house-rules-create').click();
    await byTestId(page, 'hr-waste').fill('im Hof links');
    await byTestId(page, 'hr-caretaker').fill('Herr Krause, 0170 1234567');
    // Step 2: the sample text by section (in the organization's language, German); a heading changed, a section
    // with a list added.
    await byTestId(page, 'hr-next').click();
    await expect(byTestId(page, 'hr-notes')).toContainText('Muster – keine Rechtsberatung');
    await expect(byTestId(page, 'hr-section-title-1')).toHaveValue('Ruhezeiten');
    await byTestId(page, 'hr-section-title-1').fill('Ruhezeiten im Lindenhof');
    const titles = page.locator('[data-testid^="hr-section-title-"]');
    const count = await titles.count();
    await byTestId(page, 'hr-section-add').click();
    await expect(titles).toHaveCount(count + 1);
    await byTestId(page, `hr-section-title-${count}`).fill('Bicycles');
    await byTestId(page, `hr-section-text-${count}`).fill(
      'Only here:\n- in the bicycle cellar\n- in the yard on the right',
    );
    const created = page.waitForResponse(
      (r) => r.url().endsWith('/house-rules') && r.request().method() === 'POST',
    );
    await byTestId(page, 'hr-save').click();
    const response = await created;
    expect(response.status()).toBe(201);
    const { id, fileName } = (await response.json()) as { id: number; fileName: string };
    await expect(byTestId(page, `house-rules-version-${id}`)).toContainText('current version');
    const sent = JSON.parse(response.request().postData() ?? '{}') as {
      sections: { title: string; text: string }[];
    };
    expect(sent.sections.map((s) => s.title)).toContain('Ruhezeiten im Lindenhof');
    expect(sent.sections.at(-1)).toEqual({
      title: 'Bicycles',
      text: 'Only here:\n- in the bicycle cellar\n- in the yard on the right',
    });

    try {
      const tenant = await (await browser.newContext()).newPage();
      await login(tenant, USERS.tenantA, '/portal');
      await portalNav(tenant, 'documents');
      await expect(tenant.getByText(fileName)).toBeVisible();
      await tenant.context().close();

      // Revising: the version opens with its edited text and is saved as a new version.
      await byTestId(page, `house-rules-revise-${id}`).click();
      await expect(byTestId(page, 'hr-section-title-1')).toHaveValue('Ruhezeiten im Lindenhof');
      await expect(page.locator('[data-testid^="hr-section-title-"]').last()).toHaveValue(
        'Bicycles',
      );
      const revised = page.waitForResponse(
        (r) => r.url().endsWith('/house-rules') && r.request().method() === 'POST',
      );
      await byTestId(page, 'hr-save').click();
      const second = (await (await revised).json()) as { id: number };
      await expect(byTestId(page, `house-rules-version-${second.id}`)).toContainText(
        'current version',
      );
      await expect(byTestId(page, `house-rules-version-${id}`)).toContainText('earlier version');
      await deleteNewest(page);
    } finally {
      // Back to the state before the test: delete the newest version again.
      await deleteNewest(page);
    }
  });
});
