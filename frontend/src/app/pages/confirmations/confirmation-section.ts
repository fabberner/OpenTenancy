import { Clipboard } from '@angular/cdk/clipboard';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  ConfirmationLinkRecipientResponse,
  ConfirmationLinkResponse,
  PartyResponse,
  listConfirmations,
  resendConfirmation,
  withdrawConfirmation,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { openDocumentFile } from '../documents/document-files';
import { CONFIRMATION_KINDS, CONTACT_KINDS } from './confirmation-dialog';
import { ConfirmationEvents } from './confirmation-events';
import { ConfirmationLauncher, sendableKinds } from './send-for-confirmation';
import { Notify } from '../../core/notify';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { EmptyState } from '../../core/layout/empty-state';

/**
 * Documents of a lease or contact sent for confirmation by link (requirement 185, decision 534): the status per
 * recipient, the confirmed PDF, the reason of a decline; withdraw a request, send a recipient a new link or copy it.
 */
@Component({
  selector: 'ot-confirmation-section',
  imports: [
    EmptyState,
    Status,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  styles: `
    .request {
      border-top: 1px solid var(--mat-sys-outline-variant);
      padding: var(--ot-space-2) 0;
    }
    .request-head {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .request-head strong {
      flex: 1;
    }
    ul {
      list-style: none;
      margin: var(--ot-space-1) 0 0;
      padding: 0;
    }
    li {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
      padding: 2px 0;
    }
    li .who {
      flex: 1 1 14rem;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'confirmations'">
      <section class="card" data-testid="confirmation-section">
        <ot-section-header>
          <div class="ot-title">
            <h2>{{ t('title') }}</h2>
            <ot-help-link chapter="confirmations" anchor="send" />
          </div>
          @if (kinds().length) {
            <div class="actions">
              <button matButton type="button" data-testid="confirmation-new" (click)="open()">
                <mat-icon>how_to_reg</mat-icon>
                {{ t('send') }}
              </button>
            </div>
          }
        </ot-section-header>
        @for (r of requests.hasValue() ? requests.value() : []; track r.id) {
          <div class="request" [attr.data-testid]="'confirmation-' + r.id">
            <div class="request-head">
              <strong>{{ t('kinds.' + r.kind) }}: {{ r.title }}</strong>
              <span class="hint">{{ t('sentAt', { date: dateTime(r.createdAt) }) }}</span>
              @if (r.withdrawnAt) {
                <span class="hint">· {{ t('withdrawn') }}</span>
              } @else if (canWithdraw(r)) {
                <button
                  matButton
                  type="button"
                  [disabled]="busy()"
                  [attr.data-testid]="'confirmation-withdraw-' + r.id"
                  (click)="withdraw(r)"
                >
                  {{ t('withdraw') }}
                </button>
              }
            </div>
            <ul>
              @for (p of r.recipients; track p.id) {
                <li [attr.data-testid]="'confirmation-recipient-' + p.id">
                  <span class="who">
                    {{ p.contactName }}
                    @if (p.typedName) {
                      <span class="hint">· {{ t('typedName', { name: p.typedName }) }}</span>
                    }
                    @if (p.declineReason) {
                      <div class="hint">{{ t('declineReason', { reason: p.declineReason }) }}</div>
                    }
                  </span>
                  <ot-status
                    [value]="p.status"
                    [hint]="t('statusHints.' + p.status)"
                    domain="confirmation"
                    [attr.data-status]="p.status"
                    data-testid="confirmation-status"
                  >
                    {{ t('statuses.' + p.status) }}
                    @if (p.answeredAt) {
                      · {{ dateTime(p.answeredAt) }}
                    }
                  </ot-status>
                  @if (p.resultDocumentId) {
                    <button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('result')"
                      [matTooltip]="t('result')"
                      [attr.data-testid]="'confirmation-result-' + p.id"
                      (click)="result(p)"
                    >
                      <mat-icon>picture_as_pdf</mat-icon>
                    </button>
                  }
                  @if (p.link) {
                    <button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('copy')"
                      [matTooltip]="t(p.emailed ? 'copy' : 'copyNoEmail')"
                      [attr.data-testid]="'confirmation-copy-' + p.id"
                      (click)="copy(p.link)"
                    >
                      <mat-icon>content_copy</mat-icon>
                    </button>
                  }
                  @if (kinds().length && !r.withdrawnAt && p.status !== 'CONFIRMED') {
                    <button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('resend')"
                      [matTooltip]="t('resend')"
                      [disabled]="busy()"
                      [attr.data-testid]="'confirmation-resend-' + p.id"
                      (click)="resend(p)"
                    >
                      <mat-icon>forward_to_inbox</mat-icon>
                    </button>
                  }
                </li>
              }
            </ul>
          </div>
        } @empty {
          @if (requests.hasValue()) {
            <ot-empty-state [text]="t('empty')" />
          }
        }
      </section>
    </ng-container>
  `,
})
export class ConfirmationSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);
  private readonly clipboard = inject(Clipboard);
  private readonly events = inject(ConfirmationEvents);
  private readonly currentUser = inject(CurrentUserService);
  private readonly launcher = inject(ConfirmationLauncher);

  readonly leaseId = input<number>();
  readonly propertyId = input<number>();
  readonly parties = input<readonly PartyResponse[]>([]);
  readonly contactId = input<number>();
  readonly contactName = input<string>();
  /** False for archived properties. */
  readonly canEdit = input(true);

  protected readonly busy = signal(false);
  protected readonly kinds = computed(() =>
    this.canEdit()
      ? sendableKinds(this.currentUser, this.leaseId() ? CONFIRMATION_KINDS : CONTACT_KINDS)
      : [],
  );
  protected readonly requests = resource({
    params: () => ({
      leaseId: this.leaseId(),
      contactId: this.leaseId() ? undefined : this.contactId(),
      changed: this.events.changed(),
    }),
    loader: ({ params }) =>
      this.api.invoke(listConfirmations, { leaseId: params.leaseId, contactId: params.contactId }),
  });

  protected dateTime(value: string): string {
    return formatDateTime(value, this.transloco.getActiveLang());
  }

  protected canWithdraw(request: ConfirmationLinkResponse): boolean {
    return (
      this.kinds().length > 0 &&
      request.recipients.some((r) => r.status === 'SENT' || r.status === 'OPENED')
    );
  }

  protected async open(): Promise<void> {
    await this.launcher.open({
      leaseId: this.leaseId(),
      propertyId: this.propertyId(),
      parties: this.parties(),
      contactId: this.leaseId() ? undefined : this.contactId(),
      contactName: this.contactName(),
      kinds: this.kinds(),
    });
  }

  protected copy(link: string): void {
    this.clipboard.copy(link);
    this.notify.confirm(this.transloco.translate('confirmations.copied'));
  }

  protected async result(recipient: ConfirmationLinkRecipientResponse): Promise<void> {
    try {
      await openDocumentFile(this.api, {
        id: recipient.resultDocumentId!,
        mimeType: 'application/pdf',
        fileName: 'confirmation.pdf',
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.requests.reload());
    }
  }

  protected async withdraw(request: ConfirmationLinkResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'confirmations.withdrawTitle',
      messageKey: 'confirmations.withdrawMessage',
      confirmKey: 'confirmations.withdraw',
    });
    if (confirmed) {
      await this.run(() => this.api.invoke(withdrawConfirmation, { id: request.id }));
    }
  }

  protected async resend(recipient: ConfirmationLinkRecipientResponse): Promise<void> {
    await this.run(async () => {
      await this.api.invoke(resendConfirmation, { id: recipient.id });
      this.notify.confirm(this.transloco.translate('confirmations.resent'));
    });
  }

  private async run(work: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await work();
      this.requests.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.requests.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
