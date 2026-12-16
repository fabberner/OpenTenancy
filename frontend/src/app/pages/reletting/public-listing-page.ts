import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, applyForListing, getPublicListing } from '../../api';
import { problemOf } from '../../core/forms/problem';
import { PublicListingView } from './public-listing-view';
import { Notice } from '../../core/layout/notice';

/**
 * The public listing page (requirement 180, decision 501, ADR-054): the listing without login and the enquiry form
 * (stage 1); the personal link comes by email.
 */
@Component({
  selector: 'ot-public-listing-page',
  imports: [
    Notice,
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    PublicListingView,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <main class="public">
        @if (listing.isLoading()) {
          <mat-progress-bar mode="indeterminate" />
        } @else if (listing.error() || !listing.value()) {
          <section class="gone" data-testid="public-listing-gone">
            <mat-icon aria-hidden="true">home</mat-icon>
            <h1>{{ t('publicListing.gone') }}</h1>
            <p>{{ t('publicListing.goneText') }}</p>
          </section>
        } @else {
          @let l = listing.value()!;
          <ot-public-listing-view [listing]="l" [token]="token()" />

          <section class="form" aria-labelledby="apply-title">
            <h2 id="apply-title">{{ t('publicListing.apply') }}</h2>
            @if (sent()) {
              <p class="sent" role="status" data-testid="public-apply-sent">
                <mat-icon aria-hidden="true">mark_email_read</mat-icon>
                {{ t('publicListing.sent') }}
              </p>
            } @else {
              <form (ngSubmit)="apply()" #f="ngForm">
                <div class="grid">
                  <mat-form-field>
                    <mat-label>{{ t('publicListing.firstName') }}</mat-label>
                    <input
                      matInput
                      name="firstName"
                      required
                      maxlength="100"
                      [(ngModel)]="form.firstName"
                      autocomplete="given-name"
                      data-testid="public-first-name"
                    />
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('publicListing.lastName') }}</mat-label>
                    <input
                      matInput
                      name="lastName"
                      required
                      maxlength="100"
                      [(ngModel)]="form.lastName"
                      autocomplete="family-name"
                      data-testid="public-last-name"
                    />
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('publicListing.email') }}</mat-label>
                    <input
                      matInput
                      name="email"
                      type="email"
                      required
                      maxlength="254"
                      [(ngModel)]="form.email"
                      autocomplete="email"
                      data-testid="public-email"
                    />
                  </mat-form-field>
                  <mat-form-field>
                    <mat-label>{{ t('publicListing.phone') }}</mat-label>
                    <input
                      matInput
                      name="phone"
                      maxlength="40"
                      [(ngModel)]="form.phone"
                      autocomplete="tel"
                    />
                  </mat-form-field>
                  <mat-form-field class="wide">
                    <mat-label>{{ t('publicListing.preferredTime') }}</mat-label>
                    <input
                      matInput
                      name="preferredTime"
                      maxlength="200"
                      [(ngModel)]="form.preferredTime"
                      data-testid="public-preferred-time"
                    />
                  </mat-form-field>
                  <mat-form-field class="wide">
                    <mat-label>{{ t('publicListing.message') }}</mat-label>
                    <textarea
                      matInput
                      name="message"
                      rows="3"
                      maxlength="2000"
                      [(ngModel)]="form.message"
                    ></textarea>
                  </mat-form-field>
                </div>
                <!-- Spam protection (decision 502): people do not see this field; bots fill it in. -->
                <div class="hp" aria-hidden="true">
                  <label for="website">Website</label>
                  <input
                    id="website"
                    name="website"
                    tabindex="-1"
                    autocomplete="off"
                    [(ngModel)]="form.website"
                  />
                </div>
                <p class="privacy" data-testid="public-privacy">
                  {{ t('publicListing.privacy', { organization: l.organization }) }}
                </p>
                <mat-checkbox
                  name="consent"
                  [(ngModel)]="form.consent"
                  data-testid="public-consent"
                >
                  {{ t('publicListing.consent') }}
                </mat-checkbox>
                @if (error()) {
                  <ot-notice tone="error" role="alert">{{
                    t('publicListing.errors.' + error())
                  }}</ot-notice>
                }
                <div class="actions">
                  <button
                    matButton="filled"
                    type="submit"
                    [disabled]="!f.valid || !form.consent || busy()"
                    data-testid="public-apply"
                  >
                    {{ t('publicListing.send') }}
                  </button>
                </div>
              </form>
            }
          </section>
        }
      </main>
    </ng-container>
  `,
  styleUrl: './public-pages.scss',
})
export class PublicListingPage {
  private readonly api = inject(Api);

  readonly token = input.required<string>();

  protected readonly listing = resource({
    params: () => ({ token: this.token() }),
    loader: ({ params }) => this.api.invoke(getPublicListing, params),
  });
  protected readonly form = {
    firstName: '',
    lastName: '',
    email: '',
    phone: '',
    preferredTime: '',
    message: '',
    consent: false,
    website: '',
  };
  protected readonly sent = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async apply(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.invoke(applyForListing, {
        token: this.token(),
        body: {
          firstName: this.form.firstName.trim(),
          lastName: this.form.lastName.trim(),
          email: this.form.email.trim(),
          phone: this.form.phone.trim() || undefined,
          preferredTime: this.form.preferredTime.trim() || undefined,
          message: this.form.message.trim() || undefined,
          consent: this.form.consent,
          website: this.form.website || undefined,
        },
      });
      this.sent.set(true);
    } catch (error) {
      const status = problemOf(error)?.status;
      this.error.set(status === 429 ? 'TOO_MANY' : 'FAILED');
    } finally {
      this.busy.set(false);
    }
  }
}
