import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatListModule } from '@angular/material/list';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  BillPaymentSuggestion,
  BillResponse,
  linkBillPayment,
  listBillPaymentSuggestions,
} from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { EmptyState } from '../../core/layout/empty-state';

/** Link an open outgoing payment to a bill, chosen from suggestions (requirement 012, decision 49). */
@Component({
  selector: 'ot-bill-payment-dialog',
  imports: [
    EmptyState,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatListModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('bills.payment.title') }}</h2>
      <mat-dialog-content class="content">
        <p class="hint">{{ t('bills.payment.hint') }}</p>
        @if (suggestions.hasValue()) {
          @for (s of suggestions.value(); track s.paymentId) {
            <button
              matButton="outlined"
              type="button"
              class="suggestion"
              [attr.data-testid]="'bill-payment-' + s.paymentId"
              [disabled]="saving()"
              (click)="link(s)"
            >
              {{ formatDate(s.bookingDate, lang) }} · {{ formatMoney(s.amount, lang) }} ·
              {{ s.counterpartyName || '–' }}
              @if (s.amountMatches) {
                · {{ t('bills.payment.amountMatches') }}
              }
              @if (s.ibanMatches) {
                · {{ t('bills.payment.ibanMatches') }}
              }
            </button>
          } @empty {
            <ot-empty-state [text]="t('bills.payment.none')" data-testid="bill-payment-none" />
          }
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .suggestion {
      justify-content: flex-start;
      margin-bottom: var(--ot-space-2);
      width: 100%;
    }
  `,
})
export class BillPaymentDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<BillPaymentDialog, BillResponse | 'reload'>>(MatDialogRef);
  protected readonly bill = inject<BillResponse>(MAT_DIALOG_DATA);

  protected readonly suggestions = resource({
    loader: () => this.api.invoke(listBillPaymentSuggestions, { id: this.bill.id }),
  });
  protected readonly saving = signal(false);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected async link(suggestion: BillPaymentSuggestion): Promise<void> {
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(linkBillPayment, {
        id: this.bill.id,
        body: { paymentId: suggestion.paymentId, version: this.bill.version },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
