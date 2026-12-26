import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import {
  Api,
  MeteringServiceRequest,
  MeteringServiceResponse,
  createMeteringService,
  updateMeteringService,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface MeteringServiceDialogData {
  readonly service?: MeteringServiceResponse;
}

type AuthType = MeteringServiceRequest['authType'];

/**
 * The access to a metering company (requirement 183, decision 522): a web service with Basic or OAuth2 client
 * credentials, or files only. The secret is never shown; empty keeps the stored one.
 */
@Component({
  selector: 'ot-metering-service-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
    TranslocoPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(30rem, 80vw);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: 0 0 var(--ot-space-3);
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'metering.dialog'">
      <h2 mat-dialog-title>{{ t(data.service ? 'editTitle' : 'createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('name') }}</mat-label>
            <input matInput formControlName="name" data-testid="metering-name" />
            @if (message('name'); as m) {
              <mat-error>{{ m.key | transloco: m.params }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('authType') }}</mat-label>
            <mat-select formControlName="authType" data-testid="metering-auth-type">
              @for (type of authTypes; track type) {
                <mat-option [value]="type">{{ t('authTypes.' + type) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @if (authType() === 'FILE') {
            <p class="hint">{{ t('fileHint') }}</p>
          } @else {
            <p class="hint">{{ t('webHint') }}</p>
            <mat-form-field>
              <mat-label>{{ t('baseUrl') }}</mat-label>
              <input
                matInput
                formControlName="baseUrl"
                placeholder="https://"
                data-testid="metering-base-url"
              />
              @if (message('baseUrl'); as m) {
                <mat-error>{{ m.key | transloco: m.params }}</mat-error>
              }
            </mat-form-field>
            @if (authType() === 'BASIC') {
              <mat-form-field>
                <mat-label>{{ t('username') }}</mat-label>
                <input
                  matInput
                  formControlName="username"
                  autocomplete="off"
                  data-testid="metering-username"
                />
              </mat-form-field>
            } @else {
              <mat-form-field>
                <mat-label>{{ t('tokenUrl') }}</mat-label>
                <input matInput formControlName="tokenUrl" data-testid="metering-token-url" />
                @if (message('tokenUrl'); as m) {
                  <mat-error>{{ m.key | transloco: m.params }}</mat-error>
                }
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('clientId') }}</mat-label>
                <input matInput formControlName="clientId" data-testid="metering-client-id" />
              </mat-form-field>
            }
            <mat-form-field>
              <mat-label>{{ t(authType() === 'BASIC' ? 'password' : 'clientSecret') }}</mat-label>
              <input
                matInput
                type="password"
                formControlName="secret"
                autocomplete="new-password"
                data-testid="metering-secret"
              />
              @if (data.service?.secretStored) {
                <mat-hint>{{ t('secretStored') }}</mat-hint>
              }
              @if (message('secret'); as m) {
                <mat-error>{{ m.key | transloco: m.params }}</mat-error>
              }
            </mat-form-field>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="metering-save"
            [disabled]="saving()"
          >
            {{ t('save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class MeteringServiceDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<MeteringServiceDialog, MeteringServiceResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<MeteringServiceDialogData>(MAT_DIALOG_DATA);

  protected readonly authTypes: readonly AuthType[] = ['FILE', 'BASIC', 'OAUTH2'];
  protected readonly saving = signal(false);
  private readonly service = this.data.service;

  protected readonly form = new FormGroup({
    name: new FormControl(this.service?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(100)],
    }),
    authType: new FormControl<AuthType>(this.service?.authType ?? 'FILE', { nonNullable: true }),
    baseUrl: new FormControl(this.service?.baseUrl ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(500),
    }),
    username: new FormControl(this.service?.username ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    tokenUrl: new FormControl(this.service?.tokenUrl ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(500),
    }),
    clientId: new FormControl(this.service?.clientId ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    secret: new FormControl('', { nonNullable: true, validators: Validators.maxLength(1000) }),
  });

  protected readonly authType = toSignal(this.form.controls.authType.valueChanges, {
    initialValue: this.form.controls.authType.value,
  });

  protected message(field: keyof typeof this.form.controls) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const web = v.authType !== 'FILE';
    const body: MeteringServiceRequest = {
      name: v.name.trim(),
      authType: v.authType,
      ...(web && v.baseUrl.trim() ? { baseUrl: v.baseUrl.trim() } : {}),
      ...(v.authType === 'BASIC' && v.username.trim() ? { username: v.username.trim() } : {}),
      ...(v.authType === 'OAUTH2' && v.tokenUrl.trim() ? { tokenUrl: v.tokenUrl.trim() } : {}),
      ...(v.authType === 'OAUTH2' && v.clientId.trim() ? { clientId: v.clientId.trim() } : {}),
      ...(web && v.secret ? { secret: v.secret } : {}),
    };
    this.saving.set(true);
    try {
      const saved = this.service
        ? await this.api.invoke(updateMeteringService, {
            id: this.service.id,
            body: { ...body, version: this.service.version },
          })
        : await this.api.invoke(createMeteringService, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
