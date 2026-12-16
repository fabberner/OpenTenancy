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
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listCostTypes } from '../../api/fn/cost-types/list-cost-types';
import { getProperty } from '../../api/fn/properties/get-property';
import { listProperties } from '../../api/fn/properties/list-properties';
import { createServiceContract } from '../../api/fn/service-contracts/create-service-contract';
import { updateServiceContract } from '../../api/fn/service-contracts/update-service-contract';
import { listUnits } from '../../api/fn/units/list-units';
import type { ServiceContractRequest } from '../../api/models/service-contract-request';
import type { ServiceContractResponse } from '../../api/models/service-contract-response';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { today } from '../tasks/tasks';
import { AMOUNT_PERIODS, AmountPeriod, NOTICE_TOS, NOTICE_UNITS } from './service-contracts';
import { Notice } from '../../core/layout/notice';

export interface ServiceContractDialogData {
  /** New contract for this property. */
  readonly propertyId?: number;
  /** Contract to change. */
  readonly contract?: ServiceContractResponse;
}

/** Records or changes a service contract (requirement 174, decision 474). */
@Component({
  selector: 'ot-service-contract-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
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
        {{ data.contract ? t('serviceContracts.edit') : t('serviceContracts.create') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="fields">
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.property') }}</mat-label>
            <mat-select formControlName="propertyId" data-testid="contract-property">
              @for (p of properties.value() ?? []; track p.id) {
                <mat-option [value]="p.id">{{ p.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.provider') }}</mat-label>
            <input
              matInput
              formControlName="provider"
              [matAutocomplete]="providers"
              data-testid="contract-provider"
            />
            <mat-autocomplete #providers="matAutocomplete" [displayWith]="contactName">
              @for (c of providerSuggestions(); track c.id) {
                <mat-option [value]="c">
                  {{ c.displayName }}
                  @if (c.trades?.length) {
                    <span class="hint">· {{ c.trades!.join(', ') }}</span>
                  }
                </mat-option>
              }
            </mat-autocomplete>
            <mat-hint>{{ t('serviceContracts.providerHint') }}</mat-hint>
            @if (message('provider'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('serviceContracts.fields.subject') }}</mat-label>
            <input matInput formControlName="subject" data-testid="contract-subject" />
            @if (message('subject'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.trade') }}</mat-label>
            <mat-select formControlName="trade" data-testid="contract-trade">
              <mat-option value="">{{ t('contacts.noTrade') }}</mat-option>
              @for (trade of trades(); track trade) {
                <mat-option [value]="trade">{{ trade }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.contractNumber') }}</mat-label>
            <input matInput formControlName="contractNumber" data-testid="contract-number" />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.scope') }}</mat-label>
            <mat-select formControlName="scope" multiple data-testid="contract-scope">
              @for (p of places.value() ?? []; track p.value) {
                <mat-option [value]="p.value">{{ p.label }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('serviceContracts.scopeHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.costType') }}</mat-label>
            <mat-select formControlName="costTypeId" data-testid="contract-cost-type">
              <mat-option [value]="null">{{ t('serviceContracts.noCostType') }}</mat-option>
              @for (c of costTypes(); track c.id) {
                <mat-option [value]="c.id">{{ c.name }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('serviceContracts.costTypeHint') }}</mat-hint>
          </mat-form-field>
          <mat-checkbox formControlName="apportionable" data-testid="contract-apportionable">
            {{ t('serviceContracts.fields.apportionable') }}
          </mat-checkbox>

          <h3 class="wide">{{ t('serviceContracts.termTitle') }}</h3>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.startDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerStart"
              formControlName="startDate"
              data-testid="contract-start"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerStart" />
            <mat-datepicker #pickerStart />
            @if (message('startDate'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.endDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="pickerEnd"
              formControlName="endDate"
              data-testid="contract-end"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerEnd" />
            <mat-datepicker #pickerEnd />
            <mat-hint>{{ t('serviceContracts.endDateHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.minimumTermMonths') }}</mat-label>
            <input
              matInput
              type="number"
              min="1"
              formControlName="minimumTermMonths"
              data-testid="contract-minimum-term"
            />
            <span matTextSuffix>{{ t('serviceContracts.months') }}</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('serviceContracts.fields.renewalMonths') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              formControlName="renewalMonths"
              data-testid="contract-renewal"
            />
            <span matTextSuffix>{{ t('serviceContracts.months') }}</span>
            <mat-hint>{{ t('serviceContracts.renewalHint') }}</mat-hint>
            @if (message('renewalMonths'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <ot-notice tone="info">
            <mat-form-field>
              <mat-label>{{ t('serviceContracts.fields.noticeAmount') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                formControlName="noticeAmount"
                data-testid="contract-notice-amount"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('serviceContracts.fields.noticeUnit') }}</mat-label>
              <mat-select formControlName="noticeUnit" data-testid="contract-notice-unit">
                @for (u of noticeUnits; track u) {
                  <mat-option [value]="u">{{ t('serviceContracts.noticeUnits.' + u) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('serviceContracts.fields.noticeTo') }}</mat-label>
              <mat-select formControlName="noticeTo" data-testid="contract-notice-to">
                @for (n of noticeTos; track n) {
                  <mat-option [value]="n">{{ t('serviceContracts.noticeTos.' + n) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </ot-notice>

          @if (!data.contract) {
            <h3 class="wide">{{ t('serviceContracts.amountTitle') }}</h3>
            <mat-form-field>
              <mat-label>{{ t('serviceContracts.fields.amount') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.01"
                formControlName="amount"
                data-testid="contract-amount"
              />
              <span matTextSuffix>€</span>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('serviceContracts.fields.period') }}</mat-label>
              <mat-select formControlName="amountPeriod" data-testid="contract-amount-period">
                @for (p of periods; track p) {
                  <mat-option [value]="p">{{ t('serviceContracts.periods.' + p) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-form-field class="wide">
            <mat-label>{{ t('serviceContracts.fields.notes') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="notes"
              data-testid="contract-notes"
            ></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            [disabled]="saving()"
            data-testid="contract-save"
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
      grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
      column-gap: var(--ot-space-4);
      align-items: start;
    }
    .wide {
      grid-column: 1 / -1;
    }
    h3 {
      margin: var(--ot-space-2) 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font-size: 0.875em;
    }
  `,
})
export class ServiceContractDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly lists = inject(SelectionLists);
  private readonly dialogRef =
    inject<MatDialogRef<ServiceContractDialog, ServiceContractResponse | undefined>>(MatDialogRef);
  protected readonly data = inject<ServiceContractDialogData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly contactName = contactName;
  protected readonly noticeUnits = NOTICE_UNITS;
  protected readonly noticeTos = NOTICE_TOS;
  protected readonly periods = AMOUNT_PERIODS;

  private readonly contract = this.data.contract;

  protected readonly form = new FormGroup({
    propertyId: new FormControl<number | null>(
      {
        value: this.contract?.propertyId ?? this.data.propertyId ?? null,
        disabled: !!this.contract,
      },
      Validators.required,
    ),
    provider: new FormControl<ContactOption | string | null>(
      this.contract
        ? { id: this.contract.contactId, displayName: this.contract.contactName }
        : null,
      [Validators.required, selectedContact],
    ),
    subject: new FormControl(this.contract?.subject ?? '', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(200)],
    }),
    trade: new FormControl(this.contract?.trade ?? '', { nonNullable: true }),
    contractNumber: new FormControl(this.contract?.contractNumber ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(100),
    }),
    // Scope values: `b<id>` for a building, `u<id>` for a unit.
    scope: new FormControl<string[]>(
      (this.contract?.scope ?? []).map((s) => (s.unitId ? `u${s.unitId}` : `b${s.buildingId}`)),
      { nonNullable: true },
    ),
    costTypeId: new FormControl<number | null>(this.contract?.costTypeId ?? null),
    apportionable: new FormControl(this.contract?.apportionable ?? true, { nonNullable: true }),
    startDate: new FormControl(this.contract?.startDate ?? today(), {
      nonNullable: true,
      validators: Validators.required,
    }),
    endDate: new FormControl(this.contract?.endDate ?? '', { nonNullable: true }),
    minimumTermMonths: new FormControl<number | null>(this.contract?.minimumTermMonths ?? null, [
      Validators.min(1),
      Validators.max(600),
    ]),
    renewalMonths: new FormControl<number | null>(this.contract?.renewalMonths ?? 0, [
      Validators.min(0),
      Validators.max(120),
    ]),
    noticeAmount: new FormControl<number | null>(this.contract?.noticeAmount ?? 3, [
      Validators.min(1),
      Validators.max(366),
    ]),
    noticeUnit: new FormControl<'DAYS' | 'WEEKS' | 'MONTHS'>(
      this.contract?.noticeUnit ?? 'MONTHS',
      { nonNullable: true },
    ),
    noticeTo: new FormControl<'TERM' | 'MONTH' | 'QUARTER' | 'YEAR'>(
      this.contract?.noticeTo ?? 'TERM',
      { nonNullable: true },
    ),
    amount: new FormControl<number | null>(null, [Validators.min(0)]),
    amountPeriod: new FormControl<AmountPeriod>('MONTH', { nonNullable: true }),
    notes: new FormControl(this.contract?.notes ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
  });

  private readonly providerInput = toSignal(this.form.controls.provider.valueChanges, {
    initialValue: this.form.controls.provider.value,
  });
  protected readonly providerSuggestions = contactSuggestions(this.providerInput, [
    'SERVICE_PROVIDER',
  ]);
  /** The trades of the chosen provider first, then the other trades of the list. */
  protected readonly trades = computed(() => {
    const provider = this.providerInput();
    const own = provider && typeof provider === 'object' ? (provider.trades ?? []) : [];
    const current = this.contract?.trade ? [this.contract.trade] : [];
    return [...new Set([...own, ...current, ...this.lists.entries('TRADE')])];
  });
  private readonly propertyIdValue = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });

  protected readonly properties = resource({
    loader: async () => (await this.api.invoke(listProperties, { size: 100, sort: 'name' })).items,
  });
  private readonly costTypeList = resource({ loader: () => this.api.invoke(listCostTypes) });
  protected readonly costTypes = computed(() =>
    this.costTypeList.hasValue()
      ? this.costTypeList.value().filter((c) => c.active || c.id === this.contract?.costTypeId)
      : [],
  );
  protected readonly places = resource({
    params: () => {
      const id = this.contract?.propertyId ?? this.propertyIdValue();
      return id ? { id } : undefined;
    },
    loader: async ({ params }) => {
      const [property, units] = await Promise.all([
        this.api.invoke(getProperty, { id: params.id }),
        this.api.invoke(listUnits, { propertyId: params.id }),
      ]);
      return [
        ...property.buildings.map((b) => ({ value: `b${b.id}`, label: b.name })),
        ...units.map((u) => ({ value: `u${u.id}`, label: u.name })),
      ];
    },
  });

  constructor() {
    this.form.controls.propertyId.valueChanges.subscribe(() =>
      this.form.controls.scope.setValue([]),
    );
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
    const provider = v.provider as ContactOption;
    const body: ServiceContractRequest = {
      propertyId: v.propertyId!,
      contactId: provider.id,
      subject: v.subject.trim(),
      ...(v.trade ? { trade: v.trade } : {}),
      ...(v.contractNumber.trim() ? { contractNumber: v.contractNumber.trim() } : {}),
      ...(v.costTypeId !== null ? { costTypeId: v.costTypeId } : {}),
      apportionable: v.apportionable,
      startDate: v.startDate,
      ...(v.endDate ? { endDate: v.endDate } : {}),
      ...(v.minimumTermMonths ? { minimumTermMonths: v.minimumTermMonths } : {}),
      renewalMonths: v.renewalMonths ?? 0,
      ...(v.noticeAmount ? { noticeAmount: v.noticeAmount, noticeUnit: v.noticeUnit } : {}),
      noticeTo: v.noticeTo,
      ...(v.notes.trim() ? { notes: v.notes.trim() } : {}),
      buildingIds: v.scope.filter((p) => p.startsWith('b')).map((p) => Number(p.slice(1))),
      unitIds: v.scope.filter((p) => p.startsWith('u')).map((p) => Number(p.slice(1))),
      ...(!this.contract && v.amount !== null
        ? { amount: v.amount, amountPeriod: v.amountPeriod }
        : {}),
    };
    this.saving.set(true);
    try {
      const saved = this.contract
        ? await this.api.invoke(updateServiceContract, {
            id: this.contract.id,
            body: { ...body, version: this.contract.version },
          })
        : await this.api.invoke(createServiceContract, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close());
    } finally {
      this.saving.set(false);
    }
  }
}
