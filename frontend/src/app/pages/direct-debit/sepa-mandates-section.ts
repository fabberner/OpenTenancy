import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseResponse,
  SepaMandateResponse,
  downloadMandateForm,
  listLeaseMandates,
  listUnitAccountMandates,
  reactivateMandate,
  revokeMandate,
  uploadSignedMandate,
} from '../../api';
import { ConfirmationLauncher } from '../confirmations/send-for-confirmation';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatIban } from '../../core/forms/iban';
import { formatDate, formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SepaMandateDialog, SepaMandateDialogData } from './sepa-mandate-dialog';
import { Notify } from '../../core/notify';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

/** Label of a SEPA return reason code (ISO 20022 ExternalReturnReason1Code). */
export function returnReason(code: string, t: (key: string, params?: object) => string): string {
  const key = 'directDebit.reasons.' + code;
  const label = t(key);
  return label === key ? t('directDebit.reasonUnknown', { code }) : `${code} – ${label}`;
}

/**
 * The SEPA mandates of a lease or unit account (requirement 181): record, print the form, upload the signed form,
 * revoke and reactivate.
 */
@Component({
  selector: 'ot-sepa-mandates-section',
  imports: [
    EmptyState,
    Notice,
    Status,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="card" data-testid="mandates-section">
        <ot-section-header>
          <div class="ot-title">
            <h2>{{ t('directDebit.mandates.title') }}</h2>
            <ot-help-link chapter="direct-debit" anchor="mandates" />
          </div>
          @if (canEdit()) {
            <div class="actions">
              <button matButton type="button" data-testid="mandate-add" (click)="edit()">
                <mat-icon>add</mat-icon>
                {{ t('directDebit.mandates.add') }}
              </button>
            </div>
          }
        </ot-section-header>
        <input
          #signedFile
          hidden
          type="file"
          accept=".pdf,image/*"
          data-testid="mandate-signed-file"
          (change)="upload(signedFile)"
        />
        @for (m of mandates.hasValue() ? mandates.value() : []; track m.id) {
          <div class="mandate" [attr.data-testid]="'mandate-' + m.id">
            <div>
              <strong>{{ t('directDebit.mandates.reference', { reference: m.reference }) }}</strong>
              <ot-status
                [value]="m.status"
                [hint]="t('directDebit.mandates.statusHints.' + m.status)"
                [attr.data-status]="m.status"
                data-testid="mandate-status"
              >
                {{ t('directDebit.mandates.statuses.' + m.status) }}
              </ot-status>
              <div>
                {{ m.debtorName }} · {{ formatIban(m.iban) }}{{ m.bic ? ' · ' + m.bic : '' }}
              </div>
              <div class="hint">
                @if (m.signedOn) {
                  {{ t('directDebit.mandates.signedOn') }} {{ formatDate(m.signedOn, lang) }}
                }
                @if (m.lastUsedOn) {
                  ·
                  {{ t('directDebit.mandates.lastUsed', { date: formatDate(m.lastUsedOn, lang) }) }}
                }
                @if (m.notifiedAmount !== undefined && m.notifiedOn) {
                  ·
                  {{
                    t('directDebit.mandates.notified', {
                      amount: formatMoney(m.notifiedAmount, lang),
                      date: formatDate(m.notifiedOn, lang),
                    })
                  }}
                }
              </div>
              @if (m.lastReturnReason) {
                <ot-notice tone="warning" data-testid="mandate-return">
                  {{
                    t('directDebit.mandates.lastReturn', {
                      reason: returnReason(m.lastReturnReason, t),
                    })
                  }}
                </ot-notice>
              }
            </div>
            <button
              matIconButton
              type="button"
              [matMenuTriggerFor]="menu"
              [attr.aria-label]="t('documents.actions.more')"
              [matTooltip]="t('documents.actions.more')"
              [attr.data-testid]="'mandate-menu-' + m.id"
            >
              <mat-icon>more_vert</mat-icon>
            </button>
            <mat-menu #menu="matMenu">
              <button mat-menu-item type="button" data-testid="mandate-form" (click)="form(m)">
                <mat-icon>picture_as_pdf</mat-icon>{{ t('directDebit.mandates.form') }}
              </button>
              @if (canEdit()) {
                <button
                  mat-menu-item
                  type="button"
                  data-testid="mandate-upload"
                  (click)="target.set(m); signedFile.click()"
                >
                  <mat-icon>upload_file</mat-icon>{{ t('directDebit.mandates.uploadSigned') }}
                </button>
                @if (m.status === 'PENDING' && lease() && mayConfirm) {
                  <button
                    mat-menu-item
                    type="button"
                    data-testid="mandate-confirm"
                    (click)="sendForConfirmation(m)"
                  >
                    <mat-icon>how_to_reg</mat-icon>{{ t('confirmations.mandateByLink') }}
                  </button>
                }
                @if (m.status !== 'REVOKED') {
                  <button mat-menu-item type="button" data-testid="mandate-edit" (click)="edit(m)">
                    <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                  </button>
                  <button
                    mat-menu-item
                    type="button"
                    data-testid="mandate-revoke"
                    (click)="revoke(m)"
                  >
                    <mat-icon>block</mat-icon>{{ t('directDebit.mandates.revoke') }}
                  </button>
                }
                @if (m.status === 'SUSPENDED' || m.status === 'REVOKED') {
                  <button
                    mat-menu-item
                    type="button"
                    data-testid="mandate-reactivate"
                    (click)="reactivate(m)"
                  >
                    <mat-icon>restart_alt</mat-icon>{{ t('directDebit.mandates.reactivate') }}
                  </button>
                }
              }
            </mat-menu>
          </div>
        } @empty {
          <ot-empty-state [text]="t('directDebit.mandates.empty')" />
        }
      </section>
    </ng-container>
  `,
  styles: `
    .mandate {
      display: flex;
      justify-content: space-between;
      align-items: flex-start;
      gap: var(--ot-space-2);
      padding: var(--ot-space-2) 0;
      border-top: 1px solid var(--mat-sys-outline-variant);
    }
  `,
})
export class SepaMandatesSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly notify = inject(Notify);
  private readonly confirmations = inject(ConfirmationLauncher);

  readonly leaseId = input<number>();
  /** The lease, to give the mandate online by link (requirement 185). */
  readonly lease = input<LeaseResponse>();
  readonly unitAccountId = input<number>();
  /** Proposed account holder for new mandates. */
  readonly debtorName = input<string>();
  /** Administrators, managers and accountants. */
  readonly canEdit = input.required<boolean>();

  protected readonly target = signal<SepaMandateResponse | null>(null);
  protected readonly mandates = resource({
    params: () => ({ leaseId: this.leaseId(), unitAccountId: this.unitAccountId() }),
    loader: ({ params }) =>
      params.leaseId
        ? this.api.invoke(listLeaseMandates, { leaseId: params.leaseId })
        : this.api.invoke(listUnitAccountMandates, { unitAccountId: params.unitAccountId! }),
  });
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatIban = formatIban;
  protected readonly returnReason = returnReason;
  protected readonly mayConfirm = this.confirmations.may('SEPA_MANDATE');

  /** The tenant gives the pending mandate online with holder and IBAN (requirement 185, decision 535). */
  protected async sendForConfirmation(mandate: SepaMandateResponse): Promise<void> {
    await this.confirmations.forLease(this.lease()!, {
      kind: 'SEPA_MANDATE',
      subjectId: mandate.id,
    });
  }

  protected async edit(mandate?: SepaMandateResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<SepaMandateDialog, SepaMandateDialogData, SepaMandateResponse | 'reload'>(
          SepaMandateDialog,
          {
            data: {
              leaseId: this.leaseId(),
              unitAccountId: this.unitAccountId(),
              debtorName: this.debtorName(),
              mandate,
            },
          },
        )
        .afterClosed(),
    );
    if (saved) {
      this.mandates.reload();
    }
  }

  protected async form(mandate: SepaMandateResponse): Promise<void> {
    await this.run(async () =>
      saveFile(
        await this.api.invoke(downloadMandateForm, { id: mandate.id }),
        `SEPA-Mandat_${mandate.reference}.pdf`,
      ),
    );
  }

  protected async upload(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    const mandate = this.target();
    input.value = '';
    if (!file || !mandate) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(uploadSignedMandate, { id: mandate.id, body: { file } });
      this.notify.confirm(this.transloco.translate('directDebit.mandates.uploaded'));
    });
  }

  protected async revoke(mandate: SepaMandateResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'directDebit.mandates.revokeTitle',
      messageKey: 'directDebit.mandates.revokeMessage',
      messageParams: { reference: mandate.reference },
      confirmKey: 'directDebit.mandates.revoke',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(revokeMandate, { id: mandate.id, body: { version: mandate.version } }),
      );
    }
  }

  protected async reactivate(mandate: SepaMandateResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(reactivateMandate, { id: mandate.id, body: { version: mandate.version } }),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.mandates.reload());
    }
    this.mandates.reload();
  }
}
