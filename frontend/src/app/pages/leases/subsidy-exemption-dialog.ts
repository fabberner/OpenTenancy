import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, SubsidyExemption, listLeaseDocuments, saveSubsidyExemption } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface SubsidyExemptionData {
  readonly leaseId: number;
  readonly exemption?: SubsidyExemption;
}

/**
 * The exemption of the housing office for a lease of subsidized apartments (requirement 048, decision 142): date,
 * reason and optionally the decision letter among the documents of the lease.
 */
@Component({
  selector: 'ot-subsidy-exemption-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('leases.subsidy.exemptionTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p>{{ t('leases.subsidy.exemptionHint') }}</p>
          <mat-form-field>
            <mat-label>{{ t('leases.subsidy.grantedOn') }}</mat-label>
            <input
              [matDatepicker]="pickerGranted"
              matInput
              formControlName="grantedOn"
              data-testid="exemption-granted-on"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerGranted" />
            <mat-datepicker #pickerGranted />
            @if (message('grantedOn'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('leases.subsidy.reason') }}</mat-label>
            <textarea
              matInput
              rows="3"
              maxlength="1000"
              formControlName="reason"
              data-testid="exemption-reason"
            ></textarea>
            @if (message('reason'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('leases.subsidy.document') }}</mat-label>
            <mat-select formControlName="documentId" data-testid="exemption-document">
              <mat-option [value]="null">{{ t('leases.subsidy.noDocument') }}</mat-option>
              @for (d of documents.value() ?? []; track d.id) {
                <mat-option [value]="d.id">{{ d.fileName }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="exemption-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class SubsidyExemptionDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<SubsidyExemptionDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<SubsidyExemptionData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly documents = resource({
    loader: async () =>
      (await this.api.invoke(listLeaseDocuments, { leaseId: this.data.leaseId, size: 100 })).items,
  });
  protected readonly form = new FormGroup({
    grantedOn: new FormControl(this.data.exemption?.grantedOn ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    reason: new FormControl(this.data.exemption?.reason ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(1000)],
    }),
    documentId: new FormControl<number | null>(this.data.exemption?.documentId ?? null),
  });

  protected message(field: 'grantedOn' | 'reason') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      await this.api.invoke(saveSubsidyExemption, {
        id: this.data.leaseId,
        body: {
          grantedOn: v.grantedOn,
          reason: v.reason,
          documentId: v.documentId ?? undefined,
          version: this.data.exemption?.version,
        },
      });
      this.feedback.saved();
      this.dialogRef.close(true);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
