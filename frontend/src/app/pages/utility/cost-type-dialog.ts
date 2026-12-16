import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, CostTypeResponse, createCostType, updateCostType } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';
import { ALLOCATION_KEYS, AllocationKey } from './allocation-keys';
import {
  EXPENSE_GROUPS,
  ExpenseGroup,
  TAX_CATEGORIES,
  TaxCategory,
  apportionableGroup,
  defaultTaxCategory,
} from './expense-groups';

/** Add an own cost type or change one of the catalogue (requirement 011). */
@Component({
  selector: 'ot-cost-type-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data ? 'costTypes.editTitle' : 'costTypes.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('costTypes.fields.name') }}</mat-label>
            <input matInput formControlName="name" data-testid="cost-type-name" />
            @if (message(); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('costTypes.fields.defaultKey') }}</mat-label>
            <mat-select formControlName="defaultAllocationKey" data-testid="cost-type-key">
              @for (k of keys; track k) {
                <mat-option [value]="k">{{ t('allocation.keys.' + k) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('costTypes.fields.expenseGroup') }}</mat-label>
            <mat-select formControlName="expenseGroup" data-testid="cost-type-group">
              @for (g of groups; track g) {
                <mat-option [value]="g" [attr.data-testid]="'cost-type-group-' + g">
                  {{ t('costTypes.groups.' + g) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('costTypes.fields.taxCategory') }}</mat-label>
            <mat-select formControlName="taxCategory" data-testid="cost-type-tax-category">
              @for (c of taxCategories; track c) {
                <mat-option [value]="c">{{ t('costTypes.taxCategories.' + c) }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('costTypes.taxCategoryHint') }}</mat-hint>
          </mat-form-field>
          <mat-checkbox
            formControlName="apportionableByDefault"
            data-testid="cost-type-apportionable"
          >
            {{ t('costTypes.fields.apportionable') }}
          </mat-checkbox>
          @if (form.controls.apportionableByDefault.disabled) {
            <p class="hint" data-testid="cost-type-not-apportionable">
              {{ t('costTypes.notApportionable') }}
            </p>
          }
          @if (data) {
            <mat-checkbox formControlName="active" data-testid="cost-type-active">
              {{ t('costTypes.fields.active') }}
            </mat-checkbox>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="cost-type-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class CostTypeDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<CostTypeDialog, CostTypeResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<CostTypeResponse | undefined>(MAT_DIALOG_DATA);

  protected readonly keys = ALLOCATION_KEYS;
  protected readonly groups = EXPENSE_GROUPS;
  protected readonly taxCategories = TAX_CATEGORIES;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    name: new FormControl(this.data?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(100)],
    }),
    defaultAllocationKey: new FormControl<AllocationKey>(
      this.data?.defaultAllocationKey ?? 'AREA',
      { nonNullable: true },
    ),
    apportionableByDefault: new FormControl(this.data?.apportionableByDefault ?? true, {
      nonNullable: true,
    }),
    active: new FormControl(this.data?.active ?? true, { nonNullable: true }),
    expenseGroup: new FormControl<ExpenseGroup>(this.data?.expenseGroup ?? 'OPERATING', {
      nonNullable: true,
    }),
    taxCategory: new FormControl<TaxCategory>(this.data?.taxCategory ?? 'OPERATING_COSTS', {
      nonNullable: true,
    }),
  });

  constructor() {
    this.applyGroup(this.form.controls.expenseGroup.value);
    // Requirement 067: a new group brings its tax category; landlord expenses are never apportionable.
    this.form.controls.expenseGroup.valueChanges.subscribe((group) => {
      this.form.controls.taxCategory.setValue(defaultTaxCategory(group));
      this.applyGroup(group);
    });
  }

  private applyGroup(group: ExpenseGroup): void {
    const apportionable = this.form.controls.apportionableByDefault;
    if (apportionableGroup(group)) {
      apportionable.enable({ emitEvent: false });
    } else {
      apportionable.setValue(false, { emitEvent: false });
      apportionable.disable({ emitEvent: false });
    }
  }

  protected message() {
    return validationMessage(this.form.controls.name.errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      name: v.name.trim(),
      defaultAllocationKey: v.defaultAllocationKey,
      apportionableByDefault: v.apportionableByDefault,
      expenseGroup: v.expenseGroup,
      taxCategory: v.taxCategory,
    };
    this.saving.set(true);
    try {
      const saved = this.data
        ? await this.api.invoke(updateCostType, {
            id: this.data.id,
            body: { ...body, active: v.active, version: this.data.version },
          })
        : await this.api.invoke(createCostType, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
