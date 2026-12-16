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
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  TicketRequest,
  TicketResponse,
  createTicket,
  getProperty,
  listComponents,
  listProperties,
  listUnits,
  listUsers,
  updateTicket,
} from '../../api';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { today } from '../tasks/tasks';
import { TICKET_PRIORITIES, TicketPriority } from './tickets';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface TicketDialogData {
  readonly ticket?: TicketResponse;
  /** A new ticket of this property (and unit), e.g. from the property page. */
  readonly propertyId?: number;
  readonly unitId?: number;
  /** A new ticket made from a document (requirement 170): its prefill and the document to link or file. */
  readonly fromDocument?: TicketFromDocument;
  /** Title and description of a new ticket made elsewhere, e.g. "Replace cylinder" after a lost key (176). */
  readonly prefill?: { readonly title: string; readonly description?: string };
}

/** What a ticket made from a document starts with; the user completes and saves it. */
export interface TicketFromDocument {
  readonly title: string;
  readonly description?: string;
  readonly reporter?: ContactOption;
  /** A stored document: linked to the ticket by the server. Documents of the Paperless inbox are filed afterwards. */
  readonly documentId?: number;
  readonly fileName: string;
  readonly linkedTickets?: readonly string[];
}

export type TicketDialogResult = TicketResponse | 'reload' | undefined;

/** Place within the property: `b<id>` for a building, `u<id>` for a unit, null for the property. */
type Place = string | null;

/** A contact field: a chosen contact, the typed text, or empty. */
type ContactInput = ContactOption | string | null;

const PROPERTY_CHOICES = 100;

/** Record or change a damage report (requirement 018). */
@Component({
  selector: 'ot-ticket-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{
          data.ticket
            ? t('tickets.editTitle', { ref: data.ticket.reference })
            : t('tickets.createTitle')
        }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          @if (data.fromDocument; as d) {
            <p class="hint" data-testid="ticket-from-document">
              {{ t('tickets.fromDocument', { name: d.fileName }) }}
              @if (d.linkedTickets?.length) {
                {{ t('tickets.alreadyLinked', { tickets: d.linkedTickets!.join(', ') }) }}
              }
            </p>
          }
          <mat-form-field>
            <mat-label>{{ t('tickets.fields.title') }}</mat-label>
            <input matInput formControlName="title" data-testid="ticket-title" />
            @if (message('title'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.property') }}</mat-label>
              <mat-select formControlName="propertyId" data-testid="ticket-property">
                @if (properties.hasValue()) {
                  @for (p of properties.value(); track p.id) {
                    <mat-option [value]="p.id" [attr.data-testid]="'ticket-property-' + p.id">
                      {{ p.name }}
                    </mat-option>
                  }
                }
              </mat-select>
              @if (message('propertyId'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.place') }}</mat-label>
              <mat-select formControlName="place" data-testid="ticket-place">
                <mat-option [value]="null">{{ t('tickets.wholeProperty') }}</mat-option>
                @if (places.hasValue()) {
                  @for (p of places.value().places; track p.value) {
                    <mat-option [value]="p.value" [attr.data-testid]="'ticket-place-' + p.label">
                      {{ p.label }}
                    </mat-option>
                  }
                }
              </mat-select>
              @if (message('place'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.component') }}</mat-label>
              <mat-select formControlName="componentId" data-testid="ticket-component">
                <mat-option [value]="null">{{ t('tickets.noComponent') }}</mat-option>
                @if (places.hasValue()) {
                  @for (c of places.value().components; track c.id) {
                    <mat-option [value]="c.id">{{ c.name }} ({{ c.place }})</mat-option>
                  }
                }
              </mat-select>
              @if (message('componentId'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.priority') }}</mat-label>
              <mat-select formControlName="priority" data-testid="ticket-priority">
                @for (p of priorities; track p) {
                  <mat-option [value]="p" [attr.data-testid]="'ticket-priority-' + p">
                    {{ t('tickets.priorities.' + p) }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('tickets.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="3"
              formControlName="description"
              data-testid="ticket-description"
            ></textarea>
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.reportedBy') }}</mat-label>
              <input
                matInput
                formControlName="reporter"
                data-testid="ticket-reporter"
                [matAutocomplete]="reporterSuggestions"
              />
              <mat-autocomplete #reporterSuggestions="matAutocomplete" [displayWith]="contactName">
                @for (c of reporters(); track c.id) {
                  <mat-option [value]="c">{{ c.displayName }}</mat-option>
                }
              </mat-autocomplete>
              @if (message('reporter'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.reportedAt') }}</mat-label>
              <input
                [matDatepicker]="pickerReportedat"
                matInput
                formControlName="reportedAt"
                data-testid="ticket-reported-at"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerReportedat" />
              <mat-datepicker #pickerReportedat />
              @if (message('reportedAt'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.assignee') }}</mat-label>
              <mat-select formControlName="assigneeId" data-testid="ticket-assignee">
                <mat-option [value]="null">{{ t('tasks.unassigned') }}</mat-option>
                @if (users.hasValue()) {
                  @for (u of users.value(); track u.id) {
                    <mat-option [value]="u.id" [attr.data-testid]="'ticket-assignee-' + u.id">
                      {{ u.displayName ?? t('tasks.userWithoutName', { id: u.id }) }}
                    </mat-option>
                  }
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field class="trade">
              <mat-label>{{ t('tickets.vendorTrade') }}</mat-label>
              <mat-select
                [value]="vendorTrade()"
                (valueChange)="vendorTrade.set($event)"
                data-testid="ticket-vendor-trade"
              >
                <mat-option value="">{{ t('tickets.anyTrade') }}</mat-option>
                @for (trade of tradeOptions(); track trade) {
                  <mat-option [value]="trade">{{ trade }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('tickets.fields.vendor') }}</mat-label>
              <input
                matInput
                formControlName="vendor"
                data-testid="ticket-vendor"
                [matAutocomplete]="vendorSuggestions"
              />
              <mat-autocomplete #vendorSuggestions="matAutocomplete" [displayWith]="contactName">
                @for (c of vendors(); track c.id) {
                  <mat-option [value]="c">
                    {{ c.displayName }}
                    @if (c.trades?.length) {
                      <span class="trades">· {{ c.trades!.join(', ') }}</span>
                    }
                  </mat-option>
                }
              </mat-autocomplete>
              @if (message('vendor'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="ticket-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .trades {
      color: var(--mat-sys-on-surface-variant);
      font-size: 0.875em;
    }
  `,
})
export class TicketDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly selectionLists = inject(SelectionLists);
  private readonly dialogRef = inject<MatDialogRef<TicketDialog, TicketDialogResult>>(MatDialogRef);
  protected readonly data = inject<TicketDialogData>(MAT_DIALOG_DATA);

  protected readonly priorities = TICKET_PRIORITIES;
  protected readonly saving = signal(false);
  protected readonly contactName = contactName;

  protected readonly form = new FormGroup({
    title: new FormControl(
      this.data.ticket?.title ?? this.data.fromDocument?.title ?? this.data.prefill?.title ?? '',
      {
        nonNullable: true,
        validators: [Validators.required, Validators.maxLength(200)],
      },
    ),
    propertyId: new FormControl<number | null>(
      this.data.ticket?.propertyId ?? this.data.propertyId ?? null,
      Validators.required,
    ),
    place: new FormControl<Place>(this.initialPlace()),
    componentId: new FormControl<number | null>(this.data.ticket?.componentId ?? null),
    priority: new FormControl<TicketPriority>(this.data.ticket?.priority ?? 'NORMAL', {
      nonNullable: true,
    }),
    description: new FormControl(
      this.data.ticket?.description ??
        this.data.fromDocument?.description ??
        this.data.prefill?.description ??
        '',
      {
        nonNullable: true,
        validators: Validators.maxLength(4000),
      },
    ),
    reporter: new FormControl<ContactInput>(
      this.data.fromDocument?.reporter ??
        this.contact(this.data.ticket?.reportedByContactId, this.data.ticket?.reportedByName),
      selectedContact,
    ),
    reportedAt: new FormControl(this.data.ticket?.reportedAt ?? today(), {
      nonNullable: true,
      validators: Validators.required,
    }),
    assigneeId: new FormControl<number | null>(this.data.ticket?.assigneeId ?? null),
    vendor: new FormControl<ContactInput>(
      this.contact(this.data.ticket?.vendorContactId, this.data.ticket?.vendorName),
      selectedContact,
    ),
  });

  private readonly propertyId = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });
  protected readonly reporters = contactSuggestions(
    toSignal(this.form.controls.reporter.valueChanges, {
      initialValue: this.form.controls.reporter.value,
    }),
  );
  /** Contractors of one trade first (requirement 174); empty: all contacts. */
  protected readonly vendorTrade = signal('');
  protected readonly tradeOptions = computed(() => this.selectionLists.entries('TRADE'));
  protected readonly vendors = contactSuggestions(
    toSignal(this.form.controls.vendor.valueChanges, {
      initialValue: this.form.controls.vendor.value,
    }),
    undefined,
    this.vendorTrade,
  );
  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: PROPERTY_CHOICES, sort: 'name' })).items,
  });
  protected readonly users = resource({ loader: () => this.api.invoke(listUsers) });
  /** Buildings, units and components of the chosen property. */
  protected readonly places = resource({
    params: () => {
      const id = this.propertyId();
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
        ],
        components,
      };
    },
  });

  constructor() {
    this.form.controls.propertyId.valueChanges.subscribe(() => {
      this.form.controls.place.setValue(null);
      this.form.controls.componentId.setValue(null);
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
    const id = (value: ContactInput) => (value && typeof value === 'object' ? value.id : null);
    const reporter = id(v.reporter);
    const vendor = id(v.vendor);
    const ticket = this.data.ticket;
    const body: TicketRequest = {
      propertyId: v.propertyId!,
      ...placeIds(v.place),
      ...(v.componentId !== null ? { componentId: v.componentId } : {}),
      title: v.title.trim(),
      ...(v.description.trim() ? { description: v.description.trim() } : {}),
      priority: v.priority,
      ...(reporter !== null ? { reportedByContactId: reporter } : {}),
      reportedAt: v.reportedAt,
      ...(v.assigneeId !== null ? { assigneeId: v.assigneeId } : {}),
      ...(vendor !== null ? { vendorContactId: vendor } : {}),
      ...(ticket?.costLimit !== undefined ? { costLimit: ticket.costLimit } : {}),
      ...(!ticket && this.data.fromDocument?.documentId
        ? { documentId: this.data.fromDocument.documentId }
        : {}),
    };
    this.saving.set(true);
    try {
      const saved = ticket
        ? await this.api.invoke(updateTicket, {
            id: ticket.id,
            body: { ...body, version: ticket.version },
          })
        : await this.api.invoke(createTicket, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private initialPlace(): Place {
    const ticket = this.data.ticket;
    const unitId = ticket?.unitId ?? (ticket ? undefined : this.data.unitId);
    if (unitId) {
      return `u${unitId}`;
    }
    return ticket?.buildingId ? `b${ticket.buildingId}` : null;
  }

  private contact(id: number | undefined, name: string | undefined): ContactOption | null {
    return id ? { id, displayName: name ?? '' } : null;
  }
}

function placeIds(place: Place): { buildingId?: number; unitId?: number } {
  if (!place) {
    return {};
  }
  const id = Number(place.slice(1));
  return place.startsWith('b') ? { buildingId: id } : { unitId: id };
}
