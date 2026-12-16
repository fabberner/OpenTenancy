import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, TicketResponse, changeTicketStatus } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TicketStatus, statusAction } from './tickets';

export interface TicketStatusDialogData {
  readonly ticket: TicketResponse;
  readonly status: TicketStatus;
}

/** Change the status of a ticket with an optional note for the history (decision 56). */
@Component({
  selector: 'ot-ticket-status-dialog',
  imports: [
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
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t('tickets.statusChange.title', { status: t('tickets.statuses.' + data.status) }) }}
      </h2>
      <mat-dialog-content class="content">
        <mat-form-field>
          <mat-label>{{ t('tickets.statusChange.note') }}</mat-label>
          <textarea
            matInput
            rows="3"
            [formControl]="note"
            data-testid="ticket-status-note"
          ></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="ticket-status-save"
          [disabled]="saving() || note.invalid"
          (click)="save()"
        >
          {{ t('tickets.statusActions.' + action) }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class TicketStatusDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<TicketStatusDialog, TicketResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<TicketStatusDialogData>(MAT_DIALOG_DATA);

  protected readonly action = statusAction(this.data.ticket, this.data.status);
  protected readonly saving = signal(false);
  protected readonly note = new FormControl('', {
    nonNullable: true,
    validators: Validators.maxLength(4000),
  });

  protected async save(): Promise<void> {
    this.saving.set(true);
    try {
      const note = this.note.value.trim();
      const saved = await this.api.invoke(changeTicketStatus, {
        id: this.data.ticket.id,
        body: {
          status: this.data.status,
          version: this.data.ticket.version,
          ...(note ? { note } : {}),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
