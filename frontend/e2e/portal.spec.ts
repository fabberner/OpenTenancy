import { Page, expect, test } from '@playwright/test';

import { callApiJson } from './support/api';
import { chooseLetterTemplate } from './support/letters';
import { USERS, login } from './support/login';
import { openTab } from './support/tabs';
import { portalNav } from './support/portal-nav';

/**
 * Requirement 027: staff create an access code for a tenant, the tenant registers and redeems it, sees the lease
 * and a shared document, reports damage with a photo; staff see the report and answer, the tenant sees the answer.
 */
test.describe('tenant portal', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);
  /** A 1×1 PNG. */
  const png = Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==',
    'base64',
  );

  test('access code, registration, damage report with photo and an answer from the management', async ({
    page,
    browser,
  }) => {
    const stamp = Date.now();
    const title = `E2E Heizung kalt ${stamp}`;
    const fileName = `E2E-Hausordnung-${stamp}.pdf`;

    // Staff: Mia Schulz (tenant of M-000001, no email) gets an access code for a letter.
    await login(page, USERS.managerA, '/contacts');
    await byTestId(page, 'contact-search').fill('Schulz');
    await page.getByRole('row', { name: /Schulz, Mia/ }).click();
    await openTab(page, 'contact-tab-portal');
    const section = byTestId(page, 'portal-access-section');
    await expect(section).toBeVisible();
    // The section loads its state when the tab opens: wait for either action.
    await expect(
      byTestId(page, 'portal-code').or(byTestId(page, 'portal-deactivate')),
    ).toBeVisible();
    if (await byTestId(page, 'portal-deactivate').isVisible()) {
      // A previous run linked her already.
      await byTestId(page, 'portal-deactivate').click();
      await byTestId(page, 'confirm-ok').click();
    }
    await expect(byTestId(page, 'portal-invite')).toHaveCount(0);
    // The access code letter is written, downloaded and filed (requirement 150).
    const download = page.waitForEvent('download');
    await byTestId(page, 'portal-code').click();
    expect((await download).suggestedFilename()).toMatch(/Online-Portal.*\.pdf$/);
    await expect(byTestId(page, 'portal-letter-written')).toBeVisible();
    await expect(byTestId(page, 'portal-open-access')).toBeVisible();
    // The code stands only in the printed letter; the test takes a new one through the API instead.
    const contactId = /\/contacts\/(\d+)/.exec(page.url())![1];
    const { code } = await callApiJson<{ code: string }>(
      page,
      'POST',
      `/api/v1/contacts/${contactId}/portal/access-code`,
      {},
    );
    expect(code).toMatch(/^PM-[A-Z0-9]{4}-[A-Z0-9]{4}$/);

    // Staff share a document of the lease with the portal.
    await page.goto('/leases');
    await page.getByRole('row', { name: /M-000001/ }).click();
    await openTab(page, 'lease-tab-documents');
    await byTestId(page, 'document-add').click();
    await byTestId(page, 'document-file-input').setInputFiles({
      name: fileName,
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n'),
    });
    await byTestId(page, 'document-category').click();
    await byTestId(page, 'document-category-OTHER').click();
    await byTestId(page, 'document-upload').click();
    const documentRow = byTestId(page, 'document-table').getByRole('row', { name: fileName });
    await documentRow.locator('[data-testid^="document-portal-"]').click();
    await expect(documentRow.locator('[data-testid^="document-portal-"]')).toHaveAttribute(
      'aria-pressed',
      'true',
    );

    // Tenant: registers with Keycloak and redeems the code.
    const tenant = await (await browser.newContext()).newPage();
    await tenant.goto('/portal/join');
    await expect(tenant).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    await tenant.locator('#kc-registration a').click();
    await tenant.locator('#username').fill(`e2e-tenant-${stamp}`);
    await tenant.locator('#email').fill(`e2e-tenant-${stamp}@example.com`);
    await tenant.locator('#firstName').fill('Mia');
    await tenant.locator('#lastName').fill('Schulz');
    await tenant.locator('#password').fill('password');
    await tenant.locator('#password-confirm').fill('password');
    // Enter submits the Keycloak form in every browser (see support/login.ts).
    await tenant.locator('#password-confirm').press('Enter');

    await byTestId(tenant, 'portal-join-code').fill(code.toLowerCase());
    await byTestId(tenant, 'portal-join-check').click();
    await expect(byTestId(tenant, 'portal-join-organization')).toContainText(
      'Demo Property Management A',
    );
    await byTestId(tenant, 'portal-join-accept').click();

    // The portal shows the lease and the shared document; the staff navigation is not there.
    // The greeting uses the name of the login, first name first.
    await expect(byTestId(tenant, 'portal-greeting')).toContainText('Mia Schulz');
    await expect(byTestId(tenant, 'portal-lease')).toContainText('Wohnanlage Lindenhof');
    await expect(byTestId(tenant, 'nav-properties')).toHaveCount(0);
    await portalNav(tenant, 'documents');
    await expect(tenant.getByText(fileName)).toBeVisible();

    // Damage report with a photo.
    await portalNav(tenant, 'tickets');
    await byTestId(tenant, 'portal-report').click();
    await byTestId(tenant, 'portal-report-title').fill(title);
    await byTestId(tenant, 'portal-report-description').fill('Alle Heizkörper bleiben kalt.');
    await byTestId(tenant, 'portal-report-urgent').click();
    await byTestId(tenant, 'portal-report-photos').setInputFiles({
      name: 'heizung.png',
      mimeType: 'image/png',
      buffer: png,
    });
    await byTestId(tenant, 'portal-report-submit').click();
    await expect(byTestId(tenant, 'portal-ticket-title')).toHaveText(title);
    await expect(byTestId(tenant, 'portal-ticket-status')).toContainText('Received');
    await expect(tenant.locator('img.photo')).toHaveCount(1);
    const ticketUrl = tenant.url();

    // Staff: the report is a ticket from the portal; they answer visibly for the reporter.
    await page.goto('/tickets');
    await byTestId(page, 'ticket-search').fill(title);
    await page
      .getByRole('row', { name: new RegExp(title) })
      .getByRole('link')
      .click();
    await expect(byTestId(page, 'ticket-source-portal')).toBeVisible();
    await byTestId(page, 'ticket-comment').fill('Wir haben den Heizungsbauer beauftragt.');
    await byTestId(page, 'ticket-comment-visible').click();
    await byTestId(page, 'ticket-comment-save').click();
    await expect(byTestId(page, 'ticket-event-visible')).toBeVisible();

    // Tenant: sees the answer.
    await tenant.goto(ticketUrl);
    await expect(tenant.getByText('Wir haben den Heizungsbauer beauftragt.')).toBeVisible();
    await expect(tenant.getByText('Your management')).toBeVisible();
  });

  test('a letter by post appears under "Letters" in the portal, not with the setting off (requirement 136)', async ({
    page,
    browser,
  }) => {
    const stamp = Date.now();
    const shown = `E2E Portalbrief ${stamp}`;
    const hidden = `E2E Ohne Portal ${stamp}`;

    /** The manager writes a letter to the tenants of M-000001 and creates its PDF (sent by post). */
    async function writeLetter(subject: string): Promise<void> {
      await page.goto('/leases');
      await byTestId(page, 'lease-search').fill('M-000001');
      await page.getByRole('row', { name: /M-000001/ }).click();
      await byTestId(page, 'lease-write-letter').click();
      await chooseLetterTemplate(page, 'Schreiben an Mieter');
      await byTestId(page, 'letter-subject').fill(subject);
      const written = page.waitForResponse(
        (r) => r.url().endsWith('/api/v1/letters') && r.request().method() === 'POST',
      );
      await byTestId(page, 'letter-pdf').click();
      expect((await written).status()).toBe(201);
    }

    /** The administrator switches "Show letters in the portal" in the organization settings. */
    async function lettersInPortal(on: boolean): Promise<void> {
      const admin = await (await browser.newContext()).newPage();
      await login(admin, USERS.adminA, '/settings');
      const box = byTestId(admin, 'organization-letters-in-portal').locator('input');
      await expect(box).toBeVisible();
      if ((await box.isChecked()) !== on) {
        await box.click();
        const saved = admin.waitForResponse(
          (r) => r.url().endsWith('/api/v1/organization') && r.request().method() === 'PUT',
        );
        await byTestId(admin, 'save').click();
        expect((await saved).status()).toBe(200);
      }
      await admin.context().close();
    }

    await login(page, USERS.managerA, '/');
    await writeLetter(shown);
    const tenant = await (await browser.newContext()).newPage();
    await login(tenant, USERS.tenantA, '/portal/documents');
    await expect(byTestId(tenant, 'portal-documents-LETTER')).toBeVisible();
    await expect(tenant.getByTestId('portal-document').filter({ hasText: shown })).toBeVisible();

    try {
      await lettersInPortal(false);
      await writeLetter(hidden);
      await tenant.reload();
      await expect(tenant.getByTestId('portal-document').filter({ hasText: shown })).toBeVisible();
      await expect(tenant.getByTestId('portal-document').filter({ hasText: hidden })).toHaveCount(
        0,
      );
    } finally {
      await lettersInPortal(true);
    }
  });
});
