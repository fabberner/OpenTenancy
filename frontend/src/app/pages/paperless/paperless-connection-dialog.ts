import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  PaperlessCheckResponse,
  PaperlessConnectionRequest,
  PaperlessConnectionResponse,
  deletePaperlessConnection,
  savePaperlessConnection,
  testPaperlessConnection,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { problemOf } from '../../core/forms/problem';
import { Notice } from '../../core/layout/notice';

export type PaperlessConnectionDialogResult = PaperlessConnectionResponse | 'deleted';

/**
 * Connects Paperless-ngx or changes the connection (requirement 163): address, API token, the tags of the inbox and
 * the custom fields used for bills. "Check" tries the values before saving.
 */
@Component({
  selector: 'ot-paperless-connection-dialog',
  imports: [
    Notice,
    MatButtonModule,
    MatDialogModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'paperless.connection'">
      <h2 mat-dialog-title>{{ existing ? t('editTitle') : t('newTitle') }}</h2>
      <mat-dialog-content>
        <form class="form" [formGroup]="form">
          <mat-form-field>
            <mat-label>{{ t('baseUrl') }}</mat-label>
            <input
              matInput
              formControlName="baseUrl"
              type="url"
              placeholder="https://paperless.example.org"
              data-testid="paperless-base-url"
            />
            <mat-hint>{{ t('baseUrlHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('token') }}</mat-label>
            <input
              matInput
              formControlName="token"
              type="password"
              autocomplete="off"
              data-testid="paperless-token"
            />
            <mat-hint>{{ existing ? t('tokenKept') : t('tokenHint') }}</mat-hint>
          </mat-form-field>
          <mat-expansion-panel>
            <mat-expansion-panel-header data-testid="paperless-names">
              <mat-panel-title>{{ t('names') }}</mat-panel-title>
            </mat-expansion-panel-header>
            <p class="hint">{{ t('namesHint') }}</p>
            <mat-form-field>
              <mat-label>{{ t('inboxTag') }}</mat-label>
              <input matInput formControlName="inboxTag" data-testid="paperless-inbox-tag" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('filedTag') }}</mat-label>
              <input matInput formControlName="filedTag" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('ignoredTag') }}</mat-label>
              <input matInput formControlName="ignoredTag" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('invoiceNumberField') }}</mat-label>
              <input matInput formControlName="invoiceNumberField" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('amountField') }}</mat-label>
              <input matInput formControlName="amountField" />
            </mat-form-field>
          </mat-expansion-panel>
        </form>
        <div role="status" aria-live="polite" data-testid="paperless-check-result">
          @if (check(); as c) {
            <p class="success">
              {{ t('checked', { version: c.serverVersion ?? '–', api: c.apiVersion }) }}
              @if (c.inboxDocuments !== undefined && c.inboxDocuments !== null) {
                {{ t('inboxDocuments', { count: c.inboxDocuments }) }}
              }
            </p>
            @if (c.missingTags.length) {
              <p class="hint">{{ t('missingTags', { tags: c.missingTags.join(', ') }) }}</p>
            }
          }
          @if (problem(); as p) {
            <ot-notice tone="warning">{{ t('problems.' + p) }}</ot-notice>
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        @if (existing) {
          <button
            matButton
            type="button"
            class="remove"
            data-testid="paperless-delete"
            [disabled]="busy()"
            (click)="remove()"
          >
            {{ t('delete') }}
          </button>
        }
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton="outlined"
          type="button"
          data-testid="paperless-test"
          [disabled]="form.invalid || busy()"
          (click)="test()"
        >
          {{ t('test') }}
        </button>
        <button
          matButton="filled"
          type="button"
          data-testid="paperless-save"
          [disabled]="form.invalid || busy()"
          (click)="save()"
        >
          {{ t('save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .form {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      padding-top: var(--ot-space-2);
    }
    mat-expansion-panel mat-form-field {
      width: 100%;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .success {
      color: var(--mat-sys-primary);
    }
    .warning,
    .remove {
      color: var(--mat-sys-error);
    }
    .remove {
      margin-right: auto;
    }
  `,
})
export class PaperlessConnectionDialog {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly ref =
    inject<MatDialogRef<PaperlessConnectionDialog, PaperlessConnectionDialogResult>>(MatDialogRef);
  private readonly data = inject<PaperlessConnectionResponse>(MAT_DIALOG_DATA);

  protected readonly existing = this.data.connected ? this.data : null;
  protected readonly busy = signal(false);
  protected readonly check = signal<PaperlessCheckResponse | null>(null);
  protected readonly problem = signal<string | null>(null);

  protected readonly form = new FormGroup({
    baseUrl: new FormControl(this.data.baseUrl ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^https?:\/\/\S+$/i)],
    }),
    token: new FormControl('', {
      nonNullable: true,
      validators: this.existing ? [] : [Validators.required],
    }),
    inboxTag: new FormControl(this.data.inboxTag, {
      nonNullable: true,
      validators: Validators.required,
    }),
    filedTag: new FormControl(this.data.filedTag, {
      nonNullable: true,
      validators: Validators.required,
    }),
    ignoredTag: new FormControl(this.data.ignoredTag, {
      nonNullable: true,
      validators: Validators.required,
    }),
    invoiceNumberField: new FormControl(this.data.invoiceNumberField, {
      nonNullable: true,
      validators: Validators.required,
    }),
    amountField: new FormControl(this.data.amountField, {
      nonNullable: true,
      validators: Validators.required,
    }),
  });

  protected async test(): Promise<void> {
    await this.run(async () => {
      this.check.set(await this.api.invoke(testPaperlessConnection, { body: this.request() }));
    });
  }

  protected async save(): Promise<void> {
    await this.run(async () => {
      this.ref.close(await this.api.invoke(savePaperlessConnection, { body: this.request() }));
    });
  }

  protected async remove(): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'paperless.connection.deleteTitle',
      messageKey: 'paperless.connection.deleteMessage',
      confirmKey: 'paperless.connection.delete',
    });
    if (!confirmed) {
      return;
    }
    await this.run(async () => {
      await this.api.invoke(deletePaperlessConnection, { version: this.existing!.version! });
      this.ref.close('deleted');
    });
  }

  private async run(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.problem.set(null);
    this.check.set(null);
    try {
      await work();
    } catch (error) {
      const problem = problemOf(error);
      this.problem.set(
        problem?.code ?? (problem?.status === 400 ? 'VALIDATION_FAILED' : 'PAPERLESS_ERROR'),
      );
    } finally {
      this.busy.set(false);
    }
  }

  private request(): PaperlessConnectionRequest {
    const v = this.form.getRawValue();
    return {
      baseUrl: v.baseUrl.trim(),
      ...(v.token.trim() ? { token: v.token.trim() } : {}),
      inboxTag: v.inboxTag.trim(),
      filedTag: v.filedTag.trim(),
      ignoredTag: v.ignoredTag.trim(),
      invoiceNumberField: v.invoiceNumberField.trim(),
      amountField: v.amountField.trim(),
      ...(this.existing?.version === undefined ? {} : { version: this.existing.version }),
    };
  }
}
