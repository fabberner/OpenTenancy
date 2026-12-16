import { authConfig } from './auth.config';

describe('authConfig', () => {
  const config = authConfig('https://login.example.org/realms/ot', 'http://localhost:4200');

  it('uses the authority from the runtime configuration', () => {
    expect(config.authority).toBe('https://login.example.org/realms/ot');
  });

  it('uses the authorization code flow with the public frontend client', () => {
    expect(config.responseType).toBe('code');
    expect(config.clientId).toBe('ot-frontend');
    expect(config.redirectUrl).toBe('http://localhost:4200');
  });

  it('asks Keycloak for the language of the user (requirement 087)', () => {
    const german = authConfig('https://login.example.org/realms/ot', 'http://localhost:4200', 'de');
    expect(german.customParamsAuthRequest).toEqual({ ui_locales: 'de' });
  });

  it('sends the access token only to the own API', () => {
    expect(config.secureRoutes).toEqual(['/api/']);
  });
});
