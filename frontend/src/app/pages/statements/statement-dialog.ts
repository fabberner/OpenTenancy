import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  StatementLineResponse,
  StatementSummaryResponse,
  acceptStatementPrepayment,
  getStatement,
} from '../../api';
import { formatDecimal, formatMoney, formatPeriod } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { positionName } from '../utility/statement-positions';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

export interface StatementDialogData {
  readonly statementId: number;
  /** Users who may change the new prepayment. */
  readonly canEdit: boolean;
}

/** One statement with its lines, the balance and the proposed prepayment (requirement 015). */
@Component({
  selector: 'ot-statement-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatTableModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../leases/lease-dialogs.scss', '../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (details.hasValue()) {
        @let s = details.value().statement;
        <h2 mat-dialog-title>
          @if (s.leaseId) {
            {{ t('statements.statementTitle', { names: s.tenantNames?.join('; ') ?? '' }) }}
          } @else {
            {{ t('statements.ownerTitle') }}
          }
        </h2>
        <mat-dialog-content class="content">
          <p class="hint">
            {{ formatPeriod(s.periodFrom, s.periodTo, lang) }}
            @if (s.leaseReference) {
              · {{ s.leaseReference }} · {{ s.unitNames?.join(', ') }}
            }
          </p>
          <table
            mat-table
            class="table"
            [dataSource]="details.value().lines"
            data-testid="statement-lines"
          >
            <ng-container matColumnDef="costType">
              <th mat-header-cell *matHeaderCellDef>{{ t('statements.lines.costType') }}</th>
              <td mat-cell *matCellDef="let l">
                @if (positionName(l, lang) !== l.costTypeName) {
                  <div class="hint" data-testid="statement-line-position">
                    {{ positionName(l, lang) }}
                  </div>
                }
                {{ l.costTypeName }}
                @if (l.scopeName) {
                  <div class="hint">{{ l.scopeName }}</div>
                }
              </td>
            </ng-container>
            <ng-container matColumnDef="key">
              <th mat-header-cell *matHeaderCellDef>{{ t('statements.lines.key') }}</th>
              <td mat-cell *matCellDef="let l">
                @if (l.percent) {
                  {{ formatDecimal(l.percent, lang, 0) }} %
                }
                {{ t('allocation.keys.' + l.allocationKey) }}
                <div class="hint">{{ basis(l, lang) }}</div>
                @if (l.heating; as h) {
                  <div class="hint" data-testid="statement-heating">
                    {{
                      t('statements.heating.parts', {
                        hc: formatMoney(h.heatingConsumption, lang),
                        ha: formatMoney(h.heatingArea, lang),
                        wc: formatMoney(h.hotWaterConsumption, lang),
                        wa: formatMoney(h.hotWaterArea, lang),
                      })
                    }}
                    @if (h.co2LandlordShare) {
                      <br />{{
                        t('statements.heating.co2Deduction', {
                          amount: formatMoney(h.co2LandlordShare, lang),
                          percent: h.co2TenantPercent,
                        })
                      }}
                    }
                  </div>
                }
              </td>
            </ng-container>
            <ng-container matColumnDef="total">
              <th mat-header-cell *matHeaderCellDef class="number">
                {{ t('statements.lines.total') }}
              </th>
              <td mat-cell *matCellDef="let l" class="number">
                {{ formatMoney(l.totalAmount, lang) }}
              </td>
            </ng-container>
            <ng-container matColumnDef="amount">
              <th mat-header-cell *matHeaderCellDef class="number">
                {{ t('statements.lines.share') }}
              </th>
              <td mat-cell *matCellDef="let l" class="number">
                {{ formatMoney(l.amount, lang) }}
                @if (l.laborCost) {
                  <div class="hint">
                    {{ t('bills.laborShort', { amount: formatMoney(l.laborCost, lang) }) }}
                  </div>
                }
              </td>
            </ng-container>
            <tr mat-header-row *matHeaderRowDef="columns"></tr>
            <tr mat-row *matRowDef="let l; columns: columns"></tr>
          </table>
          <dl class="facts summary" data-testid="statement-summary">
            <dt>{{ t('statements.fields.totalCosts') }}</dt>
            <dd>{{ formatMoney(s.totalCosts, lang) }}</dd>
            @if (s.leaseId) {
              <dt>{{ t('statements.fields.prepayments') }}</dt>
              <dd>{{ formatMoney(s.totalPrepayments, lang) }}</dd>
              <dt>
                {{ t(s.balance < 0 ? 'statements.fields.credit' : 'statements.fields.additional') }}
              </dt>
              <dd data-testid="statement-balance">
                <strong>{{ formatMoney(abs(s.balance), lang) }}</strong>
              </dd>
            }
          </dl>
          @if (!s.billed && s.leaseId) {
            <p class="hint">{{ t('statements.notBilled') }}</p>
          }
          @if (s.proposedPrepayment !== undefined && s.billed) {
            <div class="row prepayment">
              <mat-form-field>
                <mat-label>{{ t('statements.fields.newPrepayment') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="1"
                  [formControl]="prepayment"
                  data-testid="statement-prepayment"
                />
                <span matTextSuffix>€</span>
                <mat-hint>
                  {{
                    t('statements.proposal', { amount: formatMoney(s.proposedPrepayment, lang) })
                  }}
                </mat-hint>
                @if (prepaymentMessage(); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
              @if (data.canEdit && s.status === 'DRAFT') {
                <button
                  matButton
                  type="button"
                  data-testid="statement-prepayment-save"
                  [disabled]="saving()"
                  (click)="acceptPrepayment(s)"
                >
                  {{ t('statements.acceptPrepayment') }}
                </button>
              }
            </div>
          }
        </mat-dialog-content>
      }
      <mat-dialog-actions align="end">
        <button matButton type="button" (click)="close()">{{ t('meters.readings.close') }}</button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .summary {
      margin-top: var(--ot-space-4);
    }
    .prepayment {
      align-items: baseline;
      margin-top: var(--ot-space-4);
    }
  `,
})
export class StatementDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<StatementDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<StatementDialogData>(MAT_DIALOG_DATA);

  protected readonly details = resource({
    loader: async () => {
      const details = await this.api.invoke(getStatement, { id: this.data.statementId });
      const s = details.statement;
      this.prepayment.setValue(s.acceptedPrepayment ?? s.proposedPrepayment ?? null);
      if (!this.data.canEdit || s.status !== 'DRAFT') {
        this.prepayment.disable();
      }
      return details;
    },
  });
  protected readonly columns = ['costType', 'key', 'total', 'amount'];
  protected readonly saving = signal(false);
  protected readonly prepayment = new FormControl<number | null>(null, [
    Validators.required,
    Validators.min(0),
    maxDecimals(2),
  ]);
  private changed = false;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly formatDecimal = formatDecimal;
  protected readonly positionName = positionName;
  protected readonly abs = Math.abs;

  protected prepaymentMessage() {
    return validationMessage(this.prepayment.errors);
  }

  /** The share of the basis, e.g. "9,050 of 73,000 (181 days)". */
  protected basis(line: StatementLineResponse, lang: string): string {
    if (line.allocationKey === 'DIRECT') {
      return '';
    }
    if (line.heating) {
      const units =
        line.heating.heatingUnits !== undefined && line.heating.heatingUnits !== null
          ? `${formatDecimal(line.heating.heatingUnits, lang, 0)} · `
          : '';
      return `${units}${formatDecimal(line.basis, lang, 2)} / ${formatDecimal(line.totalBasis, lang, 2)} m²`;
    }
    const days = line.days ? ` · ${line.days} d` : '';
    return `${formatDecimal(line.basis, lang, 3)} / ${formatDecimal(line.totalBasis, lang, 3)}${days}`;
  }

  protected async acceptPrepayment(statement: StatementSummaryResponse): Promise<void> {
    if (this.prepayment.invalid) {
      this.prepayment.markAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      await this.api.invoke(acceptStatementPrepayment, {
        id: statement.id,
        body: { amount: this.prepayment.value!, version: statement.version },
      });
      this.feedback.saved();
      this.changed = true;
      this.details.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.details.reload());
    } finally {
      this.saving.set(false);
    }
  }

  protected close(): void {
    this.dialogRef.close(this.changed);
  }
}
