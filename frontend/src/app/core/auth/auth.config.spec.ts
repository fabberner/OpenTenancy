import { authConfig } from './auth.config';

describe('authConfig', () => {
  const config = authConfig(
    'https://login.example.org/realms/ot',
    'server',
    'http://localhost:4200',
  );

  it('uses the authority from the runtime configuration', () => {
    expect(config.authority).toBe('https://login.example.org/realms/ot');
  });

  it('uses the authorization code flow with the public frontend client', () => {
    expect(config.responseType).toBe('code');
    expect(config.clientId).toBe('ot-frontend');
    expect(config.redirectUrl).toBe('http://localhost:4200');
  });

  it('asks Keycloak for the language of the user (requirement 087)', () => {
    const german = authConfig(
      'https://login.example.org/realms/ot',
      'server',
      'http://localhost:4200',
      'de',
    );
    expect(german.customParamsAuthRequest).toEqual({ ui_locales: 'de' });
  });

  it('sends the access token only to the own API', () => {
    expect(config.secureRoutes).toEqual(['/api/']);
  });

  it('renews the login at Keycloak with refresh tokens', () => {
    expect(config.silentRenew).toBe(true);
    expect(config.useRefreshToken).toBe(true);
    expect(config.triggerRefreshWhenIdTokenExpired).toBe(true);
  });

  it('keeps the 12-hour login of the desktop app without renewal (decision 292)', () => {
    // The backend issues no refresh token and an ID token for 30 minutes; a renewal would drop the login.
    const desktop = authConfig('http://127.0.0.1:59587', 'desktop', 'http://127.0.0.1:59587');
    expect(desktop.silentRenew).toBe(false);
    expect(desktop.useRefreshToken).toBe(false);
    expect(desktop.triggerRefreshWhenIdTokenExpired).toBe(false);
    expect(desktop.postLogoutRedirectUri).toBe('http://127.0.0.1:59587/signed-out');
  });
});
