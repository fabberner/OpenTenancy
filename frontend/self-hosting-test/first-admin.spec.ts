import { APIRequestContext, Page, expect, test } from '@playwright/test';

const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:18025';
const LINK = process.env['OT_INVITATION_LINK'] ?? '';
const EMAIL = process.env['OT_ADMIN_EMAIL'] ?? 'chef@example.com';
const ORGANIZATION = process.env['OT_ORGANIZATION'] ?? 'Hausverwaltung Installationstest';

/** The first link of the newest email to the address whose text matches the pattern. */
async function mailLink(request: APIRequestContext, pattern: RegExp): Promise<string | null> {
  const search = await request.get(`${MAILPIT}/api/v1/search`, {
    params: { query: `to:"${EMAIL}"` },
  });
  const { messages } = (await search.json()) as { messages: { ID: string }[] };
  for (const { ID } of messages) {
    const message = await request.get(`${MAILPIT}/api/v1/message/${ID}`);
    const { Text } = (await message.json()) as { Text: string };
    const match = pattern.exec(Text);
    if (match) {
      return match[0];
    }
  }
  return null;
}

/** Password policy of the production realm: a short password is refused, one with 12 characters is taken. */
async function setPassword(page: Page, password: string, confirmation: string): Promise<void> {
  await page.locator(password).fill('short-pass');
  await page.locator(confirmation).fill('short-pass');
  await page.locator('[type="submit"]').click();
  await expect(page.getByText(/minimum length 12|Mindestlänge 12/)).toBeVisible();
  await page.locator(password).fill('ein-langes-Passwort-2026');
  await page.locator(confirmation).fill('ein-langes-Passwort-2026');
  await page.locator('[type="submit"]').click();
}

/** Requirement 081: the first administrator of a new installation registers and accepts the invitation. */
test('the first administrator registers, verifies the email and joins the empty organization', async ({
  page,
  request,
}) => {
  expect(LINK, 'OT_INVITATION_LINK from setup.sh').toContain('/invitation?token=');
  // The invitation was sent by email as well.
  await expect
    .poll(() => mailLink(request, /https:\/\/\S+\/invitation\?token=[A-Za-z0-9_-]+/), {
      timeout: 120_000,
    })
    .toBe(LINK);

  await page.goto(LINK);
  await expect(page).toHaveURL(/\/auth\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#kc-registration a').click();
  await page.locator('#username').fill('chef');
  await page.locator('#email').fill(EMAIL);
  await page.locator('#firstName').fill('Clara');
  await page.locator('#lastName').fill('Chefin');
  // Keycloak asks for the password in the registration form or, after the email verification, on its own page.
  const registrationPassword = await page.locator('#password').isVisible();
  if (registrationPassword) {
    await setPassword(page, '#password', '#password-confirm');
  } else {
    await page.locator('[type="submit"]').click();
  }

  // Email verification (production realm).
  await expect
    .poll(() => mailLink(request, /https:\/\/\S+\/login-actions\/action-token\?\S+/), {
      timeout: 60_000,
    })
    .not.toBeNull();
  const verification = (await mailLink(
    request,
    /https:\/\/\S+\/login-actions\/action-token\?\S+/,
  ))!;
  await page.goto(verification);
  const proceed = page.getByRole('link', { name: /proceed|weiter/i });
  if (await proceed.isVisible({ timeout: 5_000 }).catch(() => false)) {
    await proceed.click();
  }
  if (!registrationPassword) {
    await setPassword(page, '#password-new', '#password-confirm');
  }

  await expect(page.getByTestId('invitation-organization')).toContainText(ORGANIZATION);
  const accepted = page.waitForResponse((r) => r.url().endsWith('/api/v1/invitations/acceptance'));
  await page.getByTestId('invitation-accept').click();
  expect((await accepted).status()).toBeLessThan(300);
  await expect(page.getByTestId('user-name')).toHaveText('Clara Chefin');

  // An empty organization with the default cost types and the administrator's permissions.
  await page.goto('/properties');
  await expect(page.getByTestId('property-create')).toBeVisible();
  await page.goto('/settings');
  // Requirement 109: the settings as tabs; the administrator sees "Users & access".
  await expect(page.getByTestId('settings-tab-users')).toBeVisible();
  await page.getByTestId('settings-tab-lists').click();
  await page.getByTestId('settings-page-cost-types').click();
  await expect(page.getByRole('row').nth(5)).toBeVisible();
});
