import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  EmailTestResponse,
  getEmailSettings,
  listMailboxes,
  sendTestEmail,
  setSystemSenderMailbox,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { Notice } from '../../core/layout/notice';

/**
 * Sender and SMTP server of the installation with a test email (requirement 146), for administrators; shown in the
 * organization settings and in the email step of the setup assistant (requirement 154). A shared mailbox can send the
 * emails of the application instead (requirement 218).
 */
@Component({
  selector: 'ot-email-settings-section',
  imports: [
    Notice,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (email.hasValue()) {
      @let settings = email.value();
      <section class="email-section" data-testid="email-section" *transloco="let t">
        <h2>{{ t('settings.organization.email') }}</h2>
        <dl class="facts email-facts" data-testid="email-settings">
          <dt>{{ t('settings.organization.emailFrom') }}</dt>
          <dd data-testid="email-from">{{ settings.systemMailbox?.address ?? settings.from }}</dd>
          <dt>{{ t('settings.organization.emailServer') }}</dt>
          <dd>
            @if (settings.systemMailbox; as mailbox) {
              {{ t('settings.organization.emailThroughMailbox', { address: mailbox.address }) }}
            } @else {
              {{ settings.host ? settings.host + ':' + settings.port : '–' }}
            }
          </dd>
        </dl>
        <!-- Requirement 218: the emails of the application through a shared mailbox. -->
        @if (sharedMailboxes().length > 0 || settings.systemMailbox) {
          <mat-form-field class="route">
            <mat-label>{{ t('settings.organization.emailRoute') }}</mat-label>
            <mat-select
              [value]="settings.systemMailbox?.id ?? null"
              [disabled]="saving()"
              (valueChange)="chooseRoute($event)"
              data-testid="email-route"
            >
              <mat-option [value]="null" data-testid="email-route-installation">{{
                t('settings.organization.emailRouteInstallation')
              }}</mat-option>
              @for (m of sharedMailboxes(); track m.id) {
                <mat-option [value]="m.id" [attr.data-testid]="'email-route-' + m.id"
                  >{{ m.displayName || m.address }} &lt;{{ m.address }}&gt;</mat-option
                >
              }
            </mat-select>
            <mat-hint>{{ t('settings.organization.emailRouteHint') }}</mat-hint>
          </mat-form-field>
        }
        @if (!settings.configured && !settings.systemMailbox) {
          <ot-notice tone="warning" role="alert" data-testid="email-not-configured">
            {{ t('settings.organization.emailNotConfigured') }}
          </ot-notice>
        }
        <div>
          <button
            matButton="outlined"
            type="button"
            data-testid="email-test"
            [disabled]="testing()"
            (click)="sendTestEmail()"
          >
            <mat-icon>forward_to_inbox</mat-icon>{{ t('settings.organization.emailTest') }}
          </button>
        </div>
        <div role="status" aria-live="polite" data-testid="email-test-result">
          @if (testResult(); as result) {
            @if (result.sent) {
              <p class="success">
                {{ t('settings.organization.emailTestSent', { to: result.to }) }}
              </p>
            } @else {
              <ot-notice tone="warning">
                {{
                  t(
                    (settings.systemMailbox
                      ? 'settings.organization.emailTestFailedMailbox.'
                      : 'settings.organization.emailTestFailed.') + (result.problem ?? 'OTHER')
                  )
                }}
              </ot-notice>
            }
          }
        </div>
      </section>
    }
  `,
  styles: `
    .success {
      color: var(--mat-sys-primary);
    }
    .route {
      display: block;
      max-width: 32rem;
      margin-bottom: var(--ot-space-3);
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0 0 var(--ot-space-2);
    }
    dt {
      color: var(--mat-sys-on-surface-variant);
    }
    dd {
      margin: 0;
    }
  `,
})
export class EmailSettingsSection {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  protected readonly email = resource({ loader: () => this.api.invoke(getEmailSettings) });
  private readonly mailboxes = resource({ loader: () => this.api.invoke(listMailboxes) });
  /** The shared mailboxes that can send the emails of the application. */
  protected readonly sharedMailboxes = computed(() =>
    this.mailboxes.hasValue() ? this.mailboxes.value().filter((m) => m.shared) : [],
  );
  protected readonly saving = signal(false);
  protected readonly testing = signal(false);
  protected readonly testResult = signal<EmailTestResponse | null>(null);

  /** Saves the choice at once (requirement 218); the test email then takes the new way. */
  protected async chooseRoute(mailboxId: number | null): Promise<void> {
    this.saving.set(true);
    this.testResult.set(null);
    try {
      await this.api.invoke(setSystemSenderMailbox, {
        body: mailboxId === null ? {} : { mailboxId },
      });
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.saving.set(false);
      this.email.reload();
    }
  }

  protected async sendTestEmail(): Promise<void> {
    this.testing.set(true);
    this.testResult.set(null);
    try {
      this.testResult.set(await this.api.invoke(sendTestEmail));
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.testing.set(false);
    }
  }
}
