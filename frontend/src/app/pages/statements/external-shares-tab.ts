import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';

import {
  Api,
  ExternalShareDto,
  ExternalSharesResponse,
  getExternalShares,
  saveExternalShares,
} from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals } from '../../core/forms/validation-messages';

type Amount = FormControl<number | null>;

function amount(value?: number | null): Amount {
  return new FormControl<number | null>(value ?? null, [Validators.min(0), maxDecimals(2)]);
}

/**
 * Heating and hot water amounts of the metering service per unit and occupant period, with the total of the
 * metering service statement for comparison (requirement 014).
 */
@Component({
  selector: 'ot-external-shares-tab',
  imports: [
    EmptyState,
    ReactiveFormsModule,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <p class="hint">{{ t('statements.external.hint') }}</p>
      @if (view.hasValue()) {
        @let v = view.value();
        @if (!v.costTypes.length) {
          <ot-empty-state icon="calculate" [text]="t('statements.external.none')" />
        } @else {
          <div class="totals">
            @for (c of v.costTypes; track c.id; let col = $index) {
              <div class="total" [attr.data-testid]="'external-total-' + c.id">
                <strong>{{ c.name }}</strong>
                <span class="hint">
                  {{ t('statements.external.bills', { amount: formatMoney(c.billTotal, lang) }) }}
                </span>
                <mat-form-field subscriptSizing="dynamic">
                  <mat-label>{{ t('statements.external.total') }}</mat-label>
                  <input
                    matInput
                    type="number"
                    min="0"
                    step="0.01"
                    [formControl]="totals[col]"
                    [attr.data-testid]="'external-total-input-' + c.id"
                  />
                  <span matTextSuffix>€</span>
                </mat-form-field>
                <span
                  [class.error]="difference(col) !== 0"
                  [attr.data-testid]="'external-entered-' + c.id"
                >
                  {{
                    t('statements.external.entered', { amount: formatMoney(entered(col), lang) })
                  }}
                  @if (difference(col) !== 0) {
                    ·
                    {{
                      t('statements.external.difference', {
                        amount: formatMoney(difference(col), lang),
                      })
                    }}
                  }
                </span>
              </div>
            }
          </div>
          <table class="table grid" data-testid="external-table">
            <thead>
              <tr>
                <th>{{ t('statements.external.unit') }}</th>
                <th>{{ t('statements.external.occupant') }}</th>
                @for (c of v.costTypes; track c.id) {
                  <th>{{ c.name }}</th>
                  <th>{{ t('statements.external.labor') }}</th>
                }
              </tr>
            </thead>
            <tbody>
              @for (o of v.occupancies; track $index; let row = $index) {
                <tr [attr.data-testid]="'external-row-' + row">
                  <td>{{ o.unitName }}</td>
                  <td>
                    @if (o.leaseId) {
                      {{ o.tenantNames?.join('; ') }}
                      <div class="hint">{{ o.leaseReference }}</div>
                    } @else {
                      <span class="hint">{{ t('statements.vacancy') }}</span>
                    }
                    <div class="hint">
                      {{ formatDate(o.periodFrom, lang) }} – {{ formatDate(o.periodTo, lang) }}
                    </div>
                  </td>
                  @for (c of v.costTypes; track c.id; let col = $index) {
                    <td>
                      <input
                        class="cell"
                        type="number"
                        min="0"
                        step="0.01"
                        [formControl]="amounts[row][col]"
                        [attr.aria-label]="c.name + ' ' + o.unitName"
                        [attr.data-testid]="'external-amount-' + row + '-' + c.id"
                      />
                    </td>
                    <td>
                      <input
                        class="cell"
                        type="number"
                        min="0"
                        step="0.01"
                        [formControl]="labors[row][col]"
                        [attr.aria-label]="t('statements.external.labor') + ' ' + o.unitName"
                      />
                    </td>
                  }
                </tr>
              }
            </tbody>
          </table>
          @if (editable()) {
            <div class="actions">
              <button
                matButton="filled"
                type="button"
                data-testid="external-save"
                [disabled]="saving()"
                (click)="save(v)"
              >
                {{ t('common.save') }}
              </button>
            </div>
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .totals {
      display: flex;
      gap: var(--ot-space-5);
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-4);
    }
    .total {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
    }
    .grid {
      border-collapse: collapse;
    }
    .grid th,
    .grid td {
      text-align: start;
      padding: var(--ot-space-1) var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      vertical-align: top;
    }
    .cell {
      width: 7rem;
      font: inherit;
      text-align: end;
    }
    .actions {
      margin-top: var(--ot-space-4);
    }
  `,
})
export class ExternalSharesTab {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  readonly runId = input.required<number>();
  readonly editable = input.required<boolean>();
  /** Emitted after saving, so the run page can recalculate or reload. */
  readonly saved = output<void>();

  protected readonly view = resource({
    params: () => ({ id: this.runId() }),
    loader: ({ params }) => this.api.invoke(getExternalShares, params),
  });
  protected readonly saving = signal(false);
  /** Inputs per occupancy (row) and cost type (column), rebuilt when the data is loaded. */
  protected readonly grid = computed(() =>
    this.view.hasValue() ? this.build(this.view.value()) : null,
  );
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected get amounts(): Amount[][] {
    return this.grid()?.amounts ?? [];
  }

  protected get labors(): Amount[][] {
    return this.grid()?.labors ?? [];
  }

  protected get totals(): Amount[] {
    return this.grid()?.totals ?? [];
  }

  protected entered(col: number): number {
    return this.amounts.reduce((sum, row) => sum + (row[col]?.value ?? 0), 0);
  }

  /** Entered minus total of the metering service; 0 without total. */
  protected difference(col: number): number {
    const total = this.totals[col]?.value;
    return total === null || total === undefined
      ? 0
      : Math.round((this.entered(col) - total) * 100) / 100;
  }

  protected async save(view: ExternalSharesResponse): Promise<void> {
    const invalid = [...this.amounts.flat(), ...this.labors.flat(), ...this.totals].some(
      (c) => c.invalid,
    );
    if (invalid) {
      return;
    }
    const shares: ExternalShareDto[] = [];
    view.occupancies.forEach((o, row) =>
      view.costTypes.forEach((c, col) => {
        const value = this.amounts[row][col].value;
        if (value !== null) {
          const labor = this.labors[row][col].value;
          shares.push({
            unitId: o.unitId,
            ...(o.leaseId ? { leaseId: o.leaseId } : {}),
            periodFrom: o.periodFrom,
            periodTo: o.periodTo,
            costTypeId: c.id,
            amount: value,
            ...(labor !== null ? { laborCost: labor } : {}),
          });
        }
      }),
    );
    const totals = view.costTypes
      .map((c, col) => ({ costTypeId: c.id, amount: this.totals[col].value }))
      .filter((t): t is { costTypeId: number; amount: number } => t.amount !== null);
    this.saving.set(true);
    try {
      await this.api.invoke(saveExternalShares, { id: this.runId(), body: { totals, shares } });
      this.feedback.saved();
      this.view.reload();
      this.saved.emit();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.view.reload());
    } finally {
      this.saving.set(false);
    }
  }

  private build(view: ExternalSharesResponse): {
    amounts: Amount[][];
    labors: Amount[][];
    totals: Amount[];
  } {
    const share = (row: number, costTypeId: number) => {
      const o = view.occupancies[row];
      return view.shares.find(
        (s) =>
          s.unitId === o.unitId &&
          (s.leaseId ?? null) === (o.leaseId ?? null) &&
          s.periodFrom === o.periodFrom &&
          s.costTypeId === costTypeId,
      );
    };
    const amounts = view.occupancies.map((_, row) =>
      view.costTypes.map((c) => amount(share(row, c.id)?.amount)),
    );
    const labors = view.occupancies.map((_, row) =>
      view.costTypes.map((c) => amount(share(row, c.id)?.laborCost)),
    );
    const totals = view.costTypes.map((c) => amount(c.externalTotal));
    if (!this.editable()) {
      [...amounts.flat(), ...labors.flat(), ...totals].forEach((c) => c.disable());
    }
    return { amounts, labors, totals };
  }
}
