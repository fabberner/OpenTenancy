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
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { createInspection } from '../../api/fn/inspections/create-inspection';
import { getInspectionCatalogue } from '../../api/fn/inspections/get-inspection-catalogue';
import { updateInspection } from '../../api/fn/inspections/update-inspection';
import { getProperty } from '../../api/fn/properties/get-property';
import { listProperties } from '../../api/fn/properties/list-properties';
import { listServiceContracts } from '../../api/fn/service-contracts/list-service-contracts';
import { listComponents } from '../../api/fn/tasks/list-components';
import { listUnits } from '../../api/fn/units/list-units';
import { listUsers } from '../../api/fn/users/list-users';
import type { CatalogueEntryResponse } from '../../api/models/catalogue-entry-response';
import type { InspectionRequest } from '../../api/models/inspection-request';
import type { InspectionResponse } from '../../api/models/inspection-response';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface InspectionDialogData {
  readonly propertyId?: number;
  /** New inspection of this component. */
  readonly componentId?: number;
  readonly inspection?: InspectionResponse;
}

type Responsible = 'NONE' | 'USER' | 'PROVIDER' | 'CONTRACT';

/** Plans or changes an inspection, optionally from the catalogue (requirement 175, decisions 467–468). */
@Component({
  selector: 'ot-inspection-dialog',
  imports: [
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ data.inspection ? t('inspections.edit') : t('inspections.create') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          @if (!data.inspection) {
            <mat-form-field class="wide">
              <mat-label>{{ t('inspections.fromCatalogue') }}</mat-label>
              <mat-select
                [value]="catalogueKey()"
                (valueChange)="pick($event)"
                data-testid="inspection-catalogue"
              >
                <mat-option value="">{{ t('inspections.ownInspection') }}</mat-option>
                @for (e of catalogue.value() ?? []; track e.key) {
                  <mat-option [value]="e.key" [attr.data-testid]="'inspection-catalogue-' + e.key">
                    {{ t('inspections.catalogue.' + e.key) }}
                  </mat-option>
                }
              </mat-select>
              <mat-hint>{{ t('inspections.catalogueHint') }}</mat-hint>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.property') }}</mat-label>
            <mat-select formControlName="propertyId" data-testid="inspection-property">
              @for (p of properties.value() ?? []; track p.id) {
                <mat-option [value]="p.id">{{ p.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.place') }}</mat-label>
            <mat-select formControlName="place" data-testid="inspection-place">
              <mat-option value="">{{ t('inspections.wholeProperty') }}</mat-option>
              @for (p of places.value()?.places ?? []; track p.value) {
                <mat-option [value]="p.value">{{ p.label }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('inspections.placeHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('inspections.fields.name') }}</mat-label>
            <input matInput formControlName="name" data-testid="inspection-name" />
            @if (message('name'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.interval') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              max="240"
              formControlName="intervalMonths"
              data-testid="inspection-interval"
            />
            <span matTextSuffix>{{ t('inspections.months') }}</span>
            @if (message('intervalMonths'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.leadDays') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              max="365"
              formControlName="leadDays"
              data-testid="inspection-lead"
            />
            <span matTextSuffix>{{ t('inspections.days') }}</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.legalBasis') }}</mat-label>
            <input matInput formControlName="legalBasis" data-testid="inspection-legal-basis" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.lastDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerLast"
              formControlName="lastDate"
              data-testid="inspection-last"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerLast" />
            <mat-datepicker #pickerLast />
            <mat-hint>{{ t('inspections.lastDateHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('inspections.fields.responsible') }}</mat-label>
            <mat-select formControlName="responsible" data-testid="inspection-responsible">
              @for (r of responsibles; track r) {
                <mat-option [value]="r">{{ t('inspections.responsibles.' + r) }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          @switch (responsible()) {
            @case ('USER') {
              <mat-form-field>
                <mat-label>{{ t('inspections.responsibles.USER') }}</mat-label>
                <mat-select formControlName="userId" data-testid="inspection-user">
                  @for (u of users.value() ?? []; track u.id) {
                    <mat-option [value]="u.id">{{ u.displayName ?? '#' + u.id }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
            @case ('PROVIDER') {
              <mat-form-field>
                <mat-label>{{ t('inspections.responsibles.PROVIDER') }}</mat-label>
                <input
                  matInput
                  formControlName="provider"
                  [matAutocomplete]="providers"
                  data-testid="inspection-provider"
                />
                <mat-autocomplete #providers="matAutocomplete" [displayWith]="contactName">
                  @for (c of providerSuggestions(); track c.id) {
                    <mat-option [value]="c">{{ c.displayName }}</mat-option>
                  }
                </mat-autocomplete>
                @if (message('provider'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
            }
            @case ('CONTRACT') {
              <mat-form-field>
                <mat-label>{{ t('inspections.responsibles.CONTRACT') }}</mat-label>
                <mat-select formControlName="contractId" data-testid="inspection-contract">
                  @for (c of contracts.value() ?? []; track c.id) {
                    <mat-option [value]="c.id">{{ c.subject }} ({{ c.contactName }})</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            }
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('inspections.fields.notes') }}</mat-label>
            <textarea matInput rows="2" formControlName="notes"></textarea>
          </mat-form-field>
          <p class="hint wide" data-testid="inspection-legal-hint">
            {{ t('inspections.legalHint') }}
          </p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="inspection-save"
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
      grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
      column-gap: var(--ot-space-4);
      align-items: start;
    }
    .wide {
      grid-column: 1 / -1;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      margin: 0;
    }
  `,
})
export class InspectionDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  private readonly dialogRef =
    inject<MatDialogRef<InspectionDialog, InspectionResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<InspectionDialogData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);
  protected readonly contactName = contactName;
  protected readonly responsibles: readonly Responsible[] = [
    'NONE',
    'USER',
    'PROVIDER',
    'CONTRACT',
  ];
  protected readonly catalogueKey = signal(this.data.inspection?.kind ?? '');
  private readonly inspection = this.data.inspection;

  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(
      {
        value: this.inspection?.propertyId ?? this.data.propertyId ?? null,
        disabled: !!this.inspection,
      },
      Validators.required,
    ),
    place: new FormControl(this.initialPlace(), { nonNullable: true }),
    name: new FormControl(this.inspection?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    intervalMonths: new FormControl<number | null>(this.inspection?.intervalMonths ?? 12, [
      Validators.required,
      Validators.min(1),
      Validators.max(240),
    ]),
    leadDays: new FormControl<number | null>(this.inspection?.leadDays ?? 30, [
      Validators.min(0),
      Validators.max(365),
    ]),
    legalBasis: new FormControl(this.inspection?.legalBasis ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    lastDate: new FormControl(this.inspection?.lastDate ?? '', { nonNullable: true }),
    responsible: new FormControl<Responsible>(this.initialResponsible(), { nonNullable: true }),
    userId: new FormControl<number | null>(this.inspection?.responsibleUserId ?? null),
    provider: new FormControl<ContactOption | string | null>(
      this.inspection?.responsibleContactId
        ? {
            id: this.inspection.responsibleContactId,
            displayName: this.inspection.responsibleName ?? '',
          }
        : null,
      selectedContact,
    ),
    contractId: new FormControl<number | null>(this.inspection?.serviceContractId ?? null),
    notes: new FormControl(this.inspection?.notes ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
  });

  protected readonly responsible = toSignal(this.form.controls.responsible.valueChanges, {
    initialValue: this.form.controls.responsible.value,
  });
  private readonly propertyIdValue = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });
  protected readonly providerSuggestions = contactSuggestions(
    toSignal(this.form.controls.provider.valueChanges, {
      initialValue: this.form.controls.provider.value,
    }),
    ['SERVICE_PROVIDER'],
  );
  protected readonly catalogue = resource({
    loader: () => this.api.invoke(getInspectionCatalogue),
  });
  protected readonly properties = resource({
    loader: async () => (await this.api.invoke(listProperties, { size: 100, sort: 'name' })).items,
  });
  protected readonly users = resource({
    loader: async () => (await this.api.invoke(listUsers)).filter((u) => u.active),
  });
  private readonly currentPropertyId = computed(
    () => this.inspection?.propertyId ?? this.propertyIdValue() ?? undefined,
  );
  protected readonly contracts = resource({
    params: () => {
      const id = this.currentPropertyId();
      return id ? { propertyId: id } : undefined;
    },
    loader: async ({ params }) =>
      (await this.api.invoke(listServiceContracts, { propertyId: params.propertyId, size: 100 }))
        .items,
  });
  /** Buildings, units and components of the property: `b<id>`, `u<id>`, `c<id>`. */
  protected readonly places = resource({
    params: () => {
      const id = this.currentPropertyId();
      return id ? { id } : undefined;
    },
    loader: async ({ params }) => {
      const [property, units, components] = await Promise.all([
        this.api.invoke(getProperty, { id: params.id }),
        this.api.invoke(listUnits, { propertyId: params.id }),
        this.api.invoke(listComponents, { propertyId: params.id }),
      ]);
      return {
        places: [
          ...property.buildings.map((b) => ({ value: `b${b.id}`, label: b.name })),
          ...units.map((u) => ({ value: `u${u.id}`, label: u.name })),
          ...components.map((c) => ({ value: `c${c.id}`, label: `${c.name} (${c.place})` })),
        ],
        components,
      };
    },
  });

  constructor() {
    this.form.controls.propertyId.valueChanges.subscribe(() => {
      this.form.controls.place.setValue('');
      this.form.controls.contractId.setValue(null);
    });
  }

  /** Takes over a catalogue entry: name, interval, legal basis. */
  protected pick(key: string): void {
    this.catalogueKey.set(key);
    const entry = (this.catalogue.value() ?? []).find((e) => e.key === key);
    if (!entry) {
      return;
    }
    this.apply(entry);
  }

  private apply(entry: CatalogueEntryResponse): void {
    this.form.patchValue({
      name: this.transloco.translate('inspections.catalogue.' + entry.key),
      intervalMonths: entry.intervalMonths,
      legalBasis: entry.legalBasis ?? '',
    });
  }

  protected message(field: keyof typeof this.form.controls) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const place = v.place;
    const placeId = place ? Number(place.slice(1)) : null;
    const provider = v.provider && typeof v.provider === 'object' ? v.provider.id : null;
    const body: InspectionRequest = {
      propertyId: v.propertyId!,
      ...(place.startsWith('b') ? { buildingId: placeId! } : {}),
      ...(place.startsWith('u') ? { unitId: placeId! } : {}),
      ...(place.startsWith('c') ? { componentId: placeId! } : {}),
      ...(this.catalogueKey() ? { kind: this.catalogueKey() } : {}),
      name: v.name.trim(),
      intervalMonths: v.intervalMonths!,
      leadDays: v.leadDays ?? 30,
      ...(v.legalBasis.trim() ? { legalBasis: v.legalBasis.trim() } : {}),
      ...(v.lastDate ? { lastDate: v.lastDate } : {}),
      ...(v.responsible === 'USER' && v.userId ? { responsibleUserId: v.userId } : {}),
      ...(v.responsible === 'PROVIDER' && provider ? { responsibleContactId: provider } : {}),
      ...(v.responsible === 'CONTRACT' && v.contractId ? { serviceContractId: v.contractId } : {}),
      ...(v.notes.trim() ? { notes: v.notes.trim() } : {}),
    };
    this.saving.set(true);
    try {
      const saved = this.inspection
        ? await this.api.invoke(updateInspection, {
            id: this.inspection.id,
            body: { ...body, version: this.inspection.version },
          })
        : await this.api.invoke(createInspection, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }

  private initialPlace(): string {
    const i = this.data.inspection;
    if (i?.componentId) {
      return `c${i.componentId}`;
    }
    if (this.data.componentId) {
      return `c${this.data.componentId}`;
    }
    if (i?.unitId) {
      return `u${i.unitId}`;
    }
    return i?.buildingId ? `b${i.buildingId}` : '';
  }

  private initialResponsible(): Responsible {
    const i = this.data.inspection;
    if (i?.responsibleUserId) {
      return 'USER';
    }
    if (i?.responsibleContactId) {
      return 'PROVIDER';
    }
    return i?.serviceContractId ? 'CONTRACT' : 'NONE';
  }
}
