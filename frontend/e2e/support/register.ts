import { Page, expect } from '@playwright/test';

const MAILPIT = process.env['MAILPIT_URL'] ?? 'http://localhost:8025';

/** The link in the newest email of the login (Keycloak) to the address, or null if none arrived yet. */
async function confirmationLink(page: Page, email: string): Promise<string | null> {
  const query = encodeURIComponent(`to:"${email}"`);
  const found = await page.request.get(`${MAILPIT}/api/v1/search?query=${query}`);
  for (const { ID } of ((await found.json()) as { messages: { ID: string }[] }).messages) {
    const message = await page.request.get(`${MAILPIT}/api/v1/message/${ID}`);
    const { Text } = (await message.json()) as { Text: string };
    const link = /https?:\/\/\S+\/login-actions\/action-token\S+/.exec(Text);
    if (link) {
      return link[0];
    }
  }
  return null;
}

/** Registers on the open login page and confirms the email address with the link of the email, as new users do. */
export async function register(
  page: Page,
  user: { username: string; email: string; firstName: string; lastName: string },
): Promise<void> {
  await page.locator('#kc-registration a').click();
  await page.locator('#username').fill(user.username);
  await page.locator('#email').fill(user.email);
  await page.locator('#firstName').fill(user.firstName);
  await page.locator('#lastName').fill(user.lastName);
  // Enter submits the Keycloak form in every browser (see login.ts).
  await page.locator('#lastName').press('Enter');

  // The password is chosen after the address was confirmed.
  await expect.poll(() => confirmationLink(page, user.email), { timeout: 30_000 }).not.toBeNull();
  await page.goto((await confirmationLink(page, user.email))!);
  await page.locator('#password-new').fill('password');
  await page.locator('#password-confirm').fill('password');
  await page.locator('#password-confirm').press('Enter');
}
