import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listDocuments } from '../../api/fn/documents/list-documents';
import { uploadPropertyDocument } from '../../api/fn/documents/upload-property-document';
import { completeInspection } from '../../api/fn/inspections/complete-inspection';
import type { CompletionResponse } from '../../api/models/completion-response';
import type { InspectionResponse } from '../../api/models/inspection-response';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { today } from '../tasks/tasks';

/** Records an inspection with result, note and proof; with defects optionally a ticket (decision 469). */
@Component({
  selector: 'ot-inspection-complete-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('inspections.complete') }}: {{ inspection.name }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.doneDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerDone"
              formControlName="date"
              data-testid="inspection-done-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerDone" />
            <mat-datepicker #pickerDone />
          </mat-form-field>
          <mat-button-toggle-group
            formControlName="result"
            [attr.aria-label]="t('inspections.fields.result')"
            data-testid="inspection-result"
          >
            <mat-button-toggle value="OK" data-testid="inspection-result-ok">
              <mat-icon>check_circle</mat-icon>{{ t('inspections.results.OK') }}
            </mat-button-toggle>
            <mat-button-toggle value="DEFECTS" data-testid="inspection-result-defects">
              <mat-icon>report</mat-icon>{{ t('inspections.results.DEFECTS') }}
            </mat-button-toggle>
          </mat-button-toggle-group>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.note') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="note"
              data-testid="inspection-note"
            ></textarea>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.proof') }}</mat-label>
            <mat-select formControlName="documentId" data-testid="inspection-proof">
              <mat-option [value]="null">{{ t('inspections.noProof') }}</mat-option>
              @for (d of documents.value() ?? []; track d.document.id) {
                <mat-option [value]="d.document.id">{{ d.document.fileName }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('inspections.proofHint') }}</mat-hint>
          </mat-form-field>
          <label matButton class="upload" data-testid="inspection-proof-upload">
            <mat-icon>upload_file</mat-icon>{{ uploadedName() ?? t('inspections.uploadProof') }}
            <input
              type="file"
              class="ot-visually-hidden"
              (change)="upload($event)"
              data-testid="inspection-proof-input"
            />
          </label>
          @if (result() === 'DEFECTS') {
            <mat-checkbox formControlName="createTicket" data-testid="inspection-create-ticket">
              {{ t('inspections.createTicket') }}
            </mat-checkbox>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="inspection-complete-save"
          >
            {{ t('inspections.complete') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
    }
    .upload {
      align-self: flex-start;
      cursor: pointer;
    }
  `,
})
export class InspectionCompleteDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<InspectionCompleteDialog, CompletionResponse | undefined>>(MatDialogRef);
  protected readonly inspection = inject<InspectionResponse>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly uploadedName = signal<string | null>(null);

  protected readonly form = new FormGroup({
    date: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    result: new FormControl<'OK' | 'DEFECTS'>('OK', { nonNullable: true }),
    note: new FormControl('', { nonNullable: true, validators: Validators.maxLength(2000) }),
    documentId: new FormControl<number | null>(null),
    createTicket: new FormControl(true, { nonNullable: true }),
  });
  protected readonly result = toSignal(this.form.controls.result.valueChanges, {
    initialValue: this.form.controls.result.value,
  });
  /** Recent documents of the property as proof (certificates, protocols, bills). */
  protected readonly documents = resource({
    loader: async () =>
      (
        await this.api.invoke(listDocuments, {
          propertyId: this.inspection.propertyId,
          size: 50,
          sort: 'createdAt,desc',
        })
      ).items,
  });

  /** Stores the proof as certificate of the property and selects it. */
  protected async upload(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    try {
      const document = await this.api.invoke(uploadPropertyDocument, {
        propertyId: this.inspection.propertyId,
        body: { file, category: 'CERTIFICATE' },
      });
      this.form.controls.documentId.setValue(document.id);
      this.uploadedName.set(file.name);
      this.documents.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.documents.reload());
    }
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const result = await this.api.invoke(completeInspection, {
        id: this.inspection.id,
        body: {
          date: v.date,
          result: v.result,
          ...(v.note.trim() ? { note: v.note.trim() } : {}),
          ...(v.documentId !== null ? { documentId: v.documentId } : {}),
          createTicket: v.result === 'DEFECTS' && v.createTicket,
        },
      });
      this.feedback.saved();
      this.dialogRef.close(result);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
