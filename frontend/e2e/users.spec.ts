import { APIRequestContext, Page, expect, test } from '@playwright/test';

import { USERS, login } from './support/login';

/** Mailpit catches all emails of the local stack (infra/docker-compose.yml, ADR-014). */
const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

/** The invitation link of the newest email to this address (requirement 022). */
async function invitationLink(request: APIRequestContext, email: string): Promise<string | null> {
  const search = await request.get(`${MAILPIT}/api/v1/search`, {
    params: { query: `to:"${email}"` },
  });
  const { messages } = (await search.json()) as { messages: { ID: string }[] };
  if (messages.length === 0) {
    return null;
  }
  const message = await request.get(`${MAILPIT}/api/v1/message/${messages[0].ID}`);
  const { Text } = (await message.json()) as { Text: string };
  return /\/invitation\?token=[A-Za-z0-9_-]+/.exec(Text)?.[0] ?? null;
}

/** Requirement 022: user administration, invitations and the clerk's permissions. */
test.describe('users and roles', () => {
  const byTestId = (page: Page, id: string) => page.getByTestId(id);

  test('admin invites a colleague, who registers, joins as clerk and approves nothing', async ({
    page,
    request,
    browser,
  }) => {
    const stamp = Date.now();
    const email = `e2e-clerk-${stamp}@example.com`;

    await login(page, USERS.adminA, '/settings');
    await byTestId(page, 'settings-tab-users').click();
    await expect(byTestId(page, 'user-table')).toContainText('Clara Clerk');
    await byTestId(page, 'user-invite').click();
    await byTestId(page, 'invite-email').fill(email);
    const invited = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/invitations') && r.request().method() === 'POST',
    );
    await byTestId(page, 'user-roles-save').click();
    expect((await invited).status()).toBe(201);
    await expect(byTestId(page, 'invitation-table')).toContainText(email);

    // The outbox job sends the invitation within seconds.
    await expect.poll(() => invitationLink(request, email), { timeout: 45_000 }).not.toBeNull();
    const link = (await invitationLink(request, email))!;

    // The colleague opens the link in their own browser and registers with Keycloak.
    const colleague = await (await browser.newContext()).newPage();
    await colleague.goto(link);
    await expect(colleague).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
    await colleague.locator('#kc-registration a').click();
    await colleague.locator('#username').fill(`e2e-clerk-${stamp}`);
    await colleague.locator('#email').fill(email);
    await colleague.locator('#firstName').fill('Erik');
    await colleague.locator('#lastName').fill('Einsteiger');
    await colleague.locator('#password').fill('password');
    await colleague.locator('#password-confirm').fill('password');
    // Enter submits the Keycloak form in every browser (see support/login.ts).
    await colleague.locator('#password-confirm').press('Enter');

    await expect(byTestId(colleague, 'invitation-organization')).toContainText(
      'Demo Property Management A',
    );
    // The name in the toolbar comes from the token and shows before the acceptance is stored: wait for the response,
    // or the navigation below can cancel the acceptance.
    const accepted = colleague.waitForResponse(
      (r) => r.url().endsWith('/api/v1/invitations/acceptance') && r.request().method() === 'POST',
    );
    await byTestId(colleague, 'invitation-accept').click();
    expect((await accepted).ok()).toBe(true);
    await expect(byTestId(colleague, 'user-name')).toHaveText('Erik Einsteiger');

    // Clerks change master data, but neither administer users nor approve.
    await colleague.goto('/properties');
    await expect(byTestId(colleague, 'property-create')).toBeVisible();
    await colleague.goto('/settings');
    await expect(byTestId(colleague, 'settings-tab-lists')).toBeVisible();
    await expect(byTestId(colleague, 'settings-tab-users')).toHaveCount(0);
    await colleague.goto('/accounting/statements');
    await expect(byTestId(colleague, 'run-add')).toBeVisible();

    // The administrator sees the new member with the clerk role.
    await page.reload();
    await expect(byTestId(page, 'user-table')).toContainText('Erik Einsteiger');
    await expect(byTestId(page, 'invitation-table').getByText(email)).toHaveCount(0);
  });
  test('admin invites the partner of a small company with all roles (requirement 077)', async ({
    page,
  }) => {
    const email = `e2e-all-${Date.now()}@example.com`;
    await login(page, USERS.adminA, '/settings/users');
    await byTestId(page, 'user-invite').click();
    await byTestId(page, 'invite-email').fill(email);
    await byTestId(page, 'role-ALL').click();
    const invited = page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/invitations') && r.request().method() === 'POST',
    );
    await byTestId(page, 'user-roles-save').click();
    const response = await invited;
    expect(response.status()).toBe(201);
    expect(response.request().postDataJSON().roles).toEqual([
      'ADMIN',
      'MANAGER',
      'CLERK',
      'ACCOUNTANT',
    ]);
    const row = byTestId(page, 'invitation-table').getByRole('row', { name: new RegExp(email) });
    await expect(row).toContainText('All roles');

    // Withdraw it again.
    await row.locator('[data-testid^="invitation-withdraw-"]').click();
    await byTestId(page, 'confirm-ok').click();
    await expect(byTestId(page, 'invitation-table').getByText(email)).toHaveCount(0);
  });
});
