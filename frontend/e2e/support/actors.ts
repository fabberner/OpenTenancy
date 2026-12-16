import { Browser, Page, expect } from '@playwright/test';

import { noTourState } from './no-tour';
import { USERS, login } from './login';

/**
 * The people of an E2E scenario (requirement 162): every user works in a browser context of their own, as on their
 * own computer, so sessions never mix.
 */
export interface Actor {
  readonly page: Page;
  readonly name: string;
  close(): Promise<void>;
}

function baseUrl(): string {
  return process.env['E2E_BASE_URL'] ?? 'http://localhost:4200';
}

async function newPage(browser: Browser): Promise<Page> {
  const context = await browser.newContext({
    baseURL: baseUrl(),
    storageState: noTourState(baseUrl()),
    serviceWorkers: 'block',
  });
  return context.newPage();
}

/** A demo user, logged in on the given page. */
export async function openActor(
  browser: Browser,
  user: (typeof USERS)[keyof typeof USERS],
  path = '/',
): Promise<Actor> {
  const page = await newPage(browser);
  await login(page, user, path);
  return { page, name: user.username, close: () => page.context().close() };
}

/**
 * A new portal user: registers with Keycloak, as a tenant or owner does with the access letter, and redeems the
 * access code. The username is unique per run; the caller deletes it afterwards (keycloak-admin.ts).
 */
export async function registerPortalUser(
  browser: Browser,
  user: { username: string; firstName: string; lastName: string },
  code: string,
  organization: string,
): Promise<Actor> {
  const page = await newPage(browser);
  await page.goto('/portal/join');
  await expect(page).toHaveURL(/\/realms\/opentenancy\/protocol\/openid-connect\/auth/);
  await page.locator('#kc-registration a').click();
  await page.locator('#username').fill(user.username);
  await page.locator('#email').fill(`${user.username}@example.com`);
  await page.locator('#firstName').fill(user.firstName);
  await page.locator('#lastName').fill(user.lastName);
  await page.locator('#password').fill('password');
  await page.locator('#password-confirm').fill('password');
  // Enter submits the Keycloak form in every browser (see login.ts).
  await page.locator('#password-confirm').press('Enter');

  await page.getByTestId('portal-join-code').fill(code);
  await page.getByTestId('portal-join-check').click();
  await expect(page.getByTestId('portal-join-organization')).toContainText(organization);
  await page.getByTestId('portal-join-accept').click();
  await expect(page.getByTestId('portal-greeting')).toContainText(
    `${user.firstName} ${user.lastName}`,
  );
  return { page, name: user.username, close: () => page.context().close() };
}
