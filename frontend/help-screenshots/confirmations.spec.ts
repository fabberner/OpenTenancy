import { expect, test } from '@playwright/test';

import { USERS, login } from '../e2e/support/login';
import { textPdf } from '../e2e/support/text-pdf';
import { forEachLanguage, openDialog, settle, shoot } from './support/shoot';

/**
 * Screenshots of the chapter "Confirmation by link" (requirement 185): the dialog on Jonas Schulz's lease, the page
 * of the link on a phone and the section with the confirmed answer.
 */
forEachLanguage((language) => {
  test('confirmations', async ({ page }) => {
    const request = page.waitForRequest(
      (r) => r.url().includes('/api/v1/') && !!r.headers()['authorization'],
    );
    await login(page, USERS.managerA, '/leases');
    const auth = (await request).headers()['authorization'];
    // One lease per language, so each picture shows only its own request.
    const leases = await (
      await page.request.get('/api/v1/leases?size=50', {
        headers: { authorization: auth },
      })
    ).json();
    const active = (leases.items as { id: number; status: string }[]).filter(
      (l) => l.status === 'ACTIVE',
    );
    const lease = active[language === 'de' ? 0 : 1];
    const details = (await (
      await page.request.get(`/api/v1/leases/${lease.id}`, { headers: { authorization: auth } })
    ).json()) as { parties: { contactName: string; role: string }[] };
    const tenantName = details.parties
      .find((p) => p.role === 'TENANT')!
      .contactName.split(', ')
      .reverse()
      .join(' ');
    const fileName = language === 'de' ? 'Uebergabeprotokoll Einzug.pdf' : 'Move-in protocol.pdf';
    const upload = await page.request.post(`/api/v1/leases/${lease.id}/documents`, {
      headers: { authorization: auth },
      multipart: {
        file: textPdf(fileName, [
          language === 'de' ? 'Uebergabeprotokoll Einzug WE 01' : 'Move-in protocol WE 01',
        ]),
        category: 'PROTOCOL',
      },
    });
    expect(upload.status()).toBe(201);
    const document = (await upload.json()) as { id: number };

    await page.goto(`/leases/${lease.id}?tab=documents`);
    const dialog = await openDialog(page, page.getByTestId('confirmation-new'));
    await page.getByTestId('confirmation-document').click();
    await page.locator('mat-option').filter({ hasText: fileName }).first().click();
    await page
      .getByTestId('confirmation-message')
      .fill(
        language === 'de'
          ? 'Bitte bestätigen Sie das Protokoll der Übergabe.'
          : 'Please confirm the protocol of the handover.',
      );
    await shoot(page, language, 'confirmations', 'dialog', { area: dialog });
    const sent = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/confirmations') && r.request().method() === 'POST',
    );
    await page.getByTestId('confirmation-send').click();
    const created = (await (await sent).json()) as {
      documentId: number;
      recipients: { id: number; link: string }[];
    };
    expect(created.documentId).toBe(document.id);

    // The page of the link on a phone.
    const tenant = await page.context().newPage();
    await tenant.setViewportSize({ width: 390, height: 844 });
    await tenant.goto(new URL(created.recipients[0].link).pathname);
    await expect(tenant.getByTestId('public-confirmation-statement')).toBeVisible();
    await tenant.getByTestId('public-confirmation-name').fill(tenantName);
    await tenant.getByTestId('public-confirmation-accept').locator('input').check();
    await settle(tenant);
    await shoot(tenant, language, 'confirmations', 'page');
    await tenant.getByTestId('public-confirmation-confirm').click();
    await expect(tenant.getByTestId('public-confirmation-closed')).toBeVisible();
    await tenant.close();

    await page.reload();
    const section = page.getByTestId('confirmation-section');
    await expect(
      section.getByTestId(`confirmation-result-${created.recipients[0].id}`),
    ).toBeVisible();
    await shoot(page, language, 'confirmations', 'section', { area: section });
  });
});
