import { OpenIdConfiguration } from 'angular-auth-oidc-client';

import { initialLanguage } from '../i18n/languages';

/**
 * OIDC Authorization Code flow with PKCE against Keycloak (ADR-003). The authority (Keycloak realm
 * URL) comes from the runtime configuration.
 */
export function authConfig(
  authority: string,
  origin: string = globalThis.location.origin,
  language: string = initialLanguage(),
): OpenIdConfiguration {
  return {
    authority,
    clientId: 'ot-frontend',
    redirectUrl: origin,
    // A page that says the user is logged out (and why), instead of the login page at once (requirement 113).
    postLogoutRedirectUri: `${origin}/signed-out`,
    scope: 'openid profile',
    responseType: 'code',
    silentRenew: true,
    useRefreshToken: true,
    renewTimeBeforeTokenExpiresInSeconds: 30,
    // The access token is attached only to requests to our own API.
    secureRoutes: ['/api/'],
    ignoreNonceAfterRefresh: true,
    // The Keycloak pages in the language of the user (requirement 087). Keycloak also uses it for the emails it
    // sends during that login (password reset, verification), unless the user picked a language on its page.
    customParamsAuthRequest: { ui_locales: language },
  };
}
