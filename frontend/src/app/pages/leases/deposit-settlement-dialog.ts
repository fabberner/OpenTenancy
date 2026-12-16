import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatStepperModule } from '@angular/material/stepper';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { map } from 'rxjs';

import {
  Api,
  DepositAccountResponse,
  DepositDeductionRequest,
  finalizeDepositSettlement,
  saveDepositSettlement,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney } from '../../core/format';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { formatIban, ibanValidator } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals } from '../../core/forms/validation-messages';
import { openItemKey, settlementPreview } from './deposits';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

export interface DepositSettlementData {
  readonly leaseId: number;
  readonly account: DepositAccountResponse;
}

type ItemForm = FormGroup<{
  chargeId: FormControl<number>;
  selected: FormControl<boolean>;
  amount: FormControl<number | null>;
  reason: FormControl<string>;
  open: FormControl<number>;
}>;

type OtherForm = FormGroup<{
  reason: FormControl<string>;
  amount: FormControl<number | null>;
}>;

function other(reason = '', amount: number | null = null): OtherForm {
  return new FormGroup({
    reason: new FormControl(reason, { nonNullable: true, validators: [Validators.required] }),
    amount: new FormControl<number | null>(amount, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
  });
}

/**
 * Deposit settlement (requirement 072), a wizard: balance, open items, other deductions, retention, result. Saving
 * keeps a draft; users with ACCOUNTING_APPROVE finalize it, which offsets the deductions and writes the letter.
 */
@Component({
  selector: 'ot-deposit-settlement-dialog',
  imports: [
    EmptyState,
    Notice,
    MatTooltipModule,
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatStepperModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'deposits.settlement'">
      <h2 mat-dialog-title>{{ t('title') }}</h2>
      <mat-dialog-content class="content">
        <mat-stepper orientation="vertical" [linear]="false" #stepper>
          <mat-step [label]="t('steps.balance')">
            <dl class="facts" data-testid="settlement-balance">
              <dt>{{ t('amount') }}</dt>
              <dd>{{ money(account.amount) }}</dd>
              <dt>{{ t('received') }}</dt>
              <dd>{{ money(account.received) }}</dd>
              <dt>{{ t('interest') }}</dt>
              <dd>{{ money(account.interest) }}</dd>
              <dt>{{ t('balance') }}</dt>
              <dd>
                <strong>{{ money(account.balance) }}</strong>
              </dd>
            </dl>
            @if (!money_) {
              <p class="hint">{{ t('guaranteeHint') }}</p>
              <form [formGroup]="guarantee" class="row">
                <mat-form-field>
                  <mat-label>{{ t('guaranteeReturned') }}</mat-label>
                  <input matInput [matDatepicker]="returned" formControlName="returnedDate" />
                  <mat-datepicker-toggle matIconSuffix [for]="returned" />
                  <mat-datepicker #returned />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('guaranteeClaim') }}</mat-label>
                  <input matInput type="number" step="0.01" formControlName="claim" />
                  <span matTextSuffix>€</span>
                </mat-form-field>
              </form>
            }
            <div class="step-actions">
              <button matButton="filled" matStepperNext type="button">{{ t('next') }}</button>
            </div>
          </mat-step>
          @if (money_) {
            <mat-step [label]="t('steps.openItems')">
              @if (items.length === 0) {
                <ot-empty-state [text]="t('noOpenItems')" />
              } @else {
                <p class="hint">{{ t('openItemsHint') }}</p>
              }
              @for (item of items.controls; track item.value.chargeId; let i = $index) {
                <div class="row item" [formGroup]="item">
                  <mat-checkbox
                    formControlName="selected"
                    [attr.data-testid]="'settlement-item-' + i"
                  >
                    {{ item.value.reason }} · {{ money(item.value.open) }}
                  </mat-checkbox>
                  <mat-form-field class="amount">
                    <mat-label>{{ t('deduction') }}</mat-label>
                    <input matInput type="number" step="0.01" formControlName="amount" />
                    <span matTextSuffix>€</span>
                  </mat-form-field>
                </div>
              }
              <div class="step-actions">
                <button matButton matStepperPrevious type="button">{{ t('back') }}</button>
                <button matButton="filled" matStepperNext type="button">{{ t('next') }}</button>
              </div>
            </mat-step>
            <mat-step [label]="t('steps.other')">
              @for (row of others.controls; track $index; let i = $index) {
                <div class="row" [formGroup]="row">
                  <mat-form-field class="reason">
                    <mat-label>{{ t('reason') }}</mat-label>
                    <input
                      matInput
                      formControlName="reason"
                      [attr.data-testid]="'settlement-other-reason-' + i"
                    />
                  </mat-form-field>
                  <mat-form-field class="amount">
                    <mat-label>{{ t('deduction') }}</mat-label>
                    <input
                      matInput
                      type="number"
                      step="0.01"
                      formControlName="amount"
                      [attr.data-testid]="'settlement-other-amount-' + i"
                    />
                    <span matTextSuffix>€</span>
                  </mat-form-field>
                  <button
                    matIconButton
                    type="button"
                    (click)="others.removeAt(i)"
                    [attr.aria-label]="t('remove')"
                    [matTooltip]="t('remove')"
                  >
                    <mat-icon>delete</mat-icon>
                  </button>
                </div>
              }
              <button
                matButton
                type="button"
                (click)="others.push(other())"
                data-testid="settlement-add-other"
              >
                <mat-icon>add</mat-icon>{{ t('addOther') }}
              </button>
              <div class="step-actions">
                <button matButton matStepperPrevious type="button">{{ t('back') }}</button>
                <button matButton="filled" matStepperNext type="button">{{ t('next') }}</button>
              </div>
            </mat-step>
            <mat-step [label]="t('steps.retention')">
              <p class="hint">{{ t('retentionHint') }}</p>
              <form [formGroup]="retention" class="row">
                <mat-form-field class="amount">
                  <mat-label>{{ t('retention') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    step="0.01"
                    formControlName="amount"
                    data-testid="settlement-retention"
                  />
                  <span matTextSuffix>€</span>
                </mat-form-field>
                <mat-form-field class="reason">
                  <mat-label>{{ t('reason') }}</mat-label>
                  <input
                    matInput
                    formControlName="reason"
                    data-testid="settlement-retention-reason"
                  />
                </mat-form-field>
              </form>
              <div class="step-actions">
                <button matButton matStepperPrevious type="button">{{ t('back') }}</button>
                <button
                  matButton="filled"
                  matStepperNext
                  type="button"
                  data-testid="settlement-to-result"
                >
                  {{ t('next') }}
                </button>
              </div>
            </mat-step>
          }
          <mat-step [label]="t('steps.result')">
            @let p = preview();
            <dl class="facts" data-testid="settlement-result">
              <dt>{{ t('balance') }}</dt>
              <dd>{{ money(account.balance) }}</dd>
              <dt>{{ t('offset') }}</dt>
              <dd>− {{ money(p.offset) }}</dd>
              <dt>{{ t('retention') }}</dt>
              <dd>− {{ money(p.retention) }}</dd>
              <dt>{{ t('payout') }}</dt>
              <dd data-testid="settlement-payout">
                <strong>{{ money(p.payout) }}</strong>
              </dd>
            </dl>
            @if (p.remainingClaim > 0) {
              <ot-notice tone="warning" data-testid="settlement-remaining">
                {{ t('remainingClaim', { amount: money(p.remainingClaim) }) }}
              </ot-notice>
            }
            @if (money_) {
              <form [formGroup]="payout">
                @if (account.tenantIbans.length > 0) {
                  <mat-form-field class="wide">
                    <mat-label>{{ t('tenantAccount') }}</mat-label>
                    <mat-select formControlName="known">
                      @for (iban of account.tenantIbans; track iban) {
                        <mat-option [value]="iban">{{ iban_(iban) }}</mat-option>
                      }
                      <mat-option value="">{{ t('otherAccount') }}</mat-option>
                    </mat-select>
                  </mat-form-field>
                }
                @if (!payout.value.known) {
                  <mat-form-field class="wide">
                    <mat-label>{{ t('iban') }}</mat-label>
                    <input matInput formControlName="iban" data-testid="settlement-iban" />
                  </mat-form-field>
                }
              </form>
            }
            <p class="hint">{{ t(canApprove() ? 'finalizeHint' : 'draftHint') }}</p>
            <div class="step-actions">
              <button matButton matStepperPrevious type="button">{{ t('back') }}</button>
            </div>
          </mat-step>
        </mat-stepper>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton
          type="button"
          (click)="save(false)"
          [disabled]="busy()"
          data-testid="settlement-save"
        >
          {{ t('saveDraft') }}
        </button>
        @if (canApprove()) {
          <button
            matButton="filled"
            type="button"
            (click)="save(true)"
            [disabled]="busy()"
            data-testid="settlement-finalize"
          >
            {{ t('finalize') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(640px, 85vw);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: baseline;
    }
    .item mat-checkbox {
      flex: 1 1 260px;
    }
    .amount {
      width: 160px;
    }
    .reason {
      flex: 1 1 260px;
    }
    .wide {
      width: 100%;
      max-width: 420px;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content auto;
      gap: var(--ot-space-1) var(--ot-space-5);
    }
    .facts dd {
      margin: 0;
      text-align: right;
    }
    .step-actions {
      display: flex;
      gap: var(--ot-space-2);
      margin-top: var(--ot-space-2);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class DepositSettlementDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);
  private readonly dialogRef =
    inject<MatDialogRef<DepositSettlementDialog, DepositAccountResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<DepositSettlementData>(MAT_DIALOG_DATA);
  protected readonly account = this.data.account;
  protected readonly money_ =
    this.account.type === 'CASH' || this.account.type === 'SAVINGS_ACCOUNT';
  protected readonly canApprove = this.currentUser.canApproveAccounting;
  protected readonly busy = signal(false);
  protected readonly other = other;

  private readonly draft = this.account.settlement;
  protected readonly items = new FormArray<ItemForm>(
    this.account.openItems.map((item) => {
      const saved = this.draft?.deductions.find((d) => d.chargeId === item.chargeId);
      return new FormGroup({
        chargeId: new FormControl(item.chargeId, { nonNullable: true }),
        // Suggested: every open item, unless a saved draft says otherwise.
        selected: new FormControl(this.draft ? saved !== undefined : true, { nonNullable: true }),
        amount: new FormControl<number | null>(saved?.amount ?? item.open, [
          Validators.min(0.01),
          Validators.max(item.open),
          maxDecimals(2),
        ]),
        reason: new FormControl(this.itemLabel(item), { nonNullable: true }),
        open: new FormControl(item.open, { nonNullable: true }),
      });
    }),
  );
  protected readonly others = new FormArray<OtherForm>(
    (this.draft?.deductions ?? [])
      .filter((d) => d.kind === 'OTHER')
      .map((d) => other(d.reason, d.amount)),
  );
  protected readonly retention = new FormGroup({
    amount: new FormControl<number | null>(this.draft?.retention ?? 0, [
      Validators.min(0),
      maxDecimals(2),
    ]),
    reason: new FormControl(this.draft?.retentionReason ?? '', { nonNullable: true }),
  });
  protected readonly payout = new FormGroup({
    known: new FormControl(
      this.draft?.payoutIban && this.account.tenantIbans.includes(this.draft.payoutIban)
        ? this.draft.payoutIban
        : (this.account.tenantIbans[0] ?? ''),
      { nonNullable: true },
    ),
    iban: new FormControl(
      this.draft?.payoutIban && !this.account.tenantIbans.includes(this.draft.payoutIban)
        ? this.draft.payoutIban
        : '',
      { nonNullable: true, validators: ibanValidator },
    ),
  });
  protected readonly guarantee = new FormGroup({
    returnedDate: new FormControl(this.draft?.guaranteeReturnedDate ?? '', { nonNullable: true }),
    claim: new FormControl<number | null>(this.draft?.guaranteeClaimAmount ?? null, [
      Validators.min(0.01),
      maxDecimals(2),
    ]),
  });

  /** A new number on every change: a signal ignores a value equal to the previous one. */
  private revision = 0;
  private readonly changes = toSignal(
    new FormGroup({
      items: this.items,
      others: this.others,
      retention: this.retention,
    }).valueChanges.pipe(map(() => ++this.revision)),
    { initialValue: 0 },
  );
  protected readonly preview = computed(() => {
    this.changes();
    return settlementPreview(
      this.account.balance,
      this.deductions().map((d) => d.amount),
      this.money_ ? (this.retention.value.amount ?? 0) : 0,
    );
  });

  private itemLabel(item: DepositAccountResponse['openItems'][number]): string {
    const lang = this.transloco.getActiveLang();
    return `${this.transloco.translate(openItemKey(item))} ${formatDate(item.dueDate, lang)}`;
  }

  private deductions(): DepositDeductionRequest[] {
    if (!this.money_) {
      return [];
    }
    const open: DepositDeductionRequest[] = this.items.controls
      .filter((c) => c.value.selected && (c.value.amount ?? 0) > 0)
      .map((c) => ({
        kind: 'OPEN_ITEM',
        chargeId: c.value.chargeId!,
        reason: c.value.reason!,
        amount: c.value.amount!,
      }));
    const rest: DepositDeductionRequest[] = this.others.controls
      .filter((c) => (c.value.amount ?? 0) > 0)
      .map((c) => ({ kind: 'OTHER', reason: c.value.reason!.trim(), amount: c.value.amount! }));
    return [...open, ...rest];
  }

  protected money(value: number | null | undefined): string {
    return formatMoney(value ?? 0, this.transloco.getActiveLang());
  }

  protected iban_(value: string): string {
    return formatIban(value);
  }

  protected async save(finalize: boolean): Promise<void> {
    const forms = [this.items, this.others, this.retention, this.payout, this.guarantee];
    if (forms.some((f) => f.invalid)) {
      forms.forEach((f) => f.markAllAsTouched());
      return;
    }
    const payoutIban = this.payout.value.known || this.payout.value.iban?.trim() || undefined;
    this.busy.set(true);
    try {
      let saved = await this.api.invoke(saveDepositSettlement, {
        leaseId: this.data.leaseId,
        body: {
          deductions: this.deductions(),
          retention: this.money_ ? (this.retention.value.amount ?? 0) : 0,
          ...(this.retention.value.reason?.trim()
            ? { retentionReason: this.retention.value.reason.trim() }
            : {}),
          ...(payoutIban ? { payoutIban } : {}),
          ...(this.guarantee.value.returnedDate
            ? { guaranteeReturnedDate: this.guarantee.value.returnedDate }
            : {}),
          ...(this.guarantee.value.claim
            ? { guaranteeClaimAmount: this.guarantee.value.claim }
            : {}),
          ...(this.draft ? { version: this.draft.version } : {}),
        },
      });
      if (finalize) {
        saved = await this.api.invoke(finalizeDepositSettlement, {
          leaseId: this.data.leaseId,
          body: { version: saved.settlement!.version },
        });
      }
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.busy.set(false);
    }
  }
}
