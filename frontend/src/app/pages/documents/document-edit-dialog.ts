import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, DocumentResponse, updateDocument } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { DOCUMENT_CATEGORIES, DocumentCategory } from './document-files';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { DocumentTextPanel } from './document-text-panel';

export type DocumentEditResult = DocumentResponse | 'reload' | undefined;

/** A retention date in the future can be extended, not shortened or removed (requirement 005). */
function notShortened(current: DocumentResponse): ValidatorFn {
  return (control) => {
    if (!current.retained || !current.retentionUntil) {
      return null;
    }
    const value = control.value as string;
    return !value || value < current.retentionUntil ? { retentionNotShortened: true } : null;
  };
}

/** Change category, description and retention of a document (requirement 005). */
@Component({
  selector: 'ot-document-edit-dialog',
  imports: [
    DATE_PICKER,
    DocumentTextPanel,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('documents.edit.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p class="file-name">{{ data.fileName }}</p>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.category') }}</mat-label>
            <mat-select formControlName="category" data-testid="document-edit-category">
              @for (category of categories; track category) {
                <mat-option [value]="category">{{
                  t('documents.categories.' + category)
                }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="description"
              data-testid="document-edit-description"
            ></textarea>
            @if (message('description'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.validUntil') }}</mat-label>
            <input
              [matDatepicker]="pickerValidUntil"
              matInput
              formControlName="validUntil"
              data-testid="document-edit-valid-until"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerValidUntil" />
            <mat-datepicker #pickerValidUntil />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('documents.fields.retentionUntil') }}</mat-label>
            <input
              [matDatepicker]="pickerRetentionuntil"
              matInput
              formControlName="retentionUntil"
              data-testid="document-edit-retention"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerRetentionuntil" />
            <mat-datepicker #pickerRetentionuntil />
            <mat-hint>{{ t('documents.retentionHint') }}</mat-hint>
            @if (message('retentionUntil'); as m) {
              <mat-error data-testid="document-edit-retention-error">{{
                t(m.key, m.params)
              }}</mat-error>
            }
          </mat-form-field>
          @if (data.textStatus && data.textStatus !== 'SKIPPED') {
            <ot-document-text-panel [documentId]="data.id" [status]="data.textStatus" />
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="document-edit-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(30rem, 80vw);
    }
    .file-name {
      overflow-wrap: anywhere;
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class DocumentEditDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<DocumentEditDialog, DocumentEditResult>>(MatDialogRef);
  protected readonly data = inject<DocumentResponse>(MAT_DIALOG_DATA);

  /** A WBS belongs to a person: only on contact documents (requirement 047). */
  protected readonly categories = DOCUMENT_CATEGORIES.filter(
    (c) => c !== 'HOUSING_ENTITLEMENT' || this.data.contactId != null,
  );
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    category: new FormControl<DocumentCategory>(this.data.category, {
      nonNullable: true,
      validators: [Validators.required],
    }),
    description: new FormControl(this.data.description ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
    validUntil: new FormControl(this.data.validUntil ?? '', { nonNullable: true }),
    retentionUntil: new FormControl(this.data.retentionUntil ?? '', {
      nonNullable: true,
      validators: [notShortened(this.data)],
    }),
  });

  protected message(field: 'description' | 'retentionUntil') {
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
      const saved = await this.api.invoke(updateDocument, {
        id: this.data.id,
        body: {
          category: v.category,
          ...(v.description.trim() ? { description: v.description.trim() } : {}),
          ...(v.retentionUntil ? { retentionUntil: v.retentionUntil } : {}),
          ...(v.validUntil ? { validUntil: v.validUntil } : {}),
          // Type and caption of a picture are changed in the gallery (requirement 049) and kept here.
          ...(this.data.pictureType ? { pictureType: this.data.pictureType } : {}),
          ...(this.data.caption ? { caption: this.data.caption } : {}),
          version: this.data.version,
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
