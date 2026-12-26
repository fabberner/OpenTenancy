import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { changeOwnPassword } from '../../api/fn/user-administration/change-own-password';
import { resetLocalPassword } from '../../api/fn/user-administration/reset-local-password';
import { SaveFeedback } from '../forms/save-feedback.service';
import { validationMessage } from '../forms/validation-messages';
import { Notice } from '../layout/notice';

/** At least as long as the backend requires (LocalUserController). */
export const MIN_PASSWORD = 10;
export const MAX_PASSWORD = 128;

/** The own password (no user given) or a new password an administrator sets for a user (desktop app, 100). */
export interface PasswordDialogData {
  readonly user?: { readonly id: number; readonly name: string };
}

function newPassword(): FormControl<string> {
  return new FormControl('', {
    nonNullable: true,
    validators: [
      Validators.required,
      Validators.minLength(MIN_PASSWORD),
      Validators.maxLength(MAX_PASSWORD),
    ],
  });
}

@Component({
  selector: 'ot-password-dialog',
  imports: [
    Notice,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'password'">
      <h2 mat-dialog-title>
        {{ data.user ? t('setTitle', { name: data.user.name }) : t('changeTitle') }}
      </h2>
      <mat-dialog-content class="content" [formGroup]="form">
        @if (!data.user) {
          <mat-form-field>
            <mat-label>{{ t('current') }}</mat-label>
            <input
              matInput
              type="password"
              formControlName="current"
              autocomplete="current-password"
              data-testid="password-current"
              required
            />
          </mat-form-field>
        } @else {
          <p class="hint">{{ t('setHint') }}</p>
        }
        <mat-form-field>
          <mat-label>{{ t('new') }}</mat-label>
          <input
            matInput
            type="password"
            formControlName="next"
            autocomplete="new-password"
            data-testid="password-new"
            required
          />
          <mat-hint>{{ t('hint') }}</mat-hint>
          @if (validationMessage(form.controls.next.errors); as message) {
            <mat-error>{{ message.key | transloco: message.params }}</mat-error>
          }
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('repeat') }}</mat-label>
          <input
            matInput
            type="password"
            formControlName="repeat"
            autocomplete="new-password"
            data-testid="password-repeat"
            required
          />
        </mat-form-field>
        @if (mismatch()) {
          <ot-notice tone="error" data-testid="password-mismatch">{{ t('mismatch') }}</ot-notice>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>
          <ng-container *transloco="let c">{{ c('common.cancel') }}</ng-container>
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="password-save"
          [disabled]="saving() || form.invalid || mismatch()"
          (click)="save()"
        >
          <ng-container *transloco="let c">{{ c('common.save') }}</ng-container>
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      min-width: min(26rem, 80vw);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PasswordDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref = inject<MatDialogRef<PasswordDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<PasswordDialogData>(MAT_DIALOG_DATA);
  protected readonly validationMessage = validationMessage;

  protected readonly form = new FormGroup({
    current: new FormControl('', {
      nonNullable: true,
      validators: this.data.user ? [] : [Validators.required, Validators.maxLength(MAX_PASSWORD)],
    }),
    next: newPassword(),
    repeat: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  });
  private readonly values = toSignal(this.form.valueChanges, { initialValue: this.form.value });
  protected readonly saving = signal(false);

  protected mismatch(): boolean {
    const { next, repeat } = this.values();
    return !!repeat && next !== repeat;
  }

  protected async save(): Promise<void> {
    const { current, next } = this.form.getRawValue();
    this.saving.set(true);
    try {
      if (this.data.user) {
        await this.api.invoke(resetLocalPassword, {
          id: this.data.user.id,
          body: { password: next },
        });
      } else {
        await this.api.invoke(changeOwnPassword, {
          body: { currentPassword: current, newPassword: next },
        });
      }
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.ref.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
