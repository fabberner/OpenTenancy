import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, lookupPortalAccess, redeemPortalAccess } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { reloadApp } from '../settings/invitation-page';
import { Notice } from '../../core/layout/notice';

/** Problem codes of redeeming, translated under portal.join.errors. */
const ERRORS: Record<string, string> = {
  PORTAL_ACCESS_INVALID: 'invalid',
  PORTAL_TOO_MANY_ATTEMPTS: 'tooManyAttempts',
  PORTAL_LOGIN_IS_STAFF: 'staffLogin',
  PORTAL_LOGIN_TAKEN: 'loginTaken',
};

/**
 * Joining the portal (requirement 027): with the link of the invitation email (token in the query string) or by
 * typing the access code of a letter. After login or registration the person confirms and lands in the portal.
 */
@Component({
  selector: 'ot-portal-join-page',
  imports: [
    Notice,
    ReactiveFormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal.join'">
      <mat-card appearance="outlined" class="card">
        <mat-card-header>
          <mat-card-title>{{ t('title') }}</mat-card-title>
        </mat-card-header>
        <mat-card-content>
          @if (preview.isLoading() || busy()) {
            <mat-progress-bar mode="indeterminate" />
          }
          @if (organization(); as name) {
            <p data-testid="portal-join-organization">{{ t('text', { organization: name }) }}</p>
          } @else {
            <p>{{ t('codeText') }}</p>
            <form class="form" (submit)="$event.preventDefault(); check()">
              <mat-form-field>
                <mat-label>{{ t('code') }}</mat-label>
                <input
                  matInput
                  [formControl]="code"
                  autocomplete="off"
                  placeholder="PM-XXXX-XXXX"
                  data-testid="portal-join-code"
                />
              </mat-form-field>
              <button
                matButton="outlined"
                type="submit"
                [disabled]="busy()"
                data-testid="portal-join-check"
              >
                {{ t('check') }}
              </button>
            </form>
          }
          @if (error(); as key) {
            <ot-notice tone="error" role="alert" data-testid="portal-join-error">
              {{ t('errors.' + key) }}
            </ot-notice>
          }
        </mat-card-content>
        @if (organization()) {
          <mat-card-actions align="end">
            <button
              matButton="filled"
              type="button"
              data-testid="portal-join-accept"
              [disabled]="busy()"
              (click)="redeem()"
            >
              {{ t('accept') }}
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
    .form {
      display: flex;
      gap: var(--ot-space-2);
      align-items: baseline;
      flex-wrap: wrap;
    }
  `,
})
export class PortalJoinPage {
  private readonly api = inject(Api);

  /** From the invitation link (`?token=…`, router input binding). */
  readonly token = input<string>();

  protected readonly code = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required],
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  /** The checked token or code and its organization. */
  private readonly checked = signal<{ token: string; organization: string } | null>(null);

  protected readonly preview = resource({
    params: () => (this.token() ? { token: this.token()! } : undefined),
    loader: async ({ params }) => {
      try {
        const found = await this.api.invoke(lookupPortalAccess, { body: { token: params.token } });
        this.checked.set({ token: params.token, organization: found.organizationName });
      } catch (error) {
        this.showError(error);
      }
      return null;
    },
  });

  protected organization(): string | null {
    return this.checked()?.organization ?? null;
  }

  protected async check(): Promise<void> {
    const value = this.code.value.trim();
    if (!value) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const found = await this.api.invoke(lookupPortalAccess, { body: { token: value } });
      this.checked.set({ token: value, organization: found.organizationName });
    } catch (error) {
      this.showError(error);
    } finally {
      this.busy.set(false);
    }
  }

  protected async redeem(): Promise<void> {
    const checked = this.checked();
    if (!checked) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(redeemPortalAccess, { body: { token: checked.token } });
      reloadApp.to('/portal');
    } catch (error) {
      this.checked.set(null);
      this.showError(error);
      this.busy.set(false);
    }
  }

  private showError(error: unknown): void {
    this.error.set(ERRORS[problemOf(error)?.code ?? ''] ?? 'invalid');
  }
}
