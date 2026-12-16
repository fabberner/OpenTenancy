import { Page, expect } from '@playwright/test';

/** Demo users from infra/keycloak/realm-opentenancy.json. */
export const USERS = {
  adminA: { username: 'admin.a', password: 'password', displayName: 'Alice Admin' },
  managerA: { username: 'manager.a', password: 'password', displayName: 'Mia Manager' },
  clerkA: { username: 'clerk.a', password: 'password', displayName: 'Clara Clerk' },
  accountantA: { username: 'accountant.a', password: 'password', displayName: 'Anton Accountant' },
  readerA: { username: 'reader.a', password: 'password', displayName: 'Rita Reader' },
  adminB: { username: 'admin.b', password: 'password', displayName: 'Bob Admin' },
  tenantA: { username: 'tenant.a', password: 'password', displayName: 'Jonas Schulz' },
  ownerA: { username: 'owner.a', password: 'password', displayName: 'Olivia Ahorn' },
} as const;

/** Opens the app, logs in on the Keycloak login page and waits for the app shell. */
export async function login(
  page: Page,
  user: (typeof USERS)[keyof typeof USERS] = USERS.adminA,
  path = '/',
): Promise<void> {
  await page.goto(path);
  await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#username').fill(user.username);
  await page.locator('#password').fill(user.password);
  // Enter submits the form the same way in every browser (requirement 090).
  await page.locator('#password').press('Enter');
  await expect(page.getByTestId('user-name')).toHaveText(user.displayName);
  // After the code exchange the OIDC library goes to "/" and then to the requested page; wait for it, or a click of
  // the test may be undone by that navigation (slower browsers such as WebKit, requirement 090).
  const requested = new URL(path, 'http://host').pathname;
  // Some routes redirect further, e.g. /reports to /reports/letting.
  await page.waitForURL((url) => url.pathname.startsWith(requested), { timeout: 30_000 });
}
