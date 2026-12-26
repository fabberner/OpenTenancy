import {
  ChangeDetectionStrategy,
  Component,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import {
  Api,
  StatementCheckSettingsDto,
  getStatementCheckSettings,
  saveStatementCheckSettings,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { HelpLink } from '../../help/help-link';

type NumberField =
  | 'costChangePercent'
  | 'leaseChangePercent'
  | 'coverageLowPercent'
  | 'coverageHighPercent'
  | 'consumptionHigh'
  | 'consumptionLow'
  | 'duplicateDays'
  | 'markChangePercent';
type SwitchField =
  | 'costChange'
  | 'costMissing'
  | 'duplicates'
  | 'leaseChange'
  | 'coverage'
  | 'consumption'
  | 'persons';

/** A check with its switch and the thresholds it uses. */
interface CheckRow {
  readonly key: SwitchField;
  readonly fields: readonly { name: NumberField; suffix: string; step: string }[];
}

/** The seven checks in the order of the Check tab (requirement 076). */
export const CHECK_ROWS: readonly CheckRow[] = [
  { key: 'costChange', fields: [{ name: 'costChangePercent', suffix: '%', step: '0.1' }] },
  { key: 'costMissing', fields: [] },
  { key: 'duplicates', fields: [{ name: 'duplicateDays', suffix: 'days', step: '1' }] },
  { key: 'leaseChange', fields: [{ name: 'leaseChangePercent', suffix: '%', step: '0.1' }] },
  {
    key: 'coverage',
    fields: [
      { name: 'coverageLowPercent', suffix: '%', step: '0.1' },
      { name: 'coverageHighPercent', suffix: '%', step: '0.1' },
    ],
  },
  {
    key: 'consumption',
    fields: [
      { name: 'consumptionHigh', suffix: '×', step: '0.01' },
      { name: 'consumptionLow', suffix: '×', step: '0.01' },
    ],
  },
  { key: 'persons', fields: [] },
];

/** Settings › Cost types › Checks: thresholds and switches of the plausibility checks (requirement 076). */
@Component({
  selector: 'ot-statement-check-settings',
  imports: [
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'statementChecks'">
      <div class="ot-title">
        <h2>{{ t('title') }}</h2>
        <ot-help-link chapter="utility-statements" anchor="check" />
      </div>
      <p class="hint">{{ t('intro') }}</p>
      @if (settings.hasValue()) {
        <form [formGroup]="form" (ngSubmit)="save()" data-testid="check-settings">
          @for (row of rows; track row.key) {
            <div class="row">
              <mat-checkbox [formControlName]="row.key" [attr.data-testid]="'check-' + row.key">
                {{ t('checks.' + row.key) }}
              </mat-checkbox>
              @for (f of row.fields; track f.name) {
                <mat-form-field class="number">
                  <mat-label>{{ t('fields.' + f.name) }}</mat-label>
                  <input
                    matInput
                    type="number"
                    [step]="f.step"
                    [formControlName]="f.name"
                    [attr.data-testid]="'check-field-' + f.name"
                  />
                  <span matTextSuffix>{{ f.suffix === 'days' ? t('days') : f.suffix }}</span>
                  @if (message(f.name); as m) {
                    <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                  }
                </mat-form-field>
              }
            </div>
          }
          <div class="row">
            <mat-form-field class="number wide">
              <mat-label>{{ t('fields.markChangePercent') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.1"
                formControlName="markChangePercent"
                data-testid="check-field-markChangePercent"
              />
              <span matTextSuffix>%</span>
            </mat-form-field>
            <span class="hint">{{ t('markHint') }}</span>
          </div>
          @if (canEdit) {
            <button
              matButton="filled"
              type="submit"
              [disabled]="saving()"
              data-testid="check-settings-save"
            >
              {{ t('save') }}
            </button>
          }
        </form>
      }
    </ng-container>
  `,
  styles: `
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2) var(--ot-space-4);
      align-items: baseline;
      padding: var(--ot-space-1) 0;
    }
    mat-checkbox {
      min-width: min(340px, 100%);
    }
    .number {
      width: min(200px, 100%);
    }
    .number.wide {
      width: min(340px, 100%);
    }
  `,
})
export class StatementCheckSettings {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);

  protected readonly rows = CHECK_ROWS;
  protected readonly canEdit = inject(CurrentUserService).canEditAccountingSettings();
  protected readonly saving = signal(false);
  protected readonly settings = resource({
    loader: () => this.api.invoke(getStatementCheckSettings),
  });

  private readonly required = [Validators.required, Validators.min(0)];
  protected readonly form = new FormGroup({
    costChangePercent: new FormControl(25, { nonNullable: true, validators: this.required }),
    leaseChangePercent: new FormControl(30, { nonNullable: true, validators: this.required }),
    coverageLowPercent: new FormControl(70, { nonNullable: true, validators: this.required }),
    coverageHighPercent: new FormControl(130, { nonNullable: true, validators: this.required }),
    consumptionHigh: new FormControl(2, { nonNullable: true, validators: this.required }),
    consumptionLow: new FormControl(0.3, { nonNullable: true, validators: this.required }),
    duplicateDays: new FormControl(7, { nonNullable: true, validators: this.required }),
    markChangePercent: new FormControl(3, { nonNullable: true, validators: this.required }),
    costChange: new FormControl(true, { nonNullable: true }),
    costMissing: new FormControl(true, { nonNullable: true }),
    duplicates: new FormControl(true, { nonNullable: true }),
    leaseChange: new FormControl(true, { nonNullable: true }),
    coverage: new FormControl(true, { nonNullable: true }),
    consumption: new FormControl(true, { nonNullable: true }),
    persons: new FormControl(true, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.settings.hasValue()) {
        this.form.reset(this.settings.value());
        if (!this.canEdit) {
          this.form.disable();
        }
      }
    });
  }

  protected message(field: NumberField) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const body: StatementCheckSettingsDto = this.form.getRawValue();
    this.saving.set(true);
    try {
      await this.api.invoke(saveStatementCheckSettings, { body });
      this.feedback.saved();
      this.settings.reload();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.settings.reload());
    } finally {
      this.saving.set(false);
    }
  }
}
