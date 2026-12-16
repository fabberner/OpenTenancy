import { createHmac, randomUUID } from 'node:crypto';

import { Page, expect, test } from '@playwright/test';

import { createKeycloakUser, deleteKeycloakUsers } from './support/keycloak-admin';

/**
 * Requirement 223 (gap L63, decision 645): Enter submits every page of the login – the login itself, "Update password"
 * (first login of an invited user), setting up an authenticator app and the one-time code – in every browser. Only
 * the keyboard is used, no clicks. The portal logs in on the same pages of the same realm.
 */
const KEYCLOAK = /\/realms\/opentenancy\//;

/** RFC 4648 base32 as Keycloak shows the secret (groups of four, upper case). */
function base32(secret: string): Buffer {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = '';
  for (const char of secret.replace(/[\s=]/g, '').toUpperCase()) {
    bits += alphabet.indexOf(char).toString(2).padStart(5, '0');
  }
  const bytes = bits.match(/.{8}/g) ?? [];
  return Buffer.from(bytes.map((byte) => parseInt(byte, 2)));
}

/** The one-time code of Keycloak's default policy (TOTP, HmacSHA1, 6 digits, 30 seconds). */
function oneTimeCode(secret: string, at = Date.now()): string {
  const counter = Buffer.alloc(8);
  counter.writeBigUInt64BE(BigInt(Math.floor(at / 30_000)));
  const hmac = createHmac('sha1', base32(secret)).update(counter).digest();
  const offset = hmac[hmac.length - 1] & 0x0f;
  const value = (hmac.readUInt32BE(offset) & 0x7fffffff) % 1_000_000;
  return value.toString().padStart(6, '0');
}

async function logIn(page: Page, username: string, password: string): Promise<void> {
  await page.goto('/');
  await expect(page).toHaveURL(/\/protocol\/openid-connect\/auth/);
  await page.locator('#username').fill(username);
  await page.locator('#password').fill(password);
  await page.locator('#password').press('Enter');
}

test.describe('Enter on the login pages @core', () => {
  test('submits the login, "Update password", the authenticator setup and the one-time code', async ({
    page,
  }) => {
    const username = `enter-${randomUUID().slice(0, 8)}`;
    await createKeycloakUser({
      username,
      password: 'First-password-1',
      requiredActions: ['UPDATE_PASSWORD', 'CONFIGURE_TOTP'],
    });
    try {
      await logIn(page, username, 'First-password-1');
      let secret = '';
      // Keycloak decides the order of the two required actions.
      for (let step = 0; step < 2; step++) {
        const newPassword = page.locator('#password-new');
        const setupCode = page.locator('#totp');
        await expect(newPassword.or(setupCode)).toBeVisible();
        if (await newPassword.isVisible()) {
          await newPassword.fill('Second-password-2');
          await page.locator('#password-confirm').fill('Second-password-2');
          await page.locator('#password-confirm').press('Enter');
          await expect(newPassword).toBeHidden();
        } else {
          // The secret as text ("Unable to scan?"), opened by its address instead of a click.
          const manual = await page.locator('#mode-manual').getAttribute('href');
          await page.goto(new URL(manual!, page.url()).toString());
          secret = (await page.locator('#kc-totp-secret-key').innerText()).trim();
          await page.locator('#totp').fill(oneTimeCode(secret));
          await page.locator('#totp').press('Enter');
          await expect(page.locator('#totp')).toBeHidden();
        }
      }
      // Back in the application (the user belongs to no organization).
      await expect(page).not.toHaveURL(KEYCLOAK, { timeout: 30_000 });
      expect(secret).not.toBe('');

      // A new login asks for the one-time code; the code of the next period, so it is not the one used above.
      await page.context().clearCookies();
      await page.evaluate(() => {
        localStorage.clear();
        sessionStorage.clear();
      });
      await logIn(page, username, 'Second-password-2');
      await page.locator('#otp').fill(oneTimeCode(secret, Date.now() + 30_000));
      await page.locator('#otp').press('Enter');
      await expect(page).not.toHaveURL(KEYCLOAK, { timeout: 30_000 });
    } finally {
      await deleteKeycloakUsers([username]);
    }
  });
});
