import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { offerAppointments } from '../../api/fn/appointments/offer-appointments';
import { listLeases } from '../../api/fn/leases/list-leases';
import type { OfferResponse } from '../../api/models/offer-response';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { instantOf } from './calendar';

export interface OfferDialogData {
  /** The lease whose tenants choose; or the leases of the property to choose from. */
  readonly leaseId?: number;
  readonly propertyId?: number;
  readonly title?: string;
  readonly place?: string;
  readonly ticketId?: number;
  readonly handoverProtocolId?: number;
  readonly portalRequestId?: number;
}

type SlotGroup = FormGroup<{
  day: FormControl<string>;
  from: FormControl<string>;
  to: FormControl<string>;
}>;

/** Offers 1–10 time slots to the tenants of a lease, who pick one in the portal (decision 486). */
@Component({
  selector: 'ot-offer-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('appointments.offer') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          @if (!data.leaseId) {
            <mat-form-field>
              <mat-label>{{ t('appointments.fields.lease') }}</mat-label>
              <mat-select formControlName="leaseId" data-testid="offer-lease">
                @for (l of leases.value() ?? []; track l.id) {
                  <mat-option [value]="l.id">
                    {{ l.reference ?? '#' + l.id }} · {{ l.unitNames.join(', ') }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('appointments.fields.title') }}</mat-label>
            <input matInput formControlName="title" data-testid="offer-title" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('appointments.fields.place') }}</mat-label>
            <input matInput formControlName="place" data-testid="offer-place" />
          </mat-form-field>
          <h3>{{ t('appointments.slots') }}</h3>
          @for (slot of slots.controls; track slot; let i = $index) {
            <div class="slot" [formGroup]="slot">
              <mat-form-field>
                <mat-label>{{ t('appointments.fields.day') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="picker"
                  formControlName="day"
                  [attr.data-testid]="'offer-slot-day-' + i"
                />
                <mat-datepicker-toggle matIconSuffix [for]="picker" />
                <mat-datepicker #picker />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('appointments.fields.from') }}</mat-label>
                <input
                  matInput
                  type="time"
                  formControlName="from"
                  [attr.data-testid]="'offer-slot-from-' + i"
                />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('appointments.fields.to') }}</mat-label>
                <input
                  matInput
                  type="time"
                  formControlName="to"
                  [attr.data-testid]="'offer-slot-to-' + i"
                />
              </mat-form-field>
              <button
                matIconButton
                type="button"
                (click)="slots.removeAt(i)"
                [disabled]="slots.length === 1"
                disabledInteractive
                [attr.aria-label]="t('common.delete')"
                [matTooltip]="
                  slots.length === 1 ? t('appointments.oneSlotNeeded') : t('common.delete')
                "
              >
                <mat-icon>delete</mat-icon>
              </button>
            </div>
          }
          @if (slots.length < 10) {
            <button matButton type="button" (click)="addSlot()" data-testid="offer-slot-add">
              <mat-icon>add</mat-icon>{{ t('appointments.addSlot') }}
            </button>
          }
          <mat-form-field>
            <mat-label>{{ t('appointments.fields.note') }}</mat-label>
            <textarea matInput rows="2" formControlName="note"></textarea>
          </mat-form-field>
          <p class="hint">{{ t('appointments.offerHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" [disabled]="saving()" data-testid="offer-save">
            {{ t('appointments.sendOffer') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: flex;
      flex-direction: column;
    }
    .slot {
      display: grid;
      grid-template-columns: 1fr 120px 120px auto;
      gap: var(--ot-space-2);
      align-items: center;
    }
    h3 {
      margin: var(--ot-space-2) 0 0;
      font: var(--mat-sys-title-small);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class OfferDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<OfferDialog, OfferResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<OfferDialogData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);

  protected readonly slots = new FormArray<SlotGroup>([this.slot()]);
  protected readonly form = new FormGroup({
    leaseId: new FormControl<number | null>(this.data.leaseId ?? null, Validators.required),
    title: new FormControl(this.data.title ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    place: new FormControl(this.data.place ?? '', { nonNullable: true }),
    note: new FormControl('', { nonNullable: true }),
    slots: this.slots,
  });
  protected readonly leases = resource({
    loader: async () =>
      this.data.propertyId
        ? (
            await this.api.invoke(listLeases, {
              propertyId: [this.data.propertyId],
              size: 100,
            })
          ).items.filter((l) => l.status === 'ACTIVE' || l.status === 'TERMINATED')
        : [],
  });

  private slot(): SlotGroup {
    return new FormGroup({
      day: new FormControl('', { nonNullable: true, validators: Validators.required }),
      from: new FormControl('09:00', { nonNullable: true, validators: Validators.required }),
      to: new FormControl('10:00', { nonNullable: true, validators: Validators.required }),
    });
  }

  protected addSlot(): void {
    const last = this.slots.at(-1).getRawValue();
    const next = this.slot();
    next.patchValue(last);
    this.slots.push(next);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const offer = await this.api.invoke(offerAppointments, {
        body: {
          leaseId: v.leaseId!,
          title: v.title.trim(),
          ...(v.place.trim() ? { place: v.place.trim() } : {}),
          ...(v.note.trim() ? { note: v.note.trim() } : {}),
          ...(this.data.ticketId ? { ticketId: this.data.ticketId } : {}),
          ...(this.data.handoverProtocolId
            ? { handoverProtocolId: this.data.handoverProtocolId }
            : {}),
          ...(this.data.portalRequestId ? { portalRequestId: this.data.portalRequestId } : {}),
          slots: v.slots.map((s) => ({
            startsAt: instantOf(s.day, s.from),
            endsAt: instantOf(s.day, s.to),
          })),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(offer);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
