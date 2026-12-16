import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  AllocationRuleRequest,
  AllocationRuleResponse,
  Api,
  CostTypeResponse,
  createAllocationRule,
  updateAllocationRule,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import {
  AllocationKey,
  KeyPart,
  METER_TYPES,
  PART_KEYS,
  RULE_KEYS,
  UNIT_SCOPES,
  UnitScope,
  partsValid,
} from './allocation-keys';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';

/** A unit of the property as choice. */
export interface AllocationUnitOption {
  readonly id: number;
  readonly label: string;
}

export interface AllocationRuleDialogData {
  readonly propertyId: number;
  readonly costTypes: readonly CostTypeResponse[];
  readonly units: readonly AllocationUnitOption[];
  readonly rule?: AllocationRuleResponse;
}

/** The form of a part of a mixed key (requirement 074). */
function partGroup(part: KeyPart) {
  return new FormGroup({
    allocationKey: new FormControl<AllocationKey>(part.allocationKey, { nonNullable: true }),
    meterType: new FormControl<string | null>(part.meterType ?? null),
    percent: new FormControl<number>(part.percent, { nonNullable: true }),
  });
}

/** First day of the current year as ISO date, the usual start of a statement period. */
function startOfYear(): string {
  return `${new Date().getFullYear()}-01-01`;
}

/** Override the allocation key and the participating units of a cost type for a property (requirement 011). */
@Component({
  selector: 'ot-allocation-rule-dialog',
  imports: [
    Notice,
    MatTooltipModule,
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  styles: `
    .parts .part {
      align-items: baseline;
    }
    .parts .percent {
      max-width: 120px;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.rule ? 'allocation.rules.editTitle' : 'allocation.rules.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('allocation.rules.costType') }}</mat-label>
            <mat-select formControlName="costTypeId" data-testid="rule-cost-type">
              @for (c of costTypes; track c.id) {
                <mat-option [value]="c.id" [attr.data-testid]="'rule-cost-type-' + c.code">
                  {{ c.name }}
                </mat-option>
              }
            </mat-select>
            @if (message('costTypeId'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('allocation.rules.key') }}</mat-label>
              <mat-select formControlName="allocationKey" data-testid="rule-key">
                @for (k of keys; track k) {
                  <mat-option [value]="k" [attr.data-testid]="'rule-key-' + k">
                    {{ t('allocation.keys.' + k) }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
            @if (key() === 'CONSUMPTION') {
              <mat-form-field>
                <mat-label>{{ t('allocation.rules.meterType') }}</mat-label>
                <mat-select formControlName="meterType" data-testid="rule-meter-type">
                  @for (m of meterTypes; track m) {
                    <mat-option [value]="m">{{ t('meters.types.' + m) }}</mat-option>
                  }
                </mat-select>
                @if (message('meterType'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
            }
          </div>
          @if (key() === 'MIXED') {
            <div class="parts" data-testid="rule-parts">
              <p class="hint">{{ t('allocation.mixed.hint') }}</p>
              @for (part of form.controls.parts.controls; track part; let i = $index) {
                <div class="row part" [formGroup]="part">
                  <mat-form-field>
                    <mat-label>{{ t('allocation.mixed.part', { number: i + 1 }) }}</mat-label>
                    <mat-select
                      formControlName="allocationKey"
                      [attr.data-testid]="'rule-part-key-' + i"
                    >
                      @for (k of partKeys; track k) {
                        <mat-option [value]="k" [attr.data-testid]="'rule-part-key-' + i + '-' + k">
                          {{ t('allocation.keys.' + k) }}
                        </mat-option>
                      }
                    </mat-select>
                  </mat-form-field>
                  @if (part.controls.allocationKey.value === 'CONSUMPTION') {
                    <mat-form-field>
                      <mat-label>{{ t('allocation.rules.meterType') }}</mat-label>
                      <mat-select formControlName="meterType">
                        @for (m of meterTypes; track m) {
                          <mat-option [value]="m">{{ t('meters.types.' + m) }}</mat-option>
                        }
                      </mat-select>
                    </mat-form-field>
                  }
                  <mat-form-field class="percent">
                    <mat-label>{{ t('allocation.mixed.percent') }}</mat-label>
                    <input
                      matInput
                      type="number"
                      min="1"
                      max="99"
                      step="0.01"
                      formControlName="percent"
                      [attr.data-testid]="'rule-part-percent-' + i"
                    />
                    <span matTextSuffix>%</span>
                  </mat-form-field>
                  @if (form.controls.parts.length > 2) {
                    <button
                      matIconButton
                      type="button"
                      [attr.aria-label]="t('common.delete')"
                      [matTooltip]="t('common.delete')"
                      (click)="form.controls.parts.removeAt(i)"
                    >
                      <mat-icon>delete</mat-icon>
                    </button>
                  }
                </div>
              }
              @if (form.controls.parts.length < 3) {
                <button matButton type="button" data-testid="rule-part-add" (click)="addPart()">
                  <mat-icon>add</mat-icon>
                  {{ t('allocation.mixed.add') }}
                </button>
              }
              @if (partsError()) {
                <ot-notice tone="error" role="alert" data-testid="rule-parts-error">
                  {{ t('allocation.mixed.invalid') }}
                </ot-notice>
              }
            </div>
          }
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('allocation.rules.scope') }}</mat-label>
              <mat-select formControlName="unitScope" data-testid="rule-scope">
                @for (s of scopes; track s) {
                  <mat-option [value]="s" [attr.data-testid]="'rule-scope-' + s">
                    {{ t('allocation.scopes.' + s) }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('allocation.rules.validFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerValidfrom"
                matInput
                formControlName="validFrom"
                data-testid="rule-valid-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          @if (scope() === 'SELECTED') {
            <mat-form-field>
              <mat-label>{{ t('allocation.rules.units') }}</mat-label>
              <mat-select formControlName="unitIds" multiple data-testid="rule-units">
                @for (u of data.units; track u.id) {
                  <mat-option [value]="u.id">{{ u.label }}</mat-option>
                }
              </mat-select>
              @if (message('unitIds'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          }
          <p class="hint">{{ t('allocation.rules.hint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="rule-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class AllocationRuleDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<AllocationRuleDialog, AllocationRuleResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<AllocationRuleDialogData>(MAT_DIALOG_DATA);

  protected readonly keys = RULE_KEYS;
  protected readonly partKeys = PART_KEYS;
  protected readonly scopes = UNIT_SCOPES;
  protected readonly meterTypes = METER_TYPES;
  /** Active cost types, plus the one of the rule even if it was deactivated since. */
  protected readonly costTypes = this.data.costTypes.filter(
    (c) => c.active || c.id === this.data.rule?.costTypeId,
  );
  protected readonly saving = signal(false);
  protected readonly partsError = signal(false);

  protected readonly form = new FormGroup({
    costTypeId: new FormControl<number | null>(
      this.data.rule?.costTypeId ?? null,
      Validators.required,
    ),
    allocationKey: new FormControl<AllocationKey>(this.data.rule?.allocationKey ?? 'AREA', {
      nonNullable: true,
    }),
    meterType: new FormControl<string | null>(this.data.rule?.meterType ?? null),
    unitScope: new FormControl<UnitScope>(this.data.rule?.unitScope ?? 'ALL', {
      nonNullable: true,
    }),
    unitIds: new FormControl<number[]>([...(this.data.rule?.unitIds ?? [])], {
      nonNullable: true,
    }),
    validFrom: new FormControl(this.data.rule?.validFrom ?? startOfYear(), {
      nonNullable: true,
      validators: Validators.required,
    }),
    parts: new FormArray(
      (this.data.rule?.parts?.length
        ? this.data.rule.parts
        : [
            { allocationKey: 'AREA' as AllocationKey, percent: 50 },
            { allocationKey: 'PERSONS' as AllocationKey, percent: 50 },
          ]
      ).map((p) => partGroup(p)),
    ),
  });

  protected readonly key = toSignal(this.form.controls.allocationKey.valueChanges, {
    initialValue: this.form.controls.allocationKey.value,
  });
  protected readonly scope = toSignal(this.form.controls.unitScope.valueChanges, {
    initialValue: this.form.controls.unitScope.value,
  });

  constructor() {
    // A new rule starts with the default key of the chosen cost type.
    this.form.controls.costTypeId.valueChanges.subscribe((id) => {
      const costType = this.data.costTypes.find((c) => c.id === id);
      if (costType && !this.data.rule) {
        this.form.controls.allocationKey.setValue(costType.defaultAllocationKey);
      }
    });
  }

  protected addPart(): void {
    this.form.controls.parts.push(partGroup({ allocationKey: 'UNITS', percent: 0 }));
  }

  protected message(field: 'costTypeId' | 'meterType' | 'unitIds' | 'validFrom') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    if (v.allocationKey === 'CONSUMPTION' && !v.meterType) {
      this.form.controls.meterType.setErrors({ required: true });
    }
    if (v.unitScope === 'SELECTED' && v.unitIds.length === 0) {
      this.form.controls.unitIds.setErrors({ required: true });
    }
    const parts: KeyPart[] = v.parts.map((p) => ({
      allocationKey: p.allocationKey,
      percent: Number(p.percent),
      ...(p.allocationKey === 'CONSUMPTION' && p.meterType ? { meterType: p.meterType } : {}),
    }));
    this.partsError.set(v.allocationKey === 'MIXED' && !partsValid(parts));
    if (this.form.invalid || this.partsError()) {
      this.form.markAllAsTouched();
      return;
    }
    const body: AllocationRuleRequest = {
      costTypeId: v.costTypeId!,
      allocationKey: v.allocationKey,
      unitScope: v.unitScope,
      validFrom: v.validFrom,
      ...(v.allocationKey === 'CONSUMPTION' && v.meterType ? { meterType: v.meterType } : {}),
      unitIds: v.unitScope === 'SELECTED' ? v.unitIds : [],
      parts: v.allocationKey === 'MIXED' ? parts : [],
    };
    this.saving.set(true);
    try {
      const { propertyId, rule } = this.data;
      const saved = rule
        ? await this.api.invoke(updateAllocationRule, {
            propertyId,
            ruleId: rule.id,
            body: { ...body, version: rule.version },
          })
        : await this.api.invoke(createAllocationRule, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
