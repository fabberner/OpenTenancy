import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ExportScheduleResponse, updateExportSchedule } from '../../api';
import { exportPassword } from '../../core/forms/export-password';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import { Notice } from '../../core/layout/notice';

type Frequency = ExportScheduleResponse['frequency'];

/**
 * The automatic export into the folder of the installation (requirement 206): how often, with or without documents, how
 * many files stay and their password. Closes with true after saving, also when the settings must be loaded again.
 */
@Component({
  selector: 'ot-export-schedule-dialog',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    Notice,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('transfer.schedule.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-checkbox formControlName="enabled" data-testid="export-schedule-enabled">
            {{ t('transfer.schedule.enabled') }}
          </mat-checkbox>
          <mat-form-field>
            <mat-label>{{ t('transfer.schedule.frequency') }}</mat-label>
            <mat-select formControlName="frequency" data-testid="export-schedule-frequency">
              @for (frequency of frequencies; track frequency) {
                <mat-option [value]="frequency">
                  {{ t('transfer.schedule.frequencies.' + frequency) }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('transfer.schedule.keep') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              max="100"
              step="1"
              formControlName="keep"
              data-testid="export-schedule-keep"
            />
            <mat-hint>{{ t('transfer.schedule.keepHint') }}</mat-hint>
            @if (validationMessage(form.controls.keep.errors); as message) {
              <mat-error>{{ t(message.key, message.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-checkbox formControlName="includeDocuments" data-testid="export-schedule-documents">
            {{ t('transfer.schedule.includeDocuments') }}
          </mat-checkbox>
          @if (data.passwordPossible) {
            <mat-form-field>
              <mat-label>{{ t('transfer.password') }}</mat-label>
              <input
                matInput
                type="password"
                autocomplete="new-password"
                formControlName="password"
                data-testid="export-schedule-password"
              />
              <mat-hint>{{
                t(data.passwordSet ? 'transfer.schedule.passwordKept' : 'validation.exportPassword')
              }}</mat-hint>
              @if (validationMessage(form.controls.password.errors); as message) {
                <mat-error data-testid="export-schedule-password-error">
                  {{ t(message.key, message.params) }}
                </mat-error>
              }
            </mat-form-field>
            @if (data.passwordSet) {
              <mat-checkbox
                formControlName="removePassword"
                data-testid="export-schedule-remove-password"
              >
                {{ t('transfer.schedule.removePassword') }}
              </mat-checkbox>
            }
          }
          @if (unprotected()) {
            <ot-notice tone="warning" data-testid="export-schedule-unprotected">
              {{ t('transfer.schedule.unprotected') }}
            </ot-notice>
          } @else {
            <ot-notice>{{ t('transfer.schedule.passwordLost') }}</ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="export-schedule-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ExportScheduleDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<ExportScheduleDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<ExportScheduleResponse>(MAT_DIALOG_DATA);

  protected readonly validationMessage = validationMessage;
  protected readonly frequencies: readonly Frequency[] = ['DAILY', 'WEEKLY', 'MONTHLY'];
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup({
    // The dialog is opened to set the export up: switched on unless somebody switched it off before. Without saved
    // settings the API answers with null, not with a missing value.
    enabled: new FormControl(this.data.enabled || typeof this.data.version !== 'number', {
      nonNullable: true,
    }),
    frequency: new FormControl<Frequency>(this.data.frequency, { nonNullable: true }),
    includeDocuments: new FormControl(this.data.includeDocuments, { nonNullable: true }),
    keep: new FormControl<number | null>(this.data.keep, [
      Validators.required,
      Validators.min(1),
      Validators.max(100),
      wholeNumber,
    ]),
    password: new FormControl('', { nonNullable: true, validators: exportPassword }),
    removePassword: new FormControl(false, { nonNullable: true }),
  });

  /** Whether the next files can be read by everybody who gets them. */
  protected unprotected(): boolean {
    const { password, removePassword } = this.form.getRawValue();
    return !password && (!this.data.passwordSet || removePassword);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    this.saving.set(true);
    try {
      await this.api.invoke(updateExportSchedule, {
        body: {
          enabled: value.enabled,
          frequency: value.frequency,
          includeDocuments: value.includeDocuments,
          keep: value.keep!,
          password: value.password || undefined,
          removePassword: value.removePassword,
          version: this.data.version,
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
