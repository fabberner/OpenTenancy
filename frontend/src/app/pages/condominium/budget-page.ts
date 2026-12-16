import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import {
  Api,
  BudgetDetailsResponse,
  BudgetLineDto,
  activateBudget,
  deleteBudget,
  getBudget,
  listCostTypes,
  listReserves,
  saveBudgetLines,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { BUDGET_KEYS } from './community-page';
import { HelpLink } from '../../help/help-link';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

type LineForm = FormGroup<{
  kind: FormControl<BudgetLineDto['kind']>;
  costTypeId: FormControl<number | null>;
  reserveId: FormControl<number | null>;
  description: FormControl<string>;
  amount: FormControl<number | null>;
  allocationKey: FormControl<BudgetLineDto['allocationKey']>;
}>;

/**
 * A budget (Wirtschaftsplan, requirement 029): lines with key, the amounts per unit, activation after the
 * resolution of the owners' meeting.
 */
@Component({
  selector: 'ot-budget-page',
  imports: [
    PageHeader,
    MatTooltipModule,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    HelpLink,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (budget.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (budget.hasValue()) {
        @let d = budget.value();
        <!-- Requirement 133: the common page header. -->
        <ot-page-header
          [crumbs]="[
            { label: t('condominium.community'), link: ['/communities', d.budget.communityId] },
          ]"
        >
          <div class="ot-title">
            <h1>{{ t('condominium.budgetTitle', { year: d.budget.year }) }}</h1>
            <ot-help-link chapter="weg-house-money" anchor="budget" />
          </div>
        </ot-page-header>
        <p data-testid="budget-status">
          {{ t('condominium.budgetStatuses.' + d.budget.status) }}
          @if (d.budget.activeFrom) {
            · {{ t('condominium.activeFrom', { date: formatDate(d.budget.activeFrom, lang) }) }}
          }
          @if (d.budget.resolutionDate) {
            · {{ t('condominium.resolution', { date: formatDate(d.budget.resolutionDate, lang) }) }}
            {{ d.budget.resolutionReference ?? '' }}
          }
        </p>

        <h2>{{ t('condominium.lines') }}</h2>
        <form (submit)="$event.preventDefault(); save()">
          @for (line of lines.controls; track $index; let i = $index) {
            <div class="line" [formGroup]="line" [attr.data-testid]="'line-' + i">
              <mat-form-field class="kind">
                <mat-label>{{ t('condominium.lineKind') }}</mat-label>
                <mat-select formControlName="kind">
                  @for (k of kinds; track k) {
                    <mat-option [value]="k">{{ t('condominium.lineKinds.' + k) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (line.controls.kind.value === 'COST') {
                <mat-form-field>
                  <mat-label>{{ t('condominium.costType') }}</mat-label>
                  <mat-select formControlName="costTypeId">
                    @for (c of costTypes.value() ?? []; track c.id) {
                      <mat-option [value]="c.id">{{ c.name }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              } @else if (line.controls.kind.value === 'RESERVE') {
                <mat-form-field>
                  <mat-label>{{ t('condominium.reserve') }}</mat-label>
                  <mat-select formControlName="reserveId">
                    @for (r of reserves.value() ?? []; track r.id) {
                      <mat-option [value]="r.id">{{ r.name }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              } @else {
                <mat-form-field>
                  <mat-label>{{ t('condominium.description') }}</mat-label>
                  <input matInput formControlName="description" />
                </mat-form-field>
              }
              <mat-form-field class="amount">
                <mat-label>{{ t('condominium.yearAmount') }}</mat-label>
                <input
                  matInput
                  type="number"
                  step="0.01"
                  formControlName="amount"
                  data-testid="line-amount"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('condominium.key') }}</mat-label>
                <mat-select formControlName="allocationKey">
                  @for (k of keys; track k) {
                    <mat-option [value]="k">{{ t('condominium.keys.' + k) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
              @if (editable()) {
                <button
                  matIconButton
                  type="button"
                  (click)="removeLine(i)"
                  [attr.aria-label]="t('common.delete')"
                  [matTooltip]="t('common.delete')"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
              @if (undistributed(d, i)) {
                <span class="warn">{{ t('condominium.undistributed') }}</span>
              }
            </div>
          }
          @if (editable()) {
            <div class="actions">
              <button matButton type="button" (click)="addLine()" data-testid="line-add">
                <mat-icon>add</mat-icon>{{ t('condominium.addLine') }}
              </button>
              <button matButton="filled" type="submit" [disabled]="busy()" data-testid="lines-save">
                {{ t('common.save') }}
              </button>
              <button
                matButton
                type="button"
                (click)="remove()"
                [disabled]="busy()"
                data-testid="budget-delete"
              >
                {{ t('common.delete') }}
              </button>
            </div>
          }
        </form>

        <h2>{{ t('condominium.perUnit') }}</h2>
        <table class="table" data-testid="budget-units">
          <thead>
            <tr>
              <th>{{ t('condominium.unit') }}</th>
              <th class="number">{{ t('condominium.share') }}</th>
              <th class="number">{{ t('condominium.yearAmount') }}</th>
              <th class="number">{{ t('condominium.monthly') }}</th>
            </tr>
          </thead>
          <tbody>
            @for (u of d.units; track u.unitId) {
              <tr>
                <td>{{ u.unitName }}</td>
                <td class="number">{{ u.share ?? '' }}</td>
                <td class="number">{{ formatMoney(u.yearTotal, lang) }}</td>
                <td class="number" [attr.data-testid]="'monthly-' + u.unitName">
                  {{ formatMoney(u.monthly, lang) }}
                </td>
              </tr>
            }
          </tbody>
          <tfoot>
            <tr>
              <th>{{ t('condominium.total') }}</th>
              <th></th>
              <th class="number">{{ formatMoney(d.yearTotal, lang) }}</th>
              <th class="number" data-testid="monthly-total">
                {{ formatMoney(d.monthlyTotal, lang) }}
              </th>
            </tr>
          </tfoot>
        </table>

        @if (d.budget.status === 'DRAFT' && currentUser.canApproveAccounting()) {
          <h2>{{ t('condominium.activation') }}</h2>
          <p class="hint">{{ t('condominium.activationHint') }}</p>
          <form
            class="inline"
            [formGroup]="activationForm"
            (submit)="$event.preventDefault(); activate()"
          >
            <mat-form-field otMonthField>
              <mat-label>{{ t('condominium.activeFromMonth') }}</mat-label>
              <input
                [matDatepicker]="pickerActivefrom"
                matInput
                formControlName="activeFrom"
                data-testid="activation-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerActivefrom" />
              <mat-datepicker #pickerActivefrom otMonthPicker />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.resolutionDate') }}</mat-label>
              <input
                [matDatepicker]="pickerResolutiondate"
                matInput
                formControlName="resolutionDate"
                data-testid="activation-resolution"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerResolutiondate" />
              <mat-datepicker #pickerResolutiondate />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('condominium.resolutionReference') }}</mat-label>
              <input matInput formControlName="resolutionReference" />
            </mat-form-field>
            <mat-checkbox formControlName="continues">{{
              t('condominium.continues')
            }}</mat-checkbox>
            <button matButton="filled" type="submit" [disabled]="busy()" data-testid="activate">
              {{ t('condominium.activate') }}
            </button>
          </form>
        }
      }
    </ng-container>
  `,
  styles: `
    .line,
    .inline,
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
      align-items: baseline;
    }
    .kind,
    .amount {
      width: 140px;
    }
    .warn {
      color: var(--mat-sys-error);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class BudgetPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();

  protected readonly kinds: BudgetLineDto['kind'][] = ['COST', 'FEE', 'RESERVE'];
  protected readonly keys = BUDGET_KEYS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly busy = signal(false);
  protected readonly budget = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getBudget, params),
  });
  protected readonly costTypes = resource({
    loader: () => this.api.invoke(listCostTypes, {}),
  });
  protected readonly reserves = resource({
    params: () =>
      this.budget.hasValue() ? { id: this.budget.value().budget.communityId } : undefined,
    loader: ({ params }) => this.api.invoke(listReserves, params),
  });
  protected readonly editable = computed(
    () =>
      this.currentUser.canEditCondominium() &&
      this.budget.hasValue() &&
      this.budget.value().budget.status === 'DRAFT',
  );

  protected readonly lines = new FormArray<LineForm>([]);
  protected readonly activationForm = new FormGroup({
    activeFrom: new FormControl('', { nonNullable: true, validators: Validators.required }),
    resolutionDate: new FormControl('', { nonNullable: true, validators: Validators.required }),
    resolutionReference: new FormControl('', { nonNullable: true }),
    continues: new FormControl(true, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.budget.hasValue()) {
        this.fill(this.budget.value());
      }
    });
    effect(() => {
      if (this.editable()) {
        this.lines.enable();
      } else {
        this.lines.disable();
      }
    });
  }

  protected undistributed(details: BudgetDetailsResponse, index: number): boolean {
    const id = details.lines[index]?.id;
    return id !== undefined && details.undistributedLines.includes(id);
  }

  protected addLine(): void {
    this.lines.push(this.line({ kind: 'COST', amount: 0, allocationKey: 'CO_OWNERSHIP_SHARE' }));
  }

  protected removeLine(index: number): void {
    this.lines.removeAt(index);
  }

  protected async save(): Promise<void> {
    if (!this.budget.hasValue() || this.lines.invalid) {
      this.lines.markAllAsTouched();
      return;
    }
    const body = {
      version: this.budget.value().budget.version,
      lines: this.lines.getRawValue().map((l): BudgetLineDto => ({
        kind: l.kind,
        costTypeId: l.kind === 'COST' ? (l.costTypeId ?? undefined) : undefined,
        reserveId: l.kind === 'RESERVE' ? (l.reserveId ?? undefined) : undefined,
        description: l.description.trim() || undefined,
        amount: l.amount ?? 0,
        allocationKey: l.allocationKey,
      })),
    };
    await this.run(async () => {
      this.budget.set(await this.api.invoke(saveBudgetLines, { id: Number(this.id()), body }));
    });
  }

  protected async remove(): Promise<void> {
    if (!this.budget.hasValue()) {
      return;
    }
    const { communityId, version } = this.budget.value().budget;
    await this.run(async () => {
      await this.api.invoke(deleteBudget, { id: Number(this.id()), version });
      await this.router.navigate(['/communities', communityId]);
    });
  }

  protected async activate(): Promise<void> {
    if (!this.budget.hasValue() || this.activationForm.invalid) {
      this.activationForm.markAllAsTouched();
      return;
    }
    const v = this.activationForm.getRawValue();
    const version = this.budget.value().budget.version;
    await this.run(async () => {
      this.budget.set(
        await this.api.invoke(activateBudget, {
          id: Number(this.id()),
          body: {
            activeFrom: v.activeFrom,
            resolutionDate: v.resolutionDate,
            resolutionReference: v.resolutionReference.trim() || undefined,
            continues: v.continues,
            version,
          },
        }),
      );
    });
  }

  private fill(details: BudgetDetailsResponse): void {
    this.lines.clear({ emitEvent: false });
    for (const l of details.lines) {
      this.lines.push(this.line(l), { emitEvent: false });
    }
    if (!this.activationForm.controls.activeFrom.value) {
      this.activationForm.controls.activeFrom.setValue(`${details.budget.year}-01`);
    }
    if (!this.editable()) {
      this.lines.disable({ emitEvent: false });
    }
  }

  private line(l: BudgetLineDto): LineForm {
    return new FormGroup({
      kind: new FormControl(l.kind, { nonNullable: true }),
      costTypeId: new FormControl<number | null>(l.costTypeId ?? null),
      reserveId: new FormControl<number | null>(l.reserveId ?? null),
      description: new FormControl(l.description ?? '', { nonNullable: true }),
      amount: new FormControl<number | null>(l.amount, [Validators.required, Validators.min(0)]),
      allocationKey: new FormControl(l.allocationKey, { nonNullable: true }),
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.budget.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
