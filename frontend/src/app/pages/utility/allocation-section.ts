import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  AllocationRuleResponse,
  AllocationValueResponse,
  Api,
  BuildingResponse,
  UnitResponse,
  deleteAllocationRule,
  deleteAllocationValue,
  listAllocationRules,
  listAllocationValues,
  listCostTypes,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatDecimal, formatPeriod } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  AllocationRuleDialog,
  AllocationRuleDialogData,
  AllocationUnitOption,
} from './allocation-rule-dialog';
import { AllocationValueDialog, AllocationValueDialogData } from './allocation-value-dialog';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

/**
 * Allocation keys of a property that differ from the cost type defaults, and the co-ownership
 * shares of its units (requirement 011, decision 36).
 */
@Component({
  selector: 'ot-allocation-section',
  imports: [
    MatMenuModule,
    Notice,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="allocation-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('allocation.title') }}</h2>
          <ot-help-link chapter="cost-types" anchor="rules" />
        </div>
        @if (canEdit()) {
          <button
            matButton
            type="button"
            data-testid="rule-add"
            [disabled]="loading()"
            (click)="editRule()"
          >
            <mat-icon>add</mat-icon>
            {{ t('allocation.rules.add') }}
          </button>
        }
      </ot-section-header>
      <p class="hint">
        {{ t('allocation.rules.intro') }}
        <a routerLink="/settings/cost-types">{{ t('costTypes.title') }}</a>
      </p>
      @if (rules.error() || values.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else {
        <table
          mat-table
          class="table"
          [dataSource]="rules.hasValue() ? rules.value() : []"
          data-testid="rule-table"
        >
          <ng-container matColumnDef="costType">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.rules.costType') }}</th>
            <td mat-cell *matCellDef="let r">{{ costTypeName(r.costTypeId) }}</td>
          </ng-container>
          <ng-container matColumnDef="key">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.rules.key') }}</th>
            <td mat-cell *matCellDef="let r">
              {{ t('allocation.keys.' + r.allocationKey) }}
              @if (r.meterType) {
                ({{ t('meters.types.' + r.meterType) }})
              }
              @if (r.parts.length) {
                <div class="hint" [attr.data-testid]="'rule-parts-' + r.id">
                  @for (p of r.parts; track $index) {
                    {{ $first ? '' : ' + ' }}{{ formatDecimal(p.percent, lang, 0) }} %
                    {{ t('allocation.keys.' + p.allocationKey) }}
                  }
                </div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="scope">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.rules.scope') }}</th>
            <td mat-cell *matCellDef="let r">
              @if (r.unitScope === 'SELECTED') {
                {{ unitLabels(r.unitIds) }}
              } @else {
                {{ t('allocation.scopes.' + r.unitScope) }}
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="validFrom">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.rules.validFrom') }}</th>
            <td mat-cell *matCellDef="let r">{{ formatDate(r.validFrom, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let r" class="row-actions">
              @if (canEdit()) {
                <button
                  matIconButton
                  type="button"
                  [attr.data-testid]="'rule-edit-' + r.id"
                  [attr.aria-label]="t('common.edit')"
                  [matTooltip]="t('common.edit')"
                  [disabled]="loading()"
                  (click)="editRule(r)"
                >
                  <mat-icon>edit</mat-icon>
                </button>
                <button
                  matIconButton
                  type="button"
                  [matMenuTriggerFor]="rowMenu0"
                  [attr.aria-label]="t('common.more')"
                  [matTooltip]="t('common.more')"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #rowMenu0="matMenu">
                  <button
                    mat-menu-item
                    type="button"
                    [attr.data-testid]="'rule-delete-' + r.id"
                    [disabled]="busy()"
                    (click)="deleteRule(r)"
                  >
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                </mat-menu>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="ruleColumns"></tr>
          <tr
            mat-row
            *matRowDef="let r; columns: ruleColumns"
            [attr.data-testid]="'rule-row-' + r.id"
          ></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="ruleColumns.length">
              {{ t('allocation.rules.empty') }}
            </td>
          </tr>
        </table>

        <ot-section-header>
          <h3>{{ t('allocation.values.title') }}</h3>
          @if (canEdit()) {
            <button matButton type="button" data-testid="value-add" (click)="editValue()">
              <mat-icon>add</mat-icon>
              {{ t('allocation.values.add') }}
            </button>
          }
        </ot-section-header>
        <table
          mat-table
          class="table"
          [dataSource]="values.hasValue() ? values.value() : []"
          data-testid="value-table"
        >
          <ng-container matColumnDef="unit">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.values.unit') }}</th>
            <td mat-cell *matCellDef="let v">{{ unitLabels([v.unitId]) }}</td>
          </ng-container>
          <ng-container matColumnDef="value">
            <th mat-header-cell *matHeaderCellDef class="number">
              {{ t('allocation.values.value') }}
            </th>
            <td mat-cell *matCellDef="let v" class="number">
              {{ formatDecimal(v.value, lang, 4) }}
            </td>
          </ng-container>
          <ng-container matColumnDef="period">
            <th mat-header-cell *matHeaderCellDef>{{ t('allocation.values.period') }}</th>
            <td mat-cell *matCellDef="let v">{{ formatPeriod(v.validFrom, v.validTo, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let v" class="row-actions">
              @if (canEdit()) {
                <button
                  matIconButton
                  type="button"
                  [attr.data-testid]="'value-edit-' + v.id"
                  [attr.aria-label]="t('common.edit')"
                  [matTooltip]="t('common.edit')"
                  (click)="editValue(v)"
                >
                  <mat-icon>edit</mat-icon>
                </button>
                <button
                  matIconButton
                  type="button"
                  [matMenuTriggerFor]="rowMenu1"
                  [attr.aria-label]="t('common.more')"
                  [matTooltip]="t('common.more')"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #rowMenu1="matMenu">
                  <button
                    mat-menu-item
                    type="button"
                    [attr.data-testid]="'value-delete-' + v.id"
                    [disabled]="busy()"
                    (click)="deleteValue(v)"
                  >
                    <mat-icon>delete</mat-icon>{{ t('common.delete') }}
                  </button>
                </mat-menu>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="valueColumns"></tr>
          <tr mat-row *matRowDef="let v; columns: valueColumns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="valueColumns.length">
              {{ t('allocation.values.empty') }}
            </td>
          </tr>
        </table>
      }
    </section>
  `,
})
export class AllocationSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly buildings = input.required<readonly BuildingResponse[]>();
  readonly units = input.required<readonly UnitResponse[]>();
  /** Editors of a property that is not archived. */
  readonly canEdit = input.required<boolean>();

  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });
  /** The dialog of a rule takes the cost types once: opened earlier, its list would stay empty. */
  protected readonly loading = computed(() => this.costTypes.isLoading());
  protected readonly rules = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listAllocationRules, params),
  });
  protected readonly values = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listAllocationValues, params),
  });
  protected readonly busy = signal(false);

  protected readonly ruleColumns = ['costType', 'key', 'scope', 'validFrom', 'actions'];
  protected readonly valueColumns = ['unit', 'value', 'period', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatPeriod = formatPeriod;

  private readonly unitOptions = computed<AllocationUnitOption[]>(() => {
    const buildings = this.buildings();
    return this.units().map((unit) => ({
      id: unit.id,
      label:
        buildings.length > 1
          ? `${unit.name} (${buildings.find((b) => b.id === unit.buildingId)?.name ?? ''})`
          : unit.name,
    }));
  });

  protected costTypeName(id: number): string {
    return this.costTypes.hasValue()
      ? (this.costTypes.value().find((c) => c.id === id)?.name ?? '')
      : '';
  }

  protected unitLabels(ids: readonly number[]): string {
    return ids
      .map((id) => this.unitOptions().find((u) => u.id === id)?.label ?? '')
      .filter(Boolean)
      .join(', ');
  }

  protected async editRule(rule?: AllocationRuleResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<AllocationRuleDialog, AllocationRuleDialogData, unknown>(AllocationRuleDialog, {
          data: {
            propertyId: this.propertyId(),
            costTypes: this.costTypes.hasValue() ? this.costTypes.value() : [],
            units: this.unitOptions(),
            rule,
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.rules.reload();
    }
  }

  protected async editValue(value?: AllocationValueResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<AllocationValueDialog, AllocationValueDialogData, unknown>(AllocationValueDialog, {
          data: { propertyId: this.propertyId(), units: this.unitOptions(), value },
        })
        .afterClosed(),
    );
    if (result) {
      this.values.reload();
    }
  }

  protected async deleteRule(rule: AllocationRuleResponse): Promise<void> {
    if (
      await this.confirmDelete('allocation.rules.delete', {
        name: this.costTypeName(rule.costTypeId),
      })
    ) {
      await this.run(
        () =>
          this.api.invoke(deleteAllocationRule, {
            propertyId: this.propertyId(),
            ruleId: rule.id,
            version: rule.version,
          }),
        () => this.rules.reload(),
      );
    }
  }

  protected async deleteValue(value: AllocationValueResponse): Promise<void> {
    if (
      await this.confirmDelete('allocation.values.delete', {
        name: this.unitLabels([value.unitId]),
      })
    ) {
      await this.run(
        () =>
          this.api.invoke(deleteAllocationValue, {
            propertyId: this.propertyId(),
            id: value.id,
            version: value.version,
          }),
        () => this.values.reload(),
      );
    }
  }

  private confirmDelete(prefix: string, params: Record<string, string>): Promise<boolean> {
    return confirm(this.dialog, {
      titleKey: `${prefix}.title`,
      messageKey: `${prefix}.message`,
      messageParams: params,
      confirmKey: 'common.delete',
    });
  }

  private async run(action: () => Promise<unknown>, reload: () => void): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      reload();
    } catch (error) {
      this.feedback.failed(error, undefined, reload);
    } finally {
      this.busy.set(false);
    }
  }
}
