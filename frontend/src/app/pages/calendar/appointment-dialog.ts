import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { cancelAppointment } from '../../api/fn/appointments/cancel-appointment';
import { createAppointment } from '../../api/fn/appointments/create-appointment';
import { getCalendar } from '../../api/fn/appointments/get-calendar';
import { updateAppointment } from '../../api/fn/appointments/update-appointment';
import { listUsers } from '../../api/fn/users/list-users';
import type { AppointmentRequest } from '../../api/models/appointment-request';
import type { AppointmentResponse } from '../../api/models/appointment-response';
import type { SavedResponse } from '../../api/models/saved-response';
import { ContactOption, contactName, contactSuggestions } from '../../core/contacts/contact-search';
import { dialogSize } from '../../core/dialog/dialog-size';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { Notice } from '../../core/layout/notice';
import { Notify } from '../../core/notify';
import { today } from '../tasks/tasks';
import { instantOf, isoDay, overlapping, timeOf } from './calendar';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { openCircular } from '../circulars/circular-list';

/** What the appointment belongs to (requirement 177): set by the page it is planned from. */
export interface AppointmentLinks {
  readonly propertyId?: number;
  readonly unitId?: number;
  readonly leaseId?: number;
  readonly ticketId?: number;
  readonly inspectionId?: number;
  readonly handoverProtocolId?: number;
  readonly portalRequestId?: number;
}

export interface AppointmentDialogData {
  readonly appointment?: AppointmentResponse;
  readonly links?: AppointmentLinks;
  readonly title?: string;
  readonly place?: string;
  readonly day?: string;
  readonly contacts?: readonly ContactOption[];
}

export type AppointmentDialogResult = SavedResponse | AppointmentResponse | undefined;

/**
 * Opens the appointment dialog (requirement 216): from the calendar, a ticket, a lease, a unit, a property, an
 * inspection or a handover protocol, with title, place, links and contacts of the object.
 */
export function openAppointmentDialog(
  dialog: MatDialog,
  data: AppointmentDialogData,
): MatDialogRef<AppointmentDialog, AppointmentDialogResult> {
  return dialog.open<AppointmentDialog, AppointmentDialogData, AppointmentDialogResult>(
    AppointmentDialog,
    { ...dialogSize('m'), data },
  );
}

/** Plans or changes an appointment with staff and contacts; contacts are invited by email (decisions 482–483). */
@Component({
  selector: 'ot-appointment-dialog',
  imports: [
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    Notice,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ data.appointment ? t('appointments.edit') : t('appointments.create') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field class="wide">
            <mat-label>{{ t('appointments.fields.title') }}</mat-label>
            <input matInput formControlName="title" data-testid="appointment-title" />
            <mat-hint>{{ t('appointments.titleHint') }}</mat-hint>
            @if (message('title'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('appointments.fields.day') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerDay"
              formControlName="day"
              data-testid="appointment-day"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerDay" />
            <mat-datepicker #pickerDay />
          </mat-form-field>
          <mat-checkbox formControlName="allDay" data-testid="appointment-all-day">
            {{ t('appointments.fields.allDay') }}
          </mat-checkbox>
          @if (!allDay()) {
            <mat-form-field>
              <mat-label>{{ t('appointments.fields.from') }}</mat-label>
              <input matInput type="time" formControlName="from" data-testid="appointment-from" />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('appointments.fields.to') }}</mat-label>
              <input matInput type="time" formControlName="to" data-testid="appointment-to" />
              @if (timeError()) {
                <mat-hint class="error">{{ t('appointments.endBeforeStart') }}</mat-hint>
              }
            </mat-form-field>
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('appointments.fields.place') }}</mat-label>
            <input matInput formControlName="place" data-testid="appointment-place" />
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('appointments.fields.staff') }}</mat-label>
            <mat-select formControlName="userIds" multiple data-testid="appointment-staff">
              @for (u of users.value() ?? []; track u.id) {
                <mat-option [value]="u.id">{{ u.displayName ?? '#' + u.id }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <div class="wide contacts">
            <mat-chip-set [attr.aria-label]="t('appointments.fields.contacts')">
              @for (c of contacts(); track c.id) {
                <mat-chip
                  (removed)="removeContact(c)"
                  [attr.data-testid]="'appointment-contact-' + c.id"
                >
                  {{ c.displayName }}
                  @if (withoutEmail.has(c.id)) {
                    <span class="no-email" data-testid="appointment-no-email">
                      · {{ t('appointments.noEmail') }}
                    </span>
                  }
                  <button matChipRemove [attr.aria-label]="t('common.delete')">
                    <mat-icon>cancel</mat-icon>
                  </button>
                </mat-chip>
              }
            </mat-chip-set>
            <mat-form-field>
              <mat-label>{{ t('appointments.fields.contacts') }}</mat-label>
              <input
                matInput
                [formControl]="contactSearch"
                [matAutocomplete]="contactOptions"
                data-testid="appointment-contact-search"
              />
              <mat-autocomplete
                #contactOptions="matAutocomplete"
                [displayWith]="contactName"
                (optionSelected)="addContact($event.option.value)"
              >
                @for (c of suggestions(); track c.id) {
                  <mat-option [value]="c">{{ c.displayName }}</mat-option>
                }
              </mat-autocomplete>
            </mat-form-field>
          </div>
          <mat-checkbox formControlName="invite" class="wide" data-testid="appointment-invite">
            {{ t('appointments.invite') }}
          </mat-checkbox>
          <mat-form-field class="wide">
            <mat-label>{{ t('appointments.fields.note') }}</mat-label>
            <textarea matInput rows="2" formControlName="note"></textarea>
          </mat-form-field>
          @if (overlaps().length > 0) {
            <ot-notice tone="info" class="wide" data-testid="appointment-overlaps">
              @for (o of overlaps(); track o.appointment.id) {
                <div>
                  {{
                    t('appointments.overlaps', {
                      time: o.appointment.allDay
                        ? t('appointments.fields.allDay')
                        : timeOf(o.appointment.startsAt) + '–' + timeOf(o.appointment.endsAt),
                      title: o.appointment.title,
                      names: o.names.join(', '),
                    })
                  }}
                </div>
              }
            </ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          @if (data.appointment && data.appointment.status === 'PLANNED') {
            <button
              matButton
              type="button"
              (click)="cancelAppointment()"
              data-testid="appointment-cancel"
              class="cancel"
            >
              {{ t('appointments.cancelAppointment') }}
            </button>
          }
          @if (
            data.appointment &&
            data.appointment.status === 'PLANNED' &&
            data.appointment.propertyId &&
            currentUser.canWriteLetters()
          ) {
            <button
              matButton
              type="button"
              (click)="informTenants()"
              data-testid="appointment-circular"
            >
              <mat-icon>campaign</mat-icon>
              {{ t('circulars.informTenants') }}
            </button>
          }
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="appointment-save"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .fields {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
      column-gap: var(--ot-space-4);
      align-items: center;
    }
    .wide {
      grid-column: 1 / -1;
    }
    .contacts {
      display: flex;
      flex-direction: column;
    }
    .error {
      color: var(--mat-sys-error);
    }
    .cancel {
      margin-right: auto;
    }
    .no-email {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AppointmentDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  private readonly dialog = inject(MatDialog);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly dialogRef =
    inject<MatDialogRef<AppointmentDialog, AppointmentDialogResult>>(MatDialogRef);
  protected readonly data = inject<AppointmentDialogData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly timeError = signal(false);
  protected readonly contactName = contactName;
  protected readonly timeOf = timeOf;
  private readonly appointment = this.data.appointment;
  /** Contacts of the saved appointment without email address: they were not invited (requirement 216). */
  protected readonly withoutEmail = new Set(
    (this.appointment?.participants ?? [])
      .filter((p) => p.contactId != null && !p.hasEmail)
      .map((p) => p.contactId!),
  );

  protected readonly contacts = signal<readonly ContactOption[]>(
    this.appointment
      ? this.appointment.participants
          .filter((p) => p.contactId)
          .map((p) => ({ id: p.contactId!, displayName: p.name ?? '' }))
      : (this.data.contacts ?? []),
  );
  protected readonly contactSearch = new FormControl<ContactOption | string | null>(null);
  protected readonly suggestions = contactSuggestions(
    toSignal(this.contactSearch.valueChanges, { initialValue: null }),
  );

  protected readonly form = new FormGroup({
    title: new FormControl(this.appointment?.title ?? this.data.title ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    day: new FormControl(
      this.appointment ? isoDay(new Date(this.appointment.startsAt)) : (this.data.day ?? today()),
      { nonNullable: true, validators: Validators.required },
    ),
    allDay: new FormControl(this.appointment?.allDay ?? false, { nonNullable: true }),
    from: new FormControl(this.appointment ? timeOf(this.appointment.startsAt) : '10:00', {
      nonNullable: true,
    }),
    to: new FormControl(this.appointment ? timeOf(this.appointment.endsAt) : '11:00', {
      nonNullable: true,
    }),
    place: new FormControl(this.appointment?.place ?? this.data.place ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(300),
    }),
    userIds: new FormControl<number[]>(
      (this.appointment?.participants ?? []).filter((p) => p.userId).map((p) => p.userId!),
      { nonNullable: true },
    ),
    invite: new FormControl(!this.appointment, { nonNullable: true }),
    note: new FormControl(this.appointment?.note ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
  });
  protected readonly allDay = toSignal(this.form.controls.allDay.valueChanges, {
    initialValue: this.form.controls.allDay.value,
  });
  private readonly values = toSignal(this.form.valueChanges, {
    initialValue: this.form.getRawValue(),
  });
  /** The appointments of the chosen day, to hint at overlaps (requirement 216). */
  private readonly sameDay = resource({
    params: () => this.values().day || undefined,
    loader: ({ params: day }) => this.api.invoke(getCalendar, { from: day, to: day, mine: false }),
  });
  /** Planned appointments of the day that overlap and share a participant; saving stays possible. */
  protected readonly overlaps = computed(() => {
    const v = { ...this.form.getRawValue(), ...this.values() };
    const calendar = this.sameDay.hasValue() ? this.sameDay.value() : undefined;
    if (!calendar || !v.day) {
      return [];
    }
    const startsAt = instantOf(v.day, v.allDay ? '00:00' : v.from);
    const endsAt = instantOf(v.day, v.allDay ? '23:59' : v.to);
    if (endsAt < startsAt) {
      return [];
    }
    return overlapping(calendar.appointments, {
      id: this.appointment?.id,
      startsAt,
      endsAt,
      allDay: v.allDay,
      userIds: v.userIds,
      contactIds: this.contacts().map((c) => c.id),
    });
  });
  protected readonly users = resource({
    loader: async () => (await this.api.invoke(listUsers)).filter((u) => u.active),
  });

  protected message(field: keyof typeof this.form.controls) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected addContact(contact: ContactOption): void {
    if (!this.contacts().some((c) => c.id === contact.id)) {
      this.contacts.update((list) => [...list, contact]);
    }
    this.contactSearch.setValue(null);
  }

  protected removeContact(contact: ContactOption): void {
    this.contacts.update((list) => list.filter((c) => c.id !== contact.id));
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const startsAt = instantOf(v.day, v.allDay ? '00:00' : v.from);
    const endsAt = instantOf(v.day, v.allDay ? '23:59' : v.to);
    this.timeError.set(endsAt < startsAt);
    if (endsAt < startsAt) {
      return;
    }
    const links = this.appointment
      ? {
          propertyId: this.appointment.propertyId,
          unitId: this.appointment.unitId,
          leaseId: this.appointment.leaseId,
          ticketId: this.appointment.ticketId,
          inspectionId: this.appointment.inspectionId,
          handoverProtocolId: this.appointment.handoverProtocolId,
          portalRequestId: this.appointment.portalRequestId,
        }
      : (this.data.links ?? {});
    const body: AppointmentRequest = {
      title: v.title.trim(),
      startsAt,
      endsAt,
      allDay: v.allDay,
      ...(v.place.trim() ? { place: v.place.trim() } : {}),
      ...(v.note.trim() ? { note: v.note.trim() } : {}),
      ...Object.fromEntries(Object.entries(links).filter(([, value]) => value != null)),
      userIds: v.userIds,
      contactIds: this.contacts().map((c) => c.id),
      invite: v.invite,
    };
    this.saving.set(true);
    try {
      const saved = this.appointment
        ? await this.api.invoke(updateAppointment, {
            id: this.appointment.id,
            body: { ...body, version: this.appointment.version },
          })
        : await this.api.invoke(createAppointment, { body });
      this.feedback.saved();
      if (v.invite && saved.notInvited.length > 0) {
        // Requirement 216: contacts without email were not invited – the user tells them.
        this.notify.error(
          this.transloco.translate('appointments.notInvited', {
            names: saved.notInvited.join(', '),
          }),
        );
      }
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }

  /**
   * A circular about the appointment (requirement 178, decision 493): "Meter reading date" for readings, else the
   * general template, prefilled with day, times and place.
   */
  protected informTenants(): void {
    const a = this.appointment;
    if (!a?.propertyId) {
      return;
    }
    this.dialogRef.close();
    void openCircular(this.dialog, {
      propertyId: a.propertyId,
      appointmentId: a.id,
      templateCode: /ablesung|reading/i.test(a.title) ? 'CIRCULAR_READING' : 'CIRCULAR_GENERAL',
      eventDate: isoDay(new Date(a.startsAt)),
      fromTime: a.allDay ? undefined : timeOf(a.startsAt),
      toTime: a.allDay ? undefined : timeOf(a.endsAt),
      place: a.place,
    });
  }

  protected async cancelAppointment(): Promise<void> {
    if (!this.appointment) {
      return;
    }
    try {
      const cancelled = await this.api.invoke(cancelAppointment, {
        id: this.appointment.id,
        body: { version: this.appointment.version },
      });
      this.feedback.saved();
      this.dialogRef.close(cancelled);
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.dialogRef.close());
    }
  }
}
