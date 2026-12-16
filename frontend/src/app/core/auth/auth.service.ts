import { Injectable, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { map } from 'rxjs';

interface UserClaims {
  name?: string;
  preferred_username?: string;
}

/** Thin wrapper around the OIDC library so components do not depend on it directly. */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly oidc = inject(OidcSecurityService);

  private readonly claims = toSignal(
    this.oidc.userData$.pipe(map((result) => (result.userData ?? null) as UserClaims | null)),
    { initialValue: null },
  );

  /**
   * Whether there is a login. Known before the application starts (the login callback is processed in an app
   * initializer), so the shell is never drawn for a visitor who is redirected to Keycloak (requirement 086).
   */
  readonly authenticated = toSignal(
    this.oidc.isAuthenticated$.pipe(map((result) => result.isAuthenticated)),
    { initialValue: false },
  );

  /** Display name of the logged-in user, if known. */
  readonly displayName = computed(() => {
    const claims = this.claims();
    return claims?.name ?? claims?.preferred_username ?? null;
  });

  logout(): void {
    this.oidc.logoff().subscribe();
  }

  /** Forgets the login in this tab only, e.g. when another tab has already logged out (requirement 113). */
  logoutLocal(): void {
    this.oidc.logoffLocal();
  }
}
