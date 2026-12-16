import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LeaseResponse,
  RentComponentResponse,
  RentTermResponse,
  addRentTerm,
  updateRentTerm,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import {
  RentComponentType,
  RentComponentsEditor,
  rentComponentRequests,
  rentComponentsForm,
} from './rent-components-editor';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface RentTermData {
  readonly leaseId: number;
  /** Changing an existing term; a new term starts with the components of `template`. */
  readonly term?: RentTermResponse;
  readonly template?: RentTermResponse;
  /** Start of a new term, e.g. the start of a sublease (requirement 220). */
  readonly validFrom?: string;
  /** A component a new term adds to the template unless it has one of that type already (requirement 220). */
  readonly addComponent?: { readonly type: RentComponentType };
}

/** The components of a new term: those of the template plus the added one, without amount, unless present. */
function newTermComponents(data: RentTermData): Partial<RentComponentResponse>[] | undefined {
  const components = data.template?.components;
  const added = data.addComponent;
  if (!added) {
    return components;
  }
  const base: Partial<RentComponentResponse>[] = components ?? [
    { type: 'BASE_RENT' },
    { type: 'UTILITY_PREPAYMENT' },
  ];
  return base.some((c) => c.type === added.type) ? base : [...base, { type: added.type }];
}

type Reason = RentTermResponse['reason'];

/** Change the rent from a date on (requirement 006); the initial term starts with the lease. */
@Component({
  selector: 'ot-rent-term-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    RentComponentsEditor,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.term ? 'leases.term.editTitle' : 'leases.term.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.termFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerValidfrom"
                matInput
                formControlName="validFrom"
                data-testid="term-valid-from"
                [readonly]="initial"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error data-testid="term-valid-from-error">{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.reason') }}</mat-label>
              <mat-select formControlName="reason" data-testid="term-reason">
                @for (r of reasons; track r) {
                  <mat-option [value]="r">{{ t('leases.reasons.' + r) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <ot-rent-components-editor [components]="form.controls.components" />
          <mat-form-field>
            <mat-label>{{ t('leases.fields.justification') }}</mat-label>
            <textarea matInput rows="2" formControlName="justification"></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="term-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class RentTermDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<RentTermDialog, LeaseResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<RentTermData>(MAT_DIALOG_DATA);

  protected readonly initial = this.data.term?.reason === 'INITIAL';
  protected readonly reasons: readonly Reason[] = this.initial
    ? ['INITIAL']
    : ['AGREEMENT', 'INDEX', 'STEP', 'COMPARATIVE_RENT', 'MODERNIZATION', 'PREPAYMENT_ADJUSTMENT'];
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    validFrom: new FormControl(this.data.term?.validFrom ?? this.data.validFrom ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    reason: new FormControl<Reason>(this.data.term?.reason ?? 'AGREEMENT', { nonNullable: true }),
    justification: new FormControl(this.data.term?.justification ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
    components: rentComponentsForm(
      this.data.term ? this.data.term.components : newTermComponents(this.data),
    ),
  });

  protected message(field: 'validFrom') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      validFrom: v.validFrom,
      reason: v.reason,
      ...(v.justification.trim() ? { justification: v.justification.trim() } : {}),
      components: rentComponentRequests(this.form.controls.components),
    };
    this.saving.set(true);
    try {
      const { leaseId, term } = this.data;
      const saved = term
        ? await this.api.invoke(updateRentTerm, {
            id: leaseId,
            termId: term.id,
            body: { ...body, version: term.version },
          })
        : await this.api.invoke(addRentTerm, { id: leaseId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
