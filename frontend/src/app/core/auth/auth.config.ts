import { OpenIdConfiguration } from 'angular-auth-oidc-client';

import { initialLanguage } from '../i18n/languages';
import { RuntimeConfig } from '../runtime-config';

/**
 * OIDC Authorization Code flow with PKCE against Keycloak (ADR-003). The authority (Keycloak realm
 * URL) comes from the runtime configuration.
 *
 * In the desktop app the backend is the OpenID provider (requirement 100): it issues no refresh token,
 * the access token lasts 12 hours and the ID token 30 minutes (decision 292). The login is not renewed
 * there: a renewal would fail when the ID token expires and drop the login (and with it the ID token the
 * logout needs) after half an hour.
 */
export function authConfig(
  authority: string,
  mode: RuntimeConfig['mode'] = 'server',
  origin: string = globalThis.location.origin,
  language: string = initialLanguage(),
): OpenIdConfiguration {
  const renew = mode === 'server';
  return {
    authority,
    clientId: 'ot-frontend',
    redirectUrl: origin,
    // A page that says the user is logged out (and why), instead of the login page at once (requirement 113).
    postLogoutRedirectUri: `${origin}/signed-out`,
    scope: 'openid profile',
    responseType: 'code',
    silentRenew: renew,
    useRefreshToken: renew,
    triggerRefreshWhenIdTokenExpired: renew,
    renewTimeBeforeTokenExpiresInSeconds: 30,
    // The access token is attached only to requests to our own API.
    secureRoutes: ['/api/'],
    ignoreNonceAfterRefresh: true,
    // The Keycloak pages in the language of the user (requirement 087). Keycloak also uses it for the emails it
    // sends during that login (password reset, verification), unless the user picked a language on its page.
    customParamsAuthRequest: { ui_locales: language },
  };
}
