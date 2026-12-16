import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { TranslocoDirective } from '@jsverse/transloco';

import { SubsidyEndRequest } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { formatDate } from '../../core/format';

export interface SubsidyEndData {
  readonly unitName: string;
  readonly bindingUntil: string;
  readonly version: number;
  /** Sends the confirmation: staff and owners in the portal use different endpoints. */
  readonly confirm: (body: SubsidyEndRequest) => Promise<unknown>;
}

/**
 * Confirms that the subsidy binding of a unit ended or was extended (requirement 048, decisions 143-144); used by the
 * management on the property page and by owners in the portal.
 */
@Component({
  selector: 'ot-subsidy-end-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatRadioModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('units.subsidyEnd.title', { name: data.unitName }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p>
            {{ t('units.subsidyEnd.intro', { date: formatDate(data.bindingUntil, lang) }) }}
          </p>
          <mat-radio-group
            formControlName="outcome"
            class="outcomes"
            [attr.aria-label]="t('units.subsidyEnd.title', { name: data.unitName })"
          >
            <mat-radio-button value="ENDED" data-testid="subsidy-end-ended">
              {{ t('units.subsidyEnd.ended') }}
            </mat-radio-button>
            <mat-radio-button value="EXTENDED" data-testid="subsidy-end-extended">
              {{ t('units.subsidyEnd.extended') }}
            </mat-radio-button>
          </mat-radio-group>
          @if (outcome() === 'EXTENDED') {
            <mat-form-field>
              <mat-label>{{ t('units.subsidyEnd.extendedUntil') }}</mat-label>
              <input
                [matDatepicker]="pickerExtended"
                matInput
                formControlName="extendedUntil"
                data-testid="subsidy-end-until"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerExtended" />
              <mat-datepicker #pickerExtended />
              @if (message('extendedUntil'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('units.subsidyEnd.note') }}</mat-label>
            <textarea
              matInput
              rows="2"
              maxlength="500"
              formControlName="note"
              data-testid="subsidy-end-note"
            ></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="subsidy-end-save"
            [disabled]="saving()"
          >
            {{ t('units.subsidyEnd.confirm') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      max-width: 32rem;
    }
    .outcomes {
      display: flex;
      flex-direction: column;
      align-items: flex-start;
      margin-bottom: var(--ot-space-2);
    }
  `,
})
export class SubsidyEndDialog {
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<SubsidyEndDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<SubsidyEndData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly formatDate = formatDate;
  protected readonly form = new FormGroup({
    outcome: new FormControl<'ENDED' | 'EXTENDED'>('ENDED', { nonNullable: true }),
    extendedUntil: new FormControl('', {
      nonNullable: true,
      validators: (c) => this.afterBinding(c),
    }),
    note: new FormControl('', { nonNullable: true, validators: Validators.maxLength(500) }),
  });

  /** The template follows the choice (zoneless: a signal, not the form value). */
  protected readonly outcome = toSignal(this.form.controls.outcome.valueChanges, {
    initialValue: this.form.controls.outcome.value,
  });

  constructor() {
    this.form.controls.outcome.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe(() => this.form.controls.extendedUntil.updateValueAndValidity());
  }

  /** An extension needs a new end after the old one. */
  private afterBinding(control: AbstractControl<string>): ValidationErrors | null {
    if (this.form?.controls.outcome.value !== 'EXTENDED') {
      return null;
    }
    if (!control.value) {
      return { required: true };
    }
    return control.value > this.data.bindingUntil ? null : { afterBindingEnd: true };
  }

  protected message(field: 'extendedUntil') {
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
      await this.data.confirm({
        outcome: v.outcome,
        extendedUntil: v.outcome === 'EXTENDED' ? v.extendedUntil : undefined,
        note: v.note.trim() || undefined,
        version: this.data.version,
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
