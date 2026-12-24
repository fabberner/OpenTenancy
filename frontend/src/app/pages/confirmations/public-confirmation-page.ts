import { TextFieldModule } from '@angular/cdk/text-field';
import {
  ChangeDetectionStrategy,
  Component,
  OnDestroy,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  confirmPublicConfirmation,
  declinePublicConfirmation,
  getPublicConfirmation,
  getPublicConfirmationDocument,
} from '../../api';
import { formatDate, formatDateTime } from '../../core/format';
import { problemOf } from '../../core/forms/problem';
import { SignaturePad } from '../handover/signature-pad';

/**
 * The page of a confirmation link (requirement 185, decisions 532–535): the document, the text to confirm, the typed
 * name, the tick and an optional signature with the finger – or a decline with reason; a SEPA mandate also asks for
 * account holder and IBAN. Without login, readable on a phone.
 */
@Component({
  selector: 'ot-public-confirmation-page',
  imports: [
    FormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    SignaturePad,
    TextFieldModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../reletting/public-pages.scss',
  styles: `
    @use 'breakpoints' as bp;
    .viewer {
      width: 100%;
      height: 70vh;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      margin: var(--ot-space-2) 0;
    }
    @include bp.phone {
      .viewer {
        display: none;
      }
    }
    .statement {
      border-left: 4px solid var(--mat-sys-primary);
      padding: var(--ot-space-1) 0 var(--ot-space-1) var(--ot-space-3);
      font: var(--mat-sys-body-large);
    }
    .full {
      width: 100%;
    }
    mat-checkbox {
      display: block;
      margin: var(--ot-space-4) 0 var(--ot-space-2);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      margin: var(--ot-space-3) 0;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'publicConfirmation'">
      <main class="public">
        @if (confirmation.isLoading() && !confirmation.hasValue()) {
          <mat-progress-bar mode="indeterminate" />
        } @else if (confirmation.error() || !confirmation.value()) {
          <section class="gone" data-testid="public-confirmation-gone">
            <mat-icon aria-hidden="true">link_off</mat-icon>
            <h1>{{ t('gone') }}</h1>
            <p>{{ t('goneText') }}</p>
          </section>
        } @else {
          @let c = confirmation.value()!;
          <p class="organization">{{ c.management }}</p>
          <h1 data-testid="public-confirmation-title">{{ t('kinds.' + c.kind) }}: {{ c.title }}</h1>
          <p class="hint">
            {{ t('greeting', { name: c.recipientName }) }}
            @if (c.actionsAllowed) {
              · {{ t('validUntil', { date: date(c.validUntil) }) }}
            }
          </p>
          @if (c.message) {
            <p class="card" data-testid="public-confirmation-note">{{ c.message }}</p>
          }

          @if (!c.actionsAllowed) {
            <section class="card" role="status" data-testid="public-confirmation-closed">
              @if (c.closed === 'ANSWERED') {
                <h2>{{ t(c.status === 'CONFIRMED' ? 'confirmed' : 'declined') }}</h2>
                @if (c.answeredAt) {
                  <p>{{ t('answeredAt', { date: dateTime(c.answeredAt) }) }}</p>
                }
              } @else {
                <h2>{{ t('closed.' + c.closed) }}</h2>
                <p>{{ t('closedText', { name: c.management }) }}</p>
              }
            </section>
          } @else {
            <section class="card">
              <h2>{{ t('document') }}</h2>
              @if (pdfUrl(); as url) {
                <iframe class="viewer" [src]="url" [title]="c.title"></iframe>
              }
              <button
                matButton="outlined"
                type="button"
                data-testid="public-confirmation-open"
                (click)="openDocument()"
              >
                <mat-icon>picture_as_pdf</mat-icon>{{ t('open') }}
              </button>
            </section>

            @if (message()) {
              <p class="card" role="status" data-testid="public-confirmation-message">
                {{ t('messages.' + message()) }}
              </p>
            }

            <section class="card" data-testid="public-confirmation-form">
              <h2>{{ t('confirm') }}</h2>
              <p class="statement" data-testid="public-confirmation-statement">{{ c.statement }}</p>
              @if (c.kind === 'SEPA_MANDATE' && c.mandate) {
                <p class="hint">
                  {{
                    t('mandate', { creditor: c.mandate.creditor, reference: c.mandate.reference })
                  }}
                </p>
                <mat-form-field class="full">
                  <mat-label>{{ t('accountHolder') }}</mat-label>
                  <input
                    matInput
                    name="accountHolder"
                    maxlength="70"
                    autocomplete="name"
                    [(ngModel)]="accountHolder"
                    data-testid="public-confirmation-holder"
                  />
                </mat-form-field>
                <mat-form-field class="full">
                  <mat-label>{{ t('iban') }}</mat-label>
                  <input
                    matInput
                    name="iban"
                    maxlength="40"
                    autocomplete="off"
                    [(ngModel)]="iban"
                    data-testid="public-confirmation-iban"
                  />
                </mat-form-field>
              }
              <mat-form-field class="full">
                <mat-label>{{ t('typedName') }}</mat-label>
                <input
                  matInput
                  name="typedName"
                  maxlength="200"
                  autocomplete="name"
                  [(ngModel)]="typedName"
                  data-testid="public-confirmation-name"
                />
                <mat-hint>{{ t('typedNameHint') }}</mat-hint>
              </mat-form-field>
              <mat-checkbox
                [(ngModel)]="accepted"
                name="accepted"
                data-testid="public-confirmation-accept"
                >{{ t('accept') }}</mat-checkbox
              >
              <h3>{{ t('signature') }}</h3>
              <ot-signature-pad (signed)="signature = $event" />
              <div class="actions">
                <button
                  matButton="filled"
                  type="button"
                  data-testid="public-confirmation-confirm"
                  [disabled]="busy() || !accepted || !typedName.trim()"
                  (click)="confirm()"
                >
                  <mat-icon>how_to_reg</mat-icon>{{ t('confirmButton') }}
                </button>
                <button
                  matButton="outlined"
                  type="button"
                  data-testid="public-confirmation-decline-open"
                  [disabled]="busy()"
                  (click)="declining.set(!declining())"
                >
                  {{ t('decline') }}
                </button>
              </div>
              @if (declining()) {
                <mat-form-field class="full">
                  <mat-label>{{ t('reason') }}</mat-label>
                  <textarea
                    matInput
                    cdkTextareaAutosize
                    name="reason"
                    maxlength="1000"
                    [(ngModel)]="reason"
                    data-testid="public-confirmation-reason"
                  ></textarea>
                </mat-form-field>
                <button
                  matButton="tonal"
                  type="button"
                  data-testid="public-confirmation-decline"
                  [disabled]="busy() || !reason.trim()"
                  (click)="decline()"
                >
                  {{ t('declineButton') }}
                </button>
              }
              <p class="privacy">{{ t('privacy') }}</p>
            </section>
          }
          <p class="hint">
            {{ t('contact', { name: c.management }) }}
            @if (c.managementEmail) {
              · <a [href]="'mailto:' + c.managementEmail">{{ c.managementEmail }}</a>
            }
          </p>
        }
      </main>
    </ng-container>
  `,
})
export class PublicConfirmationPage implements OnDestroy {
  private readonly api = inject(Api);
  private readonly sanitizer = inject(DomSanitizer);
  private readonly transloco = inject(TranslocoService);
  private readonly language = toSignal(this.transloco.langChanges$, {
    initialValue: this.transloco.getActiveLang(),
  });

  readonly token = input.required<string>();

  protected readonly confirmation = resource({
    params: () => ({ token: this.token() }),
    loader: ({ params }) => this.api.invoke(getPublicConfirmation, params),
  });
  private readonly pdf = resource({
    params: () =>
      this.confirmation.hasValue() && this.confirmation.value()?.actionsAllowed
        ? { token: this.token() }
        : undefined,
    loader: async ({ params }) => {
      const content = await this.api.invoke(getPublicConfirmationDocument, params);
      this.revoke();
      this.objectUrl = URL.createObjectURL(new Blob([content], { type: 'application/pdf' }));
      return this.objectUrl;
    },
  });
  protected readonly pdfUrl = computed<SafeResourceUrl | null>(() => {
    const url = this.pdf.hasValue() ? this.pdf.value() : null;
    // Own blob URL of the PDF the API returned (type fixed to application/pdf), no foreign URL.
    return url ? this.sanitizer.bypassSecurityTrustResourceUrl(url) : null; // NOSONAR typescript:S6268
  });
  private objectUrl: string | null = null;

  protected readonly busy = signal(false);
  protected readonly message = signal<string | null>(null);
  protected readonly declining = signal(false);
  protected typedName = '';
  protected accepted = false;
  protected signature: string | undefined;
  protected accountHolder = '';
  protected iban = '';
  protected reason = '';

  ngOnDestroy(): void {
    this.revoke();
  }

  private revoke(): void {
    if (this.objectUrl) {
      URL.revokeObjectURL(this.objectUrl);
      this.objectUrl = null;
    }
  }

  protected date(value: string): string {
    return formatDate(value.slice(0, 10), this.language());
  }

  protected dateTime(value: string): string {
    return formatDateTime(value, this.language());
  }

  protected openDocument(): void {
    const url = this.pdf.hasValue() ? this.pdf.value() : null;
    if (url) {
      window.open(url, '_blank');
    }
  }

  protected async confirm(): Promise<void> {
    const c = this.confirmation.hasValue() ? this.confirmation.value() : undefined;
    await this.run(() =>
      this.api.invoke(confirmPublicConfirmation, {
        token: this.token(),
        body: {
          typedName: this.typedName.trim(),
          accepted: this.accepted,
          signature: this.signature,
          accountHolder: c?.kind === 'SEPA_MANDATE' ? this.accountHolder.trim() : undefined,
          iban: c?.kind === 'SEPA_MANDATE' ? this.iban.trim() : undefined,
        },
      }),
    );
  }

  protected async decline(): Promise<void> {
    await this.run(() =>
      this.api.invoke(declinePublicConfirmation, {
        token: this.token(),
        body: { reason: this.reason.trim() },
      }),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.message.set(null);
    try {
      await action();
      this.confirmation.reload();
    } catch (error) {
      const problem = problemOf(error);
      this.message.set(
        problem?.code === 'CONFIRMATION_CLOSED'
          ? 'closed'
          : problem?.status === 400
            ? 'invalid'
            : problem?.status === 429
              ? 'tooMany'
              : 'failed',
      );
      if (problem?.code === 'CONFIRMATION_CLOSED') {
        this.confirmation.reload();
      }
    } finally {
      this.busy.set(false);
    }
  }
}
