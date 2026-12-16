/**
 * Keycloak admin API of the local dev realm (infra/docker-compose.yml), for the clean-up of E2E scenarios
 * (requirement 162): portal users registered by a scenario are deleted again. Never used against an installation.
 */
const KEYCLOAK = process.env['E2E_KEYCLOAK_URL'] ?? 'http://localhost:8180';
const REALM = 'opentenancy';
const ADMIN = process.env['E2E_KEYCLOAK_ADMIN'] ?? 'admin';
const ADMIN_PASSWORD = process.env['E2E_KEYCLOAK_ADMIN_PASSWORD'] ?? 'admin_dev_only';

async function adminToken(): Promise<string> {
  const response = await fetch(`${KEYCLOAK}/realms/master/protocol/openid-connect/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'password',
      client_id: 'admin-cli',
      username: ADMIN,
      password: ADMIN_PASSWORD,
    }),
  });
  if (!response.ok) {
    throw new Error(`Keycloak admin login: ${response.status}`);
  }
  return ((await response.json()) as { access_token: string }).access_token;
}

/** Deletes the users with exactly these usernames; unknown names are ignored. */
export async function deleteKeycloakUsers(usernames: string[]): Promise<void> {
  if (usernames.length === 0) {
    return;
  }
  const token = await adminToken();
  const headers = { Authorization: `Bearer ${token}` };
  for (const username of usernames) {
    const found = await fetch(
      `${KEYCLOAK}/admin/realms/${REALM}/users?exact=true&username=${encodeURIComponent(username)}`,
      { headers },
    );
    for (const user of (await found.json()) as { id: string }[]) {
      await fetch(`${KEYCLOAK}/admin/realms/${REALM}/users/${user.id}`, {
        method: 'DELETE',
        headers,
      });
    }
  }
}

/**
 * Creates a user of the dev realm with a password and required actions (e.g. "Update password", "Set up an
 * authenticator app"), for the login pages themselves; the user belongs to no organization. Deleted afterwards with
 * deleteKeycloakUsers.
 */
export async function createKeycloakUser(user: {
  username: string;
  password: string;
  requiredActions?: string[];
}): Promise<void> {
  const token = await adminToken();
  const response = await fetch(`${KEYCLOAK}/admin/realms/${REALM}/users`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      username: user.username,
      email: `${user.username}@example.com`,
      firstName: 'Enter',
      lastName: 'Test',
      enabled: true,
      emailVerified: true,
      credentials: [{ type: 'password', value: user.password, temporary: false }],
      requiredActions: user.requiredActions ?? [],
    }),
  });
  if (response.status !== 201) {
    throw new Error(`Keycloak user ${user.username}: ${response.status}`);
  }
}
