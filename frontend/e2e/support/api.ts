import { Page } from '@playwright/test';

/**
 * Calls the API with the access token of the logged-in page (angular-auth-oidc-client keeps it in sessionStorage).
 * For test preparation only, e.g. resetting a state that an earlier run left behind.
 */
export async function callApi(
  page: Page,
  method: string,
  path: string,
  body?: unknown,
): Promise<number> {
  return page.evaluate(
    async ([verb, url, payload]) => {
      let token: string | undefined;
      for (let i = 0; i < sessionStorage.length; i++) {
        const value = sessionStorage.getItem(sessionStorage.key(i) ?? '') ?? '';
        const match = /"access_token":"([^"]+)"/.exec(value);
        if (match) {
          token = match[1];
        }
      }
      const response = await fetch(url as string, {
        method: verb as string,
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: payload === undefined ? undefined : JSON.stringify(payload),
      });
      return response.status;
    },
    [method, path, body] as const,
  );
}

/** As callApi, but returns the JSON body of a successful response (test preparation only). */
export async function callApiJson<T>(
  page: Page,
  method: string,
  path: string,
  body?: unknown,
): Promise<T> {
  return page.evaluate(
    async ([verb, url, payload]) => {
      let token: string | undefined;
      for (let i = 0; i < sessionStorage.length; i++) {
        const value = sessionStorage.getItem(sessionStorage.key(i) ?? '') ?? '';
        const match = /"access_token":"([^"]+)"/.exec(value);
        if (match) {
          token = match[1];
        }
      }
      const response = await fetch(url as string, {
        method: verb as string,
        headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
        body: payload === undefined ? undefined : JSON.stringify(payload),
      });
      if (!response.ok) {
        throw new Error(`${verb} ${url}: ${response.status}`);
      }
      return response.json();
    },
    [method, path, body] as const,
  ) as Promise<T>;
}
