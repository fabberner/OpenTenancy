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
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  FeeResponse,
  PayoutResponse,
  createOwnerPayout,
  deleteManagementFee,
  deleteOwnerPayout,
  listManagementFees,
  listOwnerPayoutCandidates,
  listOwnerPayouts,
  listPropertyOwnerships,
  saveManagementFee,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatDate, formatMoney } from '../../core/format';
import { Money } from '../../core/money';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { EmptyState } from '../../core/layout/empty-state';

export const UNIT_TYPES = ['APARTMENT', 'COMMERCIAL', 'PARKING_SPACE', 'GARAGE', 'CELLAR', 'OTHER'];

/**
 * Management fees and payouts to owners of a property (requirement 023, decisions 77 and 78), the inputs of the
 * owner statement besides payments and bills.
 */
@Component({
  selector: 'ot-owner-accounting-section',
  imports: [
    EmptyState,
    Money,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="section" data-testid="owner-accounting">
        <h2>{{ t('ownerStatements.section.title') }}</h2>

        <h3>{{ t('ownerStatements.section.fees') }}</h3>
        <p class="hint">{{ t('ownerStatements.section.feesHint') }}</p>
        <table
          mat-table
          class="table"
          [dataSource]="fees.hasValue() ? fees.value() : []"
          data-testid="fees"
        >
          <ng-container matColumnDef="unitType">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.unitType') }}</th>
            <td mat-cell *matCellDef="let f">{{ t('ownerStatements.unitTypes.' + f.unitType) }}</td>
          </ng-container>
          <ng-container matColumnDef="amount">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.monthlyNet') }}</th>
            <td mat-cell *matCellDef="let f">{{ formatMoney(f.monthlyNetAmount, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="validFrom">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.validFrom') }}</th>
            <td mat-cell *matCellDef="let f">{{ formatDate(f.validFrom, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let f" class="row-actions">
              @if (canEdit()) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('common.delete')"
                  [matTooltip]="t('common.delete')"
                  (click)="removeFee(f)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="feeColumns"></tr>
          <tr mat-row *matRowDef="let row; columns: feeColumns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="feeColumns.length">
              {{ t('ownerStatements.section.noFees') }}
            </td>
          </tr>
        </table>
        @if (canEdit()) {
          <form class="row" [formGroup]="feeForm" (ngSubmit)="saveFee()">
            <mat-form-field>
              <mat-label>{{ t('ownerStatements.section.unitType') }}</mat-label>
              <mat-select formControlName="unitType" data-testid="fee-unit-type">
                @for (type of unitTypes; track type) {
                  <mat-option [value]="type">{{
                    t('ownerStatements.unitTypes.' + type)
                  }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ownerStatements.section.monthlyNet') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.01"
                formControlName="amount"
                data-testid="fee-amount"
              />
            </mat-form-field>
            <mat-form-field otMonthField>
              <mat-label>{{ t('ownerStatements.section.validFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerMonth"
                matInput
                formControlName="month"
                data-testid="fee-month"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerMonth" />
              <mat-datepicker #pickerMonth otMonthPicker />
            </mat-form-field>
            <button
              matButton="outlined"
              type="submit"
              data-testid="fee-save"
              [disabled]="feeForm.invalid || busy()"
            >
              {{ t('common.save') }}
            </button>
          </form>
        }

        <h3>{{ t('ownerStatements.section.payouts') }}</h3>
        <table
          mat-table
          class="table"
          [dataSource]="payouts.hasValue() ? payouts.value() : []"
          data-testid="payouts"
        >
          <ng-container matColumnDef="date">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.date') }}</th>
            <td mat-cell *matCellDef="let p">{{ formatDate(p.bookingDate, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="owner">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.owner') }}</th>
            <td mat-cell *matCellDef="let p">{{ p.ownerName }}</td>
          </ng-container>
          <ng-container matColumnDef="amount">
            <th mat-header-cell *matHeaderCellDef>{{ t('ownerStatements.section.amount') }}</th>
            <td mat-cell *matCellDef="let p">
              <ot-money [amount]="p.amount" direction="out" />
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let p" class="row-actions">
              @if (canEdit()) {
                <button
                  matIconButton
                  type="button"
                  [attr.aria-label]="t('ownerStatements.section.unlink')"
                  [matTooltip]="t('ownerStatements.section.unlink')"
                  (click)="unlink(p)"
                >
                  <mat-icon>link_off</mat-icon>
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="payoutColumns"></tr>
          <tr mat-row *matRowDef="let row; columns: payoutColumns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="payoutColumns.length">
              {{ t('ownerStatements.section.noPayouts') }}
            </td>
          </tr>
        </table>
        @if (canEdit() && candidates.hasValue() && candidates.value().length === 0) {
          <!-- Requirement 149: say why there is nothing to choose instead of an empty selection. -->
          <ot-empty-state
            [text]="t('ownerStatements.section.noCandidates')"
            data-testid="payout-none"
          />
        } @else if (canEdit()) {
          <form class="row" [formGroup]="payoutForm" (ngSubmit)="link()">
            <mat-form-field class="wide">
              <mat-label>{{ t('ownerStatements.section.payment') }}</mat-label>
              <mat-select
                formControlName="paymentId"
                data-testid="payout-payment"
                (selectionChange)="suggest($event.value)"
              >
                @for (c of candidates.hasValue() ? candidates.value() : []; track c.paymentId) {
                  <mat-option [value]="c.paymentId">
                    {{ formatDate(c.bookingDate, lang) }} · {{ formatMoney(c.amount, lang) }} ·
                    {{ c.counterpartyName ?? '' }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ownerStatements.section.owner') }}</mat-label>
              <mat-select formControlName="ownerContactId" data-testid="payout-owner">
                @for (o of owners(); track o.id) {
                  <mat-option [value]="o.id">{{ o.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <button
              matButton="outlined"
              type="submit"
              data-testid="payout-link"
              [disabled]="payoutForm.invalid || busy()"
            >
              {{ t('ownerStatements.section.link') }}
            </button>
          </form>
        }
      </section>
    </ng-container>
  `,
  styles: `
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: baseline;
    }
    .wide {
      min-width: min(26rem, 100%);
    }
    .table {
      width: 100%;
      margin-bottom: var(--ot-space-3);
    }
    .row-actions {
      text-align: end;
    }
    .hint,
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class OwnerAccountingSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  /** Accounting users of a property that is not archived. */
  readonly canEdit = input(false);

  protected readonly fees = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listManagementFees, params),
  });
  protected readonly payouts = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listOwnerPayouts, params),
  });
  protected readonly candidates = resource({
    params: () => (this.canEdit() ? { propertyId: this.propertyId() } : undefined),
    loader: ({ params }) => this.api.invoke(listOwnerPayoutCandidates, params),
  });
  private readonly ownerships = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listPropertyOwnerships, params),
  });
  /** Owners of the property, each once. */
  protected readonly owners = computed(() => {
    const seen = new Map<number, string>();
    for (const o of this.ownerships.hasValue() ? this.ownerships.value().ownerships : []) {
      seen.set(o.ownerContactId, o.ownerName);
    }
    return [...seen].map(([id, name]) => ({ id, name }));
  });

  protected readonly unitTypes = UNIT_TYPES;
  protected readonly feeColumns = ['unitType', 'amount', 'validFrom', 'actions'];
  protected readonly payoutColumns = ['date', 'owner', 'amount', 'actions'];
  protected readonly busy = signal(false);
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly feeForm = new FormGroup({
    unitType: new FormControl('APARTMENT', { nonNullable: true }),
    amount: new FormControl<number | null>(null, [Validators.required, Validators.min(0)]),
    month: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  protected readonly payoutForm = new FormGroup({
    paymentId: new FormControl<number | null>(null, Validators.required),
    ownerContactId: new FormControl<number | null>(null, Validators.required),
  });

  protected suggest(paymentId: number): void {
    const candidate = (this.candidates.hasValue() ? this.candidates.value() : []).find(
      (c) => c.paymentId === paymentId,
    );
    if (candidate?.suggestedOwnerId) {
      this.payoutForm.controls.ownerContactId.setValue(candidate.suggestedOwnerId);
    }
  }

  protected async saveFee(): Promise<void> {
    const value = this.feeForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(saveManagementFee, {
        propertyId: this.propertyId(),
        body: {
          unitType: value.unitType,
          monthlyNetAmount: value.amount!,
          validFrom: `${value.month}-01`,
        },
      });
      this.feeForm.reset({ unitType: value.unitType, amount: null, month: '' });
    });
  }

  protected async removeFee(fee: FeeResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(deleteManagementFee, {
        propertyId: this.propertyId(),
        id: fee.id,
        version: fee.version,
      }),
    );
  }

  protected async link(): Promise<void> {
    const value = this.payoutForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(createOwnerPayout, {
        propertyId: this.propertyId(),
        body: { paymentId: value.paymentId!, ownerContactId: value.ownerContactId! },
      });
      this.payoutForm.reset();
    });
  }

  protected async unlink(payout: PayoutResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'ownerStatements.section.unlinkTitle',
      messageKey: 'ownerStatements.section.unlinkMessage',
      confirmKey: 'ownerStatements.section.unlink',
    });
    if (confirmed) {
      await this.run(() => this.api.invoke(deleteOwnerPayout, { id: payout.id }));
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
      this.fees.reload();
      this.payouts.reload();
      this.candidates.reload();
    }
  }
}
