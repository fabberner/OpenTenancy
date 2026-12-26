import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCardModule } from '@angular/material/card';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import {
  Api,
  PortalProfileResponse,
  getPortalProfile,
  listPortalLeases,
  sendPortalRequest,
  updatePortalProfile,
} from '../../api';
import { LanguageService } from '../../core/i18n/language.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatPhoneNumber, phoneNumber } from '../../core/forms/phone-number';
import { emailAddress, notBlank, validationMessage } from '../../core/forms/validation-messages';
import { PageHeader } from '../../core/layout/page-header';
import { HelpLink } from '../../help/help-link';
import { SessionService } from '../../core/auth/session.service';

/**
 * Profile in the portal (requirement 027, decision 94): phone numbers, email address and notification settings are
 * changed directly; name, address and bank account changes are sent to the management as a request.
 */
@Component({
  selector: 'ot-portal-profile-page',
  imports: [
    HelpLink,
    PageHeader,
    ReactiveFormsModule,
    MatButtonModule,
    MatCardModule,
    MatFormFieldModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    MatSlideToggleModule,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('profile.title') }}</h1>
          @if (helpChapter() === 'portal-owner') {
            <ot-help-link chapter="portal-owner" anchor="profile" />
          } @else {
            <ot-help-link chapter="portal-tenant" anchor="profile" />
          }
        </div>
      </ot-page-header>
      @if (profile.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (profile.hasValue()) {
        <p class="name" data-testid="portal-profile-name">{{ name(profile.value()) }}</p>
        <div class="portal-columns">
          <mat-card appearance="outlined" class="card">
            <mat-card-header>
              <mat-card-title>{{ t('profile.contact') }}</mat-card-title>
            </mat-card-header>
            <mat-card-content>
              <form data-unsaved class="form" [formGroup]="form" (ngSubmit)="save()">
                <mat-form-field>
                  <mat-label>{{ t('profile.email') }}</mat-label>
                  <input
                    matInput
                    type="email"
                    autocomplete="email"
                    formControlName="email"
                    data-testid="portal-profile-email"
                  />
                  <mat-hint>{{ t('profile.emailHint') }}</mat-hint>
                  @if (message('email'); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('profile.phoneMobile') }}</mat-label>
                  <input
                    matInput
                    type="tel"
                    autocomplete="tel"
                    formControlName="phoneMobile"
                    data-testid="portal-profile-mobile"
                    (blur)="formatPhone('phoneMobile')"
                  />
                  @if (message('phoneMobile'); as m) {
                    <mat-error data-testid="portal-profile-mobile-error">{{
                      m.key | transloco: m.params
                    }}</mat-error>
                  }
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('profile.phoneLandline') }}</mat-label>
                  <input
                    matInput
                    type="tel"
                    autocomplete="tel"
                    formControlName="phoneLandline"
                    data-testid="portal-profile-landline"
                    (blur)="formatPhone('phoneLandline')"
                  />
                  @if (message('phoneLandline'); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('profile.correspondenceLanguage') }}</mat-label>
                  <mat-select
                    formControlName="correspondenceLanguage"
                    data-testid="portal-profile-language"
                  >
                    <mat-option value="">{{ t('profile.organizationLanguage') }}</mat-option>
                    <mat-option value="de">{{ t('profile.languages.de') }}</mat-option>
                    <mat-option value="en">{{ t('profile.languages.en') }}</mat-option>
                  </mat-select>
                  <mat-hint>{{ t('profile.correspondenceLanguageHint') }}</mat-hint>
                </mat-form-field>
                <mat-slide-toggle
                  formControlName="notifyDocuments"
                  data-testid="portal-profile-notify-documents"
                >
                  {{ t('profile.notifyDocuments') }}
                </mat-slide-toggle>
                <mat-slide-toggle formControlName="notifyTickets">
                  {{ t('profile.notifyTickets') }}
                </mat-slide-toggle>
                <!-- Requirement 145: replies, letters and meter readings have their own switches. -->
                <mat-slide-toggle
                  formControlName="notifyReplies"
                  data-testid="portal-profile-notify-replies"
                >
                  {{ t('profile.notifyReplies') }}
                </mat-slide-toggle>
                <mat-slide-toggle
                  formControlName="notifyLetters"
                  data-testid="portal-profile-notify-letters"
                >
                  {{ t('profile.notifyLetters') }}
                </mat-slide-toggle>
                <mat-slide-toggle
                  formControlName="notifyReadings"
                  data-testid="portal-profile-notify-readings"
                >
                  {{ t('profile.notifyReadings') }}
                </mat-slide-toggle>
                <div>
                  <button
                    matButton="filled"
                    type="submit"
                    [disabled]="busy()"
                    data-testid="portal-profile-save"
                  >
                    {{ t('profile.save') }}
                  </button>
                </div>
              </form>
            </mat-card-content>
          </mat-card>

          <mat-card appearance="outlined" class="card">
            <mat-card-header>
              <mat-card-title>{{ t('profile.requestTitle') }}</mat-card-title>
            </mat-card-header>
            <mat-card-content>
              <p>{{ t('profile.requestText') }}</p>
              @if (sent()) {
                <p class="sent" role="status" data-testid="portal-request-sent">
                  {{ t('profile.requestSent') }}
                </p>
              }
              <form class="form" [formGroup]="request" (ngSubmit)="send()">
                @if (leases.hasValue() && leases.value().length > 1) {
                  <mat-form-field>
                    <mat-label>{{ t('report.lease') }}</mat-label>
                    <mat-select formControlName="leaseId">
                      @for (lease of leases.value(); track lease.id) {
                        <mat-option [value]="lease.id">
                          {{ lease.propertyName }} · {{ lease.reference }}
                        </mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                }
                <mat-form-field>
                  <mat-label>{{ t('profile.requestLabel') }}</mat-label>
                  <textarea
                    matInput
                    rows="4"
                    maxlength="4000"
                    formControlName="text"
                    data-testid="portal-request-text"
                  ></textarea>
                </mat-form-field>
                <div>
                  <button
                    matButton="outlined"
                    type="submit"
                    [disabled]="busy()"
                    data-testid="portal-request-send"
                  >
                    {{ t('profile.requestSend') }}
                  </button>
                </div>
              </form>
            </mat-card-content>
          </mat-card>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .name {
      font: var(--mat-sys-title-medium);
    }
    .card {
      margin-bottom: var(--ot-space-4);
      height: calc(100% - 16px);
    }
    .form {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
    }
    .sent {
      color: var(--mat-sys-primary);
    }
  `,
})
export class PortalProfilePage {
  private readonly session = inject(SessionService);
  /** Owners without lease read the owner chapter of the portal help. */
  protected readonly helpChapter = computed(() =>
    this.session.portalRole() === 'OWNER' ? 'portal-owner' : 'portal-tenant',
  );
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly language = inject(LanguageService);

  protected readonly profile = resource({ loader: () => this.api.invoke(getPortalProfile) });
  protected readonly leases = resource({ loader: () => this.api.invoke(listPortalLeases) });
  protected readonly form = new FormGroup({
    email: new FormControl('', {
      nonNullable: true,
      validators: [emailAddress, Validators.maxLength(200)],
    }),
    phoneMobile: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(30), phoneNumber],
    }),
    phoneLandline: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(30), phoneNumber],
    }),
    /** Language of letters and emails (requirement 057); empty: the management's language. */
    correspondenceLanguage: new FormControl('', { nonNullable: true }),
    notifyDocuments: new FormControl(true, { nonNullable: true }),
    notifyTickets: new FormControl(true, { nonNullable: true }),
    notifyReplies: new FormControl(true, { nonNullable: true }),
    notifyLetters: new FormControl(true, { nonNullable: true }),
    notifyReadings: new FormControl(true, { nonNullable: true }),
  });
  protected readonly request = new FormGroup({
    leaseId: new FormControl<number | null>(null),
    text: new FormControl('', { nonNullable: true, validators: [Validators.required, notBlank] }),
  });
  protected readonly busy = signal(false);
  protected readonly sent = signal(false);

  constructor() {
    effect(() => {
      if (this.profile.hasValue()) {
        const p = this.profile.value();
        this.form.reset({
          email: p.email ?? '',
          phoneMobile: p.phoneMobile ?? '',
          phoneLandline: p.phoneLandline ?? '',
          correspondenceLanguage: p.correspondenceLanguage ?? '',
          notifyDocuments: p.notifyDocuments,
          notifyTickets: p.notifyTickets,
          notifyReplies: p.notifyReplies,
          notifyLetters: p.notifyLetters,
          notifyReadings: p.notifyReadings,
        });
      }
    });
  }

  protected name(p: PortalProfileResponse): string {
    if (p.kind === 'COMPANY') {
      return p.companyName ?? '';
    }
    return [p.academicTitle, p.firstName, p.lastName].filter((part) => !!part).join(' ');
  }

  /** Shows a valid phone number in the format it is saved in. */
  protected formatPhone(name: 'phoneMobile' | 'phoneLandline'): void {
    const control = this.form.controls[name];
    const formatted = formatPhoneNumber(control.value);
    if (formatted !== control.value) {
      control.setValue(formatted);
    }
  }

  protected message(name: 'email' | 'phoneMobile' | 'phoneLandline') {
    const control = this.form.controls[name];
    return control.touched || control.dirty ? validationMessage(control.errors) : null;
  }

  protected async save(): Promise<void> {
    if (this.form.invalid || !this.profile.hasValue()) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const current = this.profile.value();
    this.busy.set(true);
    try {
      const saved = await this.api.invoke(updatePortalProfile, {
        body: {
          email: v.email.trim() || undefined,
          phoneMobile: v.phoneMobile.trim() || undefined,
          phoneLandline: v.phoneLandline.trim() || undefined,
          correspondenceLanguage: v.correspondenceLanguage || undefined,
          notifyDocuments: v.notifyDocuments,
          notifyTickets: v.notifyTickets,
          notifyReplies: v.notifyReplies,
          notifyLetters: v.notifyLetters,
          notifyReadings: v.notifyReadings,
          contactVersion: current.contactVersion,
          accountVersion: current.accountVersion,
        },
      });
      this.profile.set(saved);
      // The correspondence language is also the portal language (requirement 087).
      this.language.apply(saved.correspondenceLanguage);
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.profile.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async send(): Promise<void> {
    if (this.request.invalid) {
      this.request.markAllAsTouched();
      return;
    }
    const v = this.request.getRawValue();
    this.busy.set(true);
    try {
      await this.api.invoke(sendPortalRequest, {
        body: { text: v.text.trim(), ...(v.leaseId === null ? {} : { leaseId: v.leaseId }) },
      });
      this.request.reset();
      this.sent.set(true);
    } catch (error) {
      this.feedback.failed(error, this.request, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}
