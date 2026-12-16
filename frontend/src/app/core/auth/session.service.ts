import { Injectable, PendingTasks, inject, signal } from '@angular/core';

import { Api } from '../../api/api';
import { getMe } from '../../api/fn/me/get-me';
import { getPortalMe } from '../../api/fn/portal/get-portal-me';

/** State of the interactive tour (requirement 052). */
export type TourState = 'NEW' | 'POSTPONED' | 'SEEN';

/** Staff of an organization, a tenant or owner in the portal (ADR-019), or a login without either. */
export type SessionKind = 'staff' | 'portal' | 'none';

/** What a portal user is: tenant, owner or both (one login can be both, decision 89). */
export type PortalRole = 'TENANT' | 'OWNER' | 'TENANT_AND_OWNER';

/**
 * Decides once per page load whether the login is staff (GET /api/v1/me) or a portal user (GET /api/v1/portal/me):
 * the shell shows the staff navigation or the portal accordingly. A login without either sees the pages that work
 * without organization (invitations).
 */
@Injectable({ providedIn: 'root' })
export class SessionService {
  private readonly api = inject(Api);
  private readonly pendingTasks = inject(PendingTasks);
  private readonly current = signal<SessionKind | null>(null);
  private loading: Promise<SessionKind> | null = null;

  private readonly portalRoleState = signal<PortalRole | null>(null);
  private readonly tourState = signal<TourState | null>(null);
  private readonly languageState = signal<string | null>(null);
  private readonly organizationLanguageState = signal<string | null>(null);
  private readonly sessionTimeoutState = signal<number | null>(null);
  private readonly colourSchemeState = signal<string | null>(null);
  private readonly setupPendingState = signal(false);
  /** An administrator of an organization that has not finished the setup assistant (requirement 154). */
  readonly setupPending = this.setupPendingState.asReadonly();

  setSetupPending(pending: boolean): void {
    this.setupPendingState.set(pending);
  }

  /** The kind of the session; null while it is being determined. */
  readonly kind = this.current.asReadonly();
  /** For portal sessions whether the user is tenant, owner or both; null otherwise. */
  readonly portalRole = this.portalRoleState.asReadonly();
  /** Whether the user has seen the interactive tour (requirement 052); null until known. */
  readonly tour = this.tourState.asReadonly();
  /** Where the start tour was ended, to continue there (requirement 140); null when finished or not started. */
  private readonly tourProgressState = signal<string | null>(null);
  readonly tourProgress = this.tourProgressState.asReadonly();

  setTourProgress(progress: string | null): void {
    this.tourProgressState.set(progress);
  }
  /** The UI language the login chose (requirement 087); null until known, without session or without a choice. */
  readonly language = this.languageState.asReadonly();
  /** The language of the organization, the default without a choice; null until known or without session. */
  readonly organizationLanguage = this.organizationLanguageState.asReadonly();
  /** Minutes without activity until the automatic logout (requirement 113); null until known or without session. */
  readonly sessionTimeoutMinutes = this.sessionTimeoutState.asReadonly();
  /** The colour scheme of the organization (requirement 126); null until known or without session. */
  readonly colourScheme = this.colourSchemeState.asReadonly();

  /** After an administrator chose another scheme (requirement 126): applies at once. */
  setColourScheme(scheme: string): void {
    this.colourSchemeState.set(scheme);
  }

  /** Determines the kind (once) and returns it. */
  load(): Promise<SessionKind> {
    if (!this.loading) {
      // A pending task, so the application is not stable (and tests wait) until the kind is known.
      const done = this.pendingTasks.add();
      this.loading = this.determine()
        .then((kind) => {
          this.current.set(kind);
          return kind;
        })
        .finally(done);
    }
    return this.loading;
  }

  private async determine(): Promise<SessionKind> {
    try {
      const me = await this.api.invoke(getMe);
      this.tourState.set(me.tour ?? null);
      this.tourProgressState.set(me.tourProgress ?? null);
      this.languageState.set(me.language ?? null);
      this.organizationLanguageState.set(me.organizationLanguage);
      this.sessionTimeoutState.set(me.sessionTimeoutMinutes);
      this.colourSchemeState.set(me.colourScheme);
      this.setupPendingState.set(me.setupPending);
      return 'staff';
    } catch {
      try {
        const me = await this.api.invoke(getPortalMe);
        this.tourState.set(me.tour ?? null);
        this.languageState.set(me.language ?? null);
        this.organizationLanguageState.set(me.organizationLanguage);
        this.sessionTimeoutState.set(me.sessionTimeoutMinutes);
        this.colourSchemeState.set(me.colourScheme);
        this.portalRoleState.set(
          me.tenant && me.owner ? 'TENANT_AND_OWNER' : me.owner ? 'OWNER' : 'TENANT',
        );
        return 'portal';
      } catch {
        return 'none';
      }
    }
  }
}
