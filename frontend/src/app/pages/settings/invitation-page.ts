import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, acceptInvitation, lookupInvitation } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { ROLES } from './user-roles-dialog';
import { Notice } from '../../core/layout/notice';

/** Leaves the app and loads it again, so the shell reads the new organization and permissions. */
export const reloadApp = {
  to(path: string): void {
    window.location.assign(path);
  },
};

/** The text for a refused acceptance (`users.invitation.*`). */
function refusal(code: string | undefined): 'alreadyMember' | 'otherEmail' | 'invalid' {
  switch (code) {
    case 'ALREADY_MEMBER':
      return 'alreadyMember';
    case 'INVITATION_OTHER_EMAIL':
      return 'otherEmail';
    default:
      return 'invalid';
  }
}

/**
 * Landing page of the invitation link (requirement 022): after login or registration the invited person sees the
 * organization and the roles and joins with one click. The token comes from the query string of the link.
 */
@Component({
  selector: 'ot-invitation-page',
  imports: [Notice, MatButtonModule, MatCardModule, MatProgressBarModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'users'">
      <mat-card appearance="outlined" class="card">
        <mat-card-header>
          <mat-card-title>{{ t('invitation.title') }}</mat-card-title>
        </mat-card-header>
        <mat-card-content>
          @if (preview.isLoading() || accepting()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (!token() || preview.error()) {
            <ot-notice tone="error" role="alert" data-testid="invitation-invalid">
              {{ t('invitation.invalid') }}
            </ot-notice>
          } @else if (preview.hasValue()) {
            <p data-testid="invitation-organization">
              {{ t('invitation.text', { organization: preview.value().organizationName }) }}
            </p>
            <p>
              {{ t('invitation.roles') }}
              @for (role of sortedRoles(); track role; let last = $last) {
                <strong>{{ t('roleNames.' + role) }}</strong>{{ last ? '' : ', ' }}
              }
            </p>
            @if (error(); as key) {
              <ot-notice tone="error" role="alert" data-testid="invitation-error">
                {{ t('invitation.' + key) }}
              </ot-notice>
            }
          }
        </mat-card-content>
        @if (preview.hasValue() && !error()) {
          <mat-card-actions align="end">
            <button
              matButton="filled"
              type="button"
              data-testid="invitation-accept"
              [disabled]="accepting()"
              (click)="accept()"
            >
              {{ t('invitation.accept') }}
            </button>
          </mat-card-actions>
        }
      </mat-card>
    </ng-container>
  `,
  styles: `
    .card {
      max-width: 36rem;
      margin: var(--ot-space-6) auto;
    }
  `,
})
export class InvitationPage {
  private readonly api = inject(Api);

  /** From the query string (`?token=…`, router input binding). */
  readonly token = input<string>();

  protected readonly preview = resource({
    params: () => (this.token() ? { token: this.token()! } : undefined),
    loader: ({ params }) => this.api.invoke(lookupInvitation, { body: { token: params.token } }),
  });
  protected readonly accepting = signal(false);
  protected readonly error = signal<string | null>(null);

  protected sortedRoles(): string[] {
    const roles: readonly string[] = this.preview.hasValue() ? this.preview.value().roles : [];
    return ROLES.filter((role) => roles.includes(role));
  }

  protected async accept(): Promise<void> {
    this.accepting.set(true);
    try {
      await this.api.invoke(acceptInvitation, { body: { token: this.token()! } });
      reloadApp.to('/');
    } catch (error) {
      this.error.set(refusal(problemOf(error)?.code));
      this.accepting.set(false);
    }
  }
}
