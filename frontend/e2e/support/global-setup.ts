const KEYCLOAK_REALM = 'http://localhost:8180/realms/opentenancy';

/** Fails fast with a clear message if Keycloak (Docker Compose) is not running. */
export default async function globalSetup(): Promise<void> {
  try {
    const response = await fetch(`${KEYCLOAK_REALM}/.well-known/openid-configuration`);
    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }
  } catch (error) {
    throw new Error(
      `Keycloak is not reachable at ${KEYCLOAK_REALM} (${String(error)}). ` +
        'Start it with: docker compose -f infra/docker-compose.yml up -d keycloak',
      { cause: error },
    );
  }
}
