import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, TicketResponse, orderTicket } from '../../api';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  maxDecimals,
  maxIntegerDigits,
  validationMessage,
} from '../../core/forms/validation-messages';

/**
 * Order the contractor with cost limit and note for access and contact on site (decision 58). The
 * order letter follows with requirement 019; until then the order is recorded in the history.
 */
@Component({
  selector: 'ot-ticket-order-dialog',
  imports: [
    ReactiveFormsModule,
    MatAutocompleteModule,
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
      <h2 mat-dialog-title>{{ t('tickets.order.title', { ref: ticket.reference }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('tickets.fields.vendor') }}</mat-label>
            <input
              matInput
              formControlName="vendor"
              data-testid="order-vendor"
              [matAutocomplete]="vendorSuggestions"
            />
            <mat-autocomplete #vendorSuggestions="matAutocomplete" [displayWith]="contactName">
              @for (c of vendors(); track c.id) {
                <mat-option [value]="c">{{ c.displayName }}</mat-option>
              }
            </mat-autocomplete>
            @if (message('vendor'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('tickets.fields.costLimit') }}</mat-label>
            <input
              matInput
              type="number"
              step="0.01"
              formControlName="costLimit"
              data-testid="order-cost-limit"
            />
            <span matTextSuffix>€</span>
            @if (message('costLimit'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('tickets.order.note') }}</mat-label>
            <textarea matInput rows="3" formControlName="note" data-testid="order-note"></textarea>
            <mat-hint>{{ t('tickets.order.noteHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="order-save" [disabled]="saving()">
            {{ t('tickets.order.submit') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class TicketOrderDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<TicketOrderDialog, TicketResponse | 'reload'>>(MatDialogRef);
  protected readonly ticket = inject<TicketResponse>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly contactName = contactName;
  protected readonly form = new FormGroup({
    vendor: new FormControl<ContactOption | string | null>(
      this.ticket.vendorContactId
        ? { id: this.ticket.vendorContactId, displayName: this.ticket.vendorName ?? '' }
        : null,
      [Validators.required, selectedContact],
    ),
    // The server's limit (@Digits(integer = 10, fraction = 2)), checked here with a clear message (requirement 121).
    costLimit: new FormControl<number | null>(this.ticket.costLimit ?? null, [
      Validators.min(0),
      maxIntegerDigits(10),
      maxDecimals(2),
    ]),
    note: new FormControl('', { nonNullable: true, validators: Validators.maxLength(4000) }),
  });
  protected readonly vendors = contactSuggestions(
    toSignal(this.form.controls.vendor.valueChanges, {
      initialValue: this.form.controls.vendor.value,
    }),
  );

  protected message(field: keyof typeof this.form.controls) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const vendor = v.vendor as ContactOption;
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(orderTicket, {
        id: this.ticket.id,
        body: {
          vendorContactId: vendor.id,
          ...(v.costLimit !== null ? { costLimit: v.costLimit } : {}),
          ...(v.note.trim() ? { note: v.note.trim() } : {}),
          version: this.ticket.version,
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
