import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, StatementSummaryResponse, postStatement, sendStatement } from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';

export interface StatementSendData {
  readonly statement: StatementSummaryResponse;
  /** Deadline of the run (§ 556 (3) BGB); empty outside Germany (requirement 064). */
  readonly deadline?: string;
  /** Already sent, but the email failed: records the day the letter went by post (requirement 209). */
  readonly posting?: boolean;
}

function today(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** Record the sending of a statement: balance charge, new prepayment and the letter (requirement 016). */
@Component({
  selector: 'ot-statement-send-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t(texts + '.title') }}</h2>
      <mat-dialog-content class="content">
        <p>
          {{ data.statement.tenantNames?.join('; ') }} ·
          {{
            t(
              data.statement.balance < 0
                ? 'statements.fields.credit'
                : 'statements.fields.additional'
            )
          }}
          {{ formatMoney(abs(data.statement.balance), lang) }}
        </p>
        <mat-form-field>
          <mat-label>{{ t(texts + '.date') }}</mat-label>
          <input
            [matDatepicker]="pickerSendDate"
            matInput
            [formControl]="sentDate"
            [min]="data.posting ? (data.statement.sentDate ?? null) : null"
            [max]="data.posting ? today : null"
            data-testid="send-date"
          />
          <mat-datepicker-toggle matIconSuffix [for]="pickerSendDate" />
          <mat-datepicker #pickerSendDate />
          @if (message(); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <p class="hint">{{ t(texts + '.hint') }}</p>
        @if (late()) {
          <ot-notice tone="error" role="alert" data-testid="send-late">
            {{ t(texts + '.late', { date: formatDate(data.deadline, lang) }) }}
          </ot-notice>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="send-save"
          [disabled]="saving()"
          (click)="save()"
        >
          {{ t(texts + '.action') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class StatementSendDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<StatementSendDialog, StatementSummaryResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<StatementSendData>(MAT_DIALOG_DATA);

  protected readonly texts = this.data.posting ? 'statements.posting' : 'statements.send';
  protected readonly today = today();
  protected readonly saving = signal(false);
  protected readonly sentDate = new FormControl(today(), {
    nonNullable: true,
    validators: Validators.required,
  });
  private readonly date = toSignal(this.sentDate.valueChanges, {
    initialValue: this.sentDate.value,
  });
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly abs = Math.abs;

  /** Sent after the deadline: additional payments of residential leases are no longer charged. */
  protected late(): boolean {
    return !!this.date() && !!this.data.deadline && this.date() > this.data.deadline;
  }

  protected message() {
    return validationMessage(this.sentDate.errors);
  }

  protected async save(): Promise<void> {
    if (this.sentDate.invalid) {
      this.sentDate.markAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      const { id, version } = this.data.statement;
      const date = this.sentDate.value;
      const sent = this.data.posting
        ? await this.api.invoke(postStatement, { id, body: { postedDate: date, version } })
        : await this.api.invoke(sendStatement, { id, body: { sentDate: date, version } });
      this.feedback.saved();
      this.dialogRef.close(sent);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
