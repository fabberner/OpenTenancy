import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  addDepositInterest,
  deleteDepositInterest,
  downloadDocument,
  getDepositAccount,
  releaseDepositRetention,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatMoney } from '../../core/format';
import { confirm } from '../../core/dialog/confirm-dialog';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals } from '../../core/forms/validation-messages';
import { DepositSettlementDialog } from './deposit-settlement-dialog';

/**
 * The money side of a lease's deposit (requirement 072): received, interest and balance, the interest entries, and
 * the settlement with its letters and the release of the retention.
 */
@Component({
  selector: 'ot-deposit-account',
  imports: [
    MatTooltipModule,
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'deposits'">
      @if (account.hasValue()) {
        @let a = account.value();
        <dl class="facts" data-testid="deposit-account">
          @if (a.instalments > 1) {
            <dt>{{ t('instalments') }}</dt>
            <dd>{{ a.instalments }}</dd>
          }
          <dt>{{ t('received') }}</dt>
          <dd data-testid="deposit-received">{{ money(a.received) }}</dd>
          @if (money_()) {
            <dt>{{ t('interest') }}</dt>
            <dd>{{ money(a.interest) }}</dd>
            <dt>{{ t('balance') }}</dt>
            <dd data-testid="deposit-balance">{{ money(a.balance) }}</dd>
          }
          <dt>{{ t('status') }}</dt>
          <dd data-testid="deposit-status">{{ t('statuses.' + a.status) }}</dd>
        </dl>
        @if (money_()) {
          @if (a.interestEntries.length > 0) {
            <ul class="interest" data-testid="deposit-interest">
              @for (i of a.interestEntries; track i.id) {
                <li>
                  {{ t('interestEntry', { date: date(i.date), amount: money(i.amount) }) }}
                  @if (canRecordInterest()) {
                    <button
                      matIconButton
                      type="button"
                      (click)="deleteInterest(i.id, i.version)"
                      [attr.aria-label]="t('deleteInterest')"
                      [matTooltip]="t('deleteInterest')"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                  }
                </li>
              }
            </ul>
          }
          @if (canRecordInterest() && !a.settlement) {
            <form [formGroup]="interestForm" (ngSubmit)="addInterest()" class="row">
              <mat-form-field>
                <mat-label>{{ t('interestDate') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="interestPicker"
                  formControlName="date"
                  data-testid="interest-date"
                />
                <mat-datepicker-toggle matIconSuffix [for]="interestPicker" />
                <mat-datepicker #interestPicker />
              </mat-form-field>
              <mat-form-field class="amount">
                <mat-label>{{ t('interestAmount') }}</mat-label>
                <input
                  matInput
                  type="number"
                  step="0.01"
                  formControlName="amount"
                  data-testid="interest-amount"
                />
                <span matTextSuffix>€</span>
              </mat-form-field>
              <button matButton type="submit" [disabled]="busy()" data-testid="interest-add">
                {{ t('recordInterest') }}
              </button>
            </form>
          }
        }
        @if (a.settlement; as s) {
          <div class="settlement" data-testid="deposit-settlement">
            <strong>{{ t('settlement.' + s.status) }}</strong>
            @if (s.status !== 'DRAFT') {
              <span>
                {{
                  t('settlementSummary', {
                    offset: money(s.offset),
                    retention: money(s.retention),
                    payout: money(s.payout),
                  })
                }}
              </span>
            }
            @if (s.releasedAt) {
              <span>
                {{
                  t('releaseSummary', {
                    offset: money(s.releaseOffset),
                    payout: money(s.releasePayout),
                  })
                }}
              </span>
            }
          </div>
        }
        <div class="actions">
          @if (
            a.settlementPossible &&
            (!a.settlement || a.settlement.status === 'DRAFT') &&
            currentUser.canEditAccounting()
          ) {
            <button matButton type="button" (click)="settle()" data-testid="deposit-settle">
              <mat-icon>calculate</mat-icon>
              {{ t(a.settlement ? 'continueSettlement' : 'settle') }}
            </button>
          }
          @if (a.settlement?.letterDocumentId; as id) {
            <button matButton type="button" (click)="letter(id)" data-testid="deposit-letter">
              <mat-icon>description</mat-icon>{{ t('letter') }}
            </button>
          }
          @if (a.settlement?.releaseLetterDocumentId; as id) {
            <button
              matButton
              type="button"
              (click)="letter(id)"
              data-testid="deposit-release-letter"
            >
              <mat-icon>description</mat-icon>{{ t('releaseLetter') }}
            </button>
          }
          @if (
            a.settlement?.status === 'FINAL' &&
            (a.settlement?.retention ?? 0) > 0 &&
            currentUser.canApproveAccounting()
          ) {
            <button
              matButton
              type="button"
              (click)="release()"
              [disabled]="busy()"
              data-testid="deposit-release"
            >
              <mat-icon>lock_open</mat-icon>{{ t('release') }}
            </button>
          }
        </div>
      }
    </ng-container>
  `,
  styles: `
    .facts {
      margin: var(--ot-space-2) 0;
    }
    .interest {
      margin: 0 0 var(--ot-space-2);
      padding-left: 20px;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
    .amount {
      width: 140px;
    }
    .settlement {
      display: flex;
      flex-direction: column;
      gap: 2px;
      margin: var(--ot-space-2) 0;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1);
    }
  `,
})
export class DepositAccount {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly leaseId = input.required<number>();
  /** Changes of the deposit itself (type, amount) reload the account. */
  readonly depositVersion = input<number>();

  protected readonly busy = signal(false);
  protected readonly account = resource({
    params: () => ({ leaseId: this.leaseId(), version: this.depositVersion() }),
    loader: ({ params }) => this.api.invoke(getDepositAccount, { leaseId: params.leaseId }),
  });
  protected readonly money_ = computed(() => {
    const type = this.account.hasValue() ? this.account.value().type : '';
    return type === 'CASH' || type === 'SAVINGS_ACCOUNT';
  });
  protected readonly canRecordInterest = computed(
    () => this.currentUser.canEditMasterData() || this.currentUser.canEditAccounting(),
  );
  protected readonly interestForm = new FormGroup({
    date: new FormControl('', { nonNullable: true, validators: Validators.required }),
    amount: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
  });

  protected money(value: number | null | undefined): string {
    return formatMoney(value ?? 0, this.transloco.getActiveLang());
  }

  protected date(value: string | null | undefined): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected async addInterest(): Promise<void> {
    if (this.interestForm.invalid) {
      this.interestForm.markAllAsTouched();
      return;
    }
    const v = this.interestForm.getRawValue();
    await this.run(async () => {
      this.account.set(
        await this.api.invoke(addDepositInterest, {
          leaseId: this.leaseId(),
          body: { date: v.date, amount: v.amount! },
        }),
      );
      this.interestForm.reset();
    });
  }

  protected async deleteInterest(id: number, version: number): Promise<void> {
    await this.run(async () =>
      this.account.set(
        await this.api.invoke(deleteDepositInterest, {
          leaseId: this.leaseId(),
          interestId: id,
          version,
        }),
      ),
    );
  }

  protected settle(): void {
    if (!this.account.hasValue()) {
      return;
    }
    this.dialog
      .open(DepositSettlementDialog, {
        data: { leaseId: this.leaseId(), account: this.account.value() },
        autoFocus: false,
      })
      .afterClosed()
      .subscribe((result) => {
        if (result === 'reload') {
          this.account.reload();
        } else if (result) {
          this.account.set(result);
        }
      });
  }

  protected async release(): Promise<void> {
    const settlement = this.account.hasValue() ? this.account.value().settlement : undefined;
    if (!settlement) {
      return;
    }
    const ok = await confirm(this.dialog, {
      titleKey: 'deposits.releaseTitle',
      messageKey: 'deposits.releaseMessage',
      confirmKey: 'deposits.release',
    });
    if (!ok) {
      return;
    }
    await this.run(async () =>
      this.account.set(
        await this.api.invoke(releaseDepositRetention, {
          leaseId: this.leaseId(),
          body: { version: settlement.version },
        }),
      ),
    );
  }

  protected async letter(documentId: number): Promise<void> {
    const content = await this.api.invoke(downloadDocument, { id: documentId });
    saveFile(
      new Blob([content], { type: 'application/pdf' }),
      `Kautionsabrechnung-${this.leaseId()}.pdf`,
    );
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.interestForm, () => this.account.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
