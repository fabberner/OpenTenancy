import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { startWith } from 'rxjs';

import { Api, listPortalConfirmationPersons, listPortalOccupants } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { notBlank, personName } from '../../core/forms/validation-messages';
import { RequestType } from '../requests/requests';
import { today } from '../tasks/tasks';
import { Notice } from '../../core/layout/notice';

export const RELATIONSHIPS = ['SPOUSE', 'PARTNER', 'CHILD', 'RELATIVE', 'OTHER'] as const;

/**
 * The type-specific part of a new request (requirement 061): contact data, co-resident, sublease permission and
 * landlord confirmation. {@link payload} returns the data, or null after marking the invalid fields.
 */
@Component({
  selector: 'ot-portal-request-form',
  imports: [
    Notice,
    DATE_PICKER,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal.requestForm'">
      @switch (type()) {
        @case ('CONTACT_CHANGE') {
          <div class="parts" [formGroup]="contact">
            <mat-checkbox formControlName="changeName" data-testid="request-change-name">{{
              t('changeName')
            }}</mat-checkbox>
            @if (contact.controls.changeName.value) {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('firstName') }}</mat-label>
                  <input matInput formControlName="firstName" data-testid="request-first-name" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('lastName') }}</mat-label>
                  <input matInput formControlName="lastName" data-testid="request-last-name" />
                </mat-form-field>
              </div>
            }
            <mat-checkbox formControlName="changeAddress" data-testid="request-change-address">{{
              t(owner() ? 'changeAddress' : 'forwardingAddress')
            }}</mat-checkbox>
            @if (contact.controls.changeAddress.value) {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('street') }}</mat-label>
                  <input matInput formControlName="street" data-testid="request-street" />
                </mat-form-field>
                <mat-form-field class="short">
                  <mat-label>{{ t('houseNumber') }}</mat-label>
                  <input
                    matInput
                    formControlName="houseNumber"
                    data-testid="request-house-number"
                  />
                </mat-form-field>
                <mat-form-field class="short">
                  <mat-label>{{ t('zipCode') }}</mat-label>
                  <input matInput formControlName="zipCode" data-testid="request-zip-code" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('city') }}</mat-label>
                  <input matInput formControlName="city" data-testid="request-city" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('validFrom') }}</mat-label>
                  <input matInput [matDatepicker]="pickerAddress" formControlName="validFrom" />
                  <mat-datepicker-toggle matIconSuffix [for]="pickerAddress" />
                  <mat-datepicker #pickerAddress />
                </mat-form-field>
              </div>
            }
            <mat-checkbox formControlName="changeBank" data-testid="request-change-bank">{{
              t('changeBank')
            }}</mat-checkbox>
            @if (contact.controls.changeBank.value) {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('iban') }}</mat-label>
                  <input matInput formControlName="iban" data-testid="request-iban" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('accountHolder') }}</mat-label>
                  <input matInput formControlName="accountHolder" />
                </mat-form-field>
              </div>
            }
            <p class="hint">{{ t('contactHint') }}</p>
          </div>
        }
        @case ('CO_RESIDENT') {
          <div class="parts" [formGroup]="coResident">
            <mat-radio-group formControlName="event" class="row" data-testid="request-co-event">
              <mat-radio-button value="MOVE_IN" data-testid="request-co-move-in">{{
                t('moveIn')
              }}</mat-radio-button>
              <mat-radio-button value="MOVE_OUT" data-testid="request-co-move-out">{{
                t('moveOut')
              }}</mat-radio-button>
            </mat-radio-group>
            @if (coResident.controls.event.value === 'MOVE_IN') {
              <div class="row">
                <mat-form-field>
                  <mat-label>{{ t('firstName') }}</mat-label>
                  <input matInput formControlName="firstName" data-testid="request-co-first-name" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('lastName') }}</mat-label>
                  <input matInput formControlName="lastName" data-testid="request-co-last-name" />
                </mat-form-field>
                <mat-form-field>
                  <mat-label>{{ t('relationship') }}</mat-label>
                  <mat-select formControlName="relationship" data-testid="request-co-relationship">
                    @for (r of relationships; track r) {
                      <mat-option [value]="r">{{ t('relationships.' + r) }}</mat-option>
                    }
                  </mat-select>
                </mat-form-field>
              </div>
              @if (needsPermission()) {
                <p class="hint" data-testid="request-co-permission-hint">
                  {{ t('permissionHint') }}
                </p>
              }
            } @else {
              <mat-form-field>
                <mat-label>{{ t('person') }}</mat-label>
                <mat-select formControlName="occupantId" data-testid="request-co-occupant">
                  @for (o of occupants.hasValue() ? occupants.value() : []; track o.id) {
                    <mat-option [value]="o.id">{{ o.firstName }} {{ o.lastName }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
            <mat-form-field>
              <mat-label>{{ t('date') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerCo"
                formControlName="date"
                data-testid="request-co-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerCo" />
              <mat-datepicker #pickerCo />
            </mat-form-field>
          </div>
        }
        @case ('SUBLEASE') {
          <div class="parts" [formGroup]="sublease">
            <mat-radio-group
              formControlName="scope"
              class="row"
              data-testid="request-sublease-scope"
            >
              <mat-radio-button value="PART">{{ t('scopePart') }}</mat-radio-button>
              <mat-radio-button value="WHOLE">{{ t('scopeWhole') }}</mat-radio-button>
            </mat-radio-group>
            <mat-form-field>
              <mat-label>{{ t('subtenants') }}</mat-label>
              <input matInput formControlName="persons" data-testid="request-sublease-persons" />
            </mat-form-field>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('from') }}</mat-label>
                <input
                  matInput
                  [matDatepicker]="pickerFrom"
                  formControlName="from"
                  data-testid="request-sublease-from"
                />
                <mat-datepicker-toggle matIconSuffix [for]="pickerFrom" />
                <mat-datepicker #pickerFrom />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('to') }}</mat-label>
                <input matInput [matDatepicker]="pickerTo" formControlName="to" />
                <mat-datepicker-toggle matIconSuffix [for]="pickerTo" />
                <mat-datepicker #pickerTo />
              </mat-form-field>
            </div>
            <mat-form-field>
              <mat-label>{{ t('reason') }}</mat-label>
              <textarea
                matInput
                rows="3"
                formControlName="reason"
                data-testid="request-sublease-reason"
              ></textarea>
              <mat-hint>{{ t('reasonHint') }}</mat-hint>
            </mat-form-field>
            <mat-checkbox formControlName="furnished">{{ t('furnished') }}</mat-checkbox>
          </div>
        }
        @case ('LANDLORD_CONFIRMATION') {
          <div class="parts" [formGroup]="confirmation">
            <mat-radio-group
              formControlName="event"
              class="row"
              data-testid="request-confirmation-event"
            >
              <mat-radio-button value="MOVE_IN">{{ t('moveIn') }}</mat-radio-button>
              <mat-radio-button value="MOVE_OUT">{{ t('moveOut') }}</mat-radio-button>
            </mat-radio-group>
            <mat-form-field>
              <mat-label>{{ t('date') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerConfirmation"
                formControlName="date"
                data-testid="request-confirmation-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerConfirmation" />
              <mat-datepicker #pickerConfirmation />
            </mat-form-field>
            <p>{{ t('persons') }}</p>
            @for (p of persons.hasValue() ? persons.value() : []; track p) {
              <mat-checkbox
                [checked]="chosen().includes(p)"
                (change)="toggle(p, $event.checked)"
                [attr.data-testid]="'request-confirmation-person-' + $index"
                >{{ p }}</mat-checkbox
              >
            }
            <p class="hint">{{ t('personsHint') }}</p>
          </div>
        }
      }
      @if (invalid()) {
        <ot-notice tone="error" role="alert" data-testid="request-form-invalid">{{
          t('invalid')
        }}</ot-notice>
      }
    </ng-container>
  `,
  styles: `
    .parts {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      margin-bottom: var(--ot-space-2);
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .short {
      width: 8rem;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class PortalRequestForm {
  private readonly api = inject(Api);

  readonly type = input.required<RequestType>();
  readonly leaseId = input<number | undefined>(undefined);
  /** Owners give a new postal address; tenants a forwarding address (decision 173). */
  readonly owner = input(false);

  protected readonly relationships = RELATIONSHIPS;
  protected readonly invalid = signal(false);
  protected readonly chosen = signal<string[]>([]);

  protected readonly contact = new FormGroup({
    changeName: new FormControl(false, { nonNullable: true }),
    firstName: new FormControl('', { nonNullable: true, validators: personName }),
    lastName: new FormControl('', { nonNullable: true, validators: personName }),
    changeAddress: new FormControl(false, { nonNullable: true }),
    street: new FormControl('', { nonNullable: true }),
    houseNumber: new FormControl('', { nonNullable: true }),
    zipCode: new FormControl('', { nonNullable: true }),
    city: new FormControl('', { nonNullable: true }),
    validFrom: new FormControl('', { nonNullable: true }),
    changeBank: new FormControl(false, { nonNullable: true }),
    iban: new FormControl('', { nonNullable: true }),
    accountHolder: new FormControl('', { nonNullable: true }),
  });
  protected readonly coResident = new FormGroup({
    event: new FormControl<'MOVE_IN' | 'MOVE_OUT'>('MOVE_IN', { nonNullable: true }),
    firstName: new FormControl('', { nonNullable: true, validators: personName }),
    lastName: new FormControl('', { nonNullable: true, validators: personName }),
    relationship: new FormControl<string | null>(null),
    occupantId: new FormControl<number | null>(null),
    date: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
  });
  protected readonly sublease = new FormGroup({
    scope: new FormControl<'PART' | 'WHOLE'>('PART', { nonNullable: true }),
    persons: new FormControl('', { nonNullable: true, validators: notBlank }),
    from: new FormControl('', { nonNullable: true, validators: Validators.required }),
    to: new FormControl('', { nonNullable: true }),
    reason: new FormControl('', { nonNullable: true, validators: notBlank }),
    furnished: new FormControl(false, { nonNullable: true }),
  });
  protected readonly confirmation = new FormGroup({
    event: new FormControl<'MOVE_IN' | 'MOVE_OUT'>('MOVE_IN', { nonNullable: true }),
    date: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
  });

  private readonly relationship = toSignal(
    this.coResident.controls.relationship.valueChanges.pipe(startWith(null)),
  );
  protected readonly needsPermission = computed(() =>
    ['PARTNER', 'RELATIVE', 'OTHER'].includes(this.relationship() ?? ''),
  );
  private readonly confirmationDate = toSignal(
    this.confirmation.controls.date.valueChanges.pipe(startWith(today())),
  );

  protected readonly occupants = resource({
    params: () => {
      const leaseId = this.leaseId();
      return this.type() === 'CO_RESIDENT' && leaseId ? { leaseId } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listPortalOccupants, params),
  });
  protected readonly persons = resource({
    params: () => {
      const leaseId = this.leaseId();
      const date = this.confirmationDate();
      return this.type() === 'LANDLORD_CONFIRMATION' && leaseId && date
        ? { leaseId, date }
        : undefined;
    },
    loader: ({ params }) => this.api.invoke(listPortalConfirmationPersons, params),
  });

  protected toggle(person: string, checked: boolean): void {
    this.chosen.update((list) => (checked ? [...list, person] : list.filter((p) => p !== person)));
  }

  /** The data of the request, or null if something is missing. */
  payload(): Record<string, unknown> | null {
    const data = this.collect();
    this.invalid.set(data === null);
    return data;
  }

  private collect(): Record<string, unknown> | null {
    switch (this.type()) {
      case 'CONTACT_CHANGE':
        return this.contactData();
      case 'CO_RESIDENT':
        return this.coResidentData();
      case 'SUBLEASE': {
        this.sublease.markAllAsTouched();
        if (this.sublease.invalid) {
          return null;
        }
        const v = this.sublease.getRawValue();
        return {
          scope: v.scope,
          persons: v.persons.trim(),
          from: v.from,
          ...(v.to ? { to: v.to } : {}),
          reason: v.reason.trim(),
          furnished: v.furnished,
        };
      }
      case 'LANDLORD_CONFIRMATION': {
        const v = this.confirmation.getRawValue();
        return this.chosen().length === 0 || !v.date
          ? null
          : { event: v.event, date: v.date, persons: this.chosen() };
      }
      default:
        return null;
    }
  }

  private contactData(): Record<string, unknown> | null {
    const v = this.contact.getRawValue();
    const data: Record<string, unknown> = {};
    if (v.changeName) {
      if (
        this.contact.controls.firstName.invalid ||
        this.contact.controls.lastName.invalid ||
        !v.lastName.trim()
      ) {
        return null;
      }
      data['name'] = { firstName: v.firstName.trim() || null, lastName: v.lastName.trim() };
    }
    if (v.changeAddress) {
      if (!v.street.trim() || !v.houseNumber.trim() || !v.zipCode.trim() || !v.city.trim()) {
        return null;
      }
      data['address'] = {
        type: this.owner() ? 'CURRENT' : 'FORWARDING',
        street: v.street.trim(),
        houseNumber: v.houseNumber.trim(),
        zipCode: v.zipCode.trim(),
        city: v.city.trim(),
        ...(v.validFrom ? { validFrom: v.validFrom } : {}),
      };
    }
    if (v.changeBank) {
      if (!v.iban.trim()) {
        return null;
      }
      data['bankAccount'] = {
        iban: v.iban.trim(),
        ...(v.accountHolder.trim() ? { accountHolder: v.accountHolder.trim() } : {}),
      };
    }
    return Object.keys(data).length === 0 ? null : data;
  }

  private coResidentData(): Record<string, unknown> | null {
    const v = this.coResident.getRawValue();
    if (!v.date) {
      return null;
    }
    if (v.event === 'MOVE_OUT') {
      return v.occupantId === null
        ? null
        : { event: v.event, occupantId: v.occupantId, date: v.date };
    }
    this.coResident.markAllAsTouched();
    if (
      !v.firstName.trim() ||
      !v.lastName.trim() ||
      !v.relationship ||
      this.coResident.controls.firstName.invalid ||
      this.coResident.controls.lastName.invalid
    ) {
      return null;
    }
    return {
      event: v.event,
      firstName: v.firstName.trim(),
      lastName: v.lastName.trim(),
      relationship: v.relationship,
      date: v.date,
    };
  }
}
