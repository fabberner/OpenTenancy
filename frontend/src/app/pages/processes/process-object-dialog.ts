import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listLeases, listProperties, listTickets, listUnits } from '../../api';
import { OBJECT_TYPES, ProcessObject, ProcessObjectType } from './processes';

/** A search hit: the object and its label. */
export interface ObjectOption {
  readonly id: number;
  readonly label: string;
  readonly hint?: string;
}

const SEARCH_SIZE = 10;

/**
 * Chooses the object of a process started from the processes page (requirement 062, fix 2026-11-27): a lease,
 * property or ticket by search, a unit by its property and then the unit. Returns the object; the start dialog follows.
 */
@Component({
  selector: 'ot-process-object-dialog',
  imports: [
    MatTooltipModule,
    FormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatButtonToggleModule,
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
      <h2 mat-dialog-title>{{ t('processes.object.title') }}</h2>
      <mat-dialog-content class="content">
        <p class="hint">{{ t('processes.object.hint') }}</p>
        <mat-button-toggle-group
          [value]="type()"
          (change)="chooseType($event.value)"
          [attr.aria-label]="t('processes.fields.object')"
          data-testid="process-object-type"
        >
          @for (ot of types; track ot) {
            <mat-button-toggle [value]="ot" [attr.data-testid]="'process-object-type-' + ot">
              {{ t('processes.objectTypes.' + ot) }}
            </mat-button-toggle>
          }
        </mat-button-toggle-group>

        <mat-form-field>
          <mat-label>{{ t(searchLabel()) }}</mat-label>
          <input
            matInput
            [ngModel]="query()"
            (ngModelChange)="search($event)"
            [matAutocomplete]="hits"
            data-testid="process-object-search"
          />
          <mat-autocomplete
            #hits="matAutocomplete"
            [displayWith]="label"
            (optionSelected)="pick($event.option.value)"
          >
            @for (o of options(); track o.id) {
              <mat-option [value]="o" [attr.data-testid]="'process-object-option-' + o.id">
                {{ o.label }}
                @if (o.hint) {
                  <span class="option-hint">· {{ o.hint }}</span>
                }
              </mat-option>
            }
          </mat-autocomplete>
          <mat-hint>{{ t('processes.object.searchHint') }}</mat-hint>
        </mat-form-field>

        @if (type() === 'UNIT' && picked()) {
          <mat-form-field>
            <mat-label>{{ t('processes.objectTypes.UNIT') }}</mat-label>
            <mat-select
              [ngModel]="unitId()"
              (ngModelChange)="unitId.set($event)"
              data-testid="process-object-unit"
            >
              @for (u of units(); track u.id) {
                <mat-option [value]="u.id" [attr.data-testid]="'process-object-unit-' + u.id">
                  {{ u.name }}
                </mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          data-testid="process-object-next"
          [disabled]="!object()"
          disabledInteractive
          [matTooltip]="!object() ? t('processes.object.chooseFirst') : ''"
          (click)="next()"
        >
          {{ t('processes.object.next') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .option-hint {
      color: var(--mat-sys-on-surface-variant);
    }
    mat-button-toggle-group {
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-4);
    }
  `,
})
export class ProcessObjectDialog {
  private readonly api = inject(Api);
  private readonly dialogRef =
    inject<MatDialogRef<ProcessObjectDialog, ProcessObject>>(MatDialogRef);

  protected readonly types = OBJECT_TYPES;
  protected readonly type = signal<ProcessObjectType>('LEASE');
  protected readonly query = signal('');
  protected readonly picked = signal<ObjectOption | null>(null);
  protected readonly unitId = signal<number | null>(null);

  /** Units are found through their property. */
  protected readonly searchLabel = computed(() =>
    this.type() === 'UNIT' || this.type() === 'PROPERTY'
      ? 'processes.objectTypes.PROPERTY'
      : 'processes.objectTypes.' + this.type(),
  );

  private readonly hits = resource({
    params: () => ({ type: this.type(), q: this.query().trim() }),
    loader: ({ params }) => this.find(params.type, params.q),
  });
  protected readonly options = computed(() => (this.hits.hasValue() ? this.hits.value() : []));

  private readonly unitList = resource({
    params: () => {
      const property = this.picked();
      return this.type() === 'UNIT' && property ? { propertyId: property.id } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listUnits, params),
  });
  protected readonly units = computed(() =>
    this.unitList.hasValue() ? (this.unitList.value() ?? []) : [],
  );

  protected readonly object = computed<ProcessObject | null>(() => {
    const picked = this.picked();
    if (!picked) {
      return null;
    }
    if (this.type() === 'UNIT') {
      const unit = this.unitId();
      return unit === null ? null : { type: 'UNIT', id: unit };
    }
    return { type: this.type(), id: picked.id };
  });

  protected readonly label = (option: ObjectOption | string | null): string =>
    typeof option === 'string' ? option : (option?.label ?? '');

  protected chooseType(type: ProcessObjectType): void {
    this.type.set(type);
    this.query.set('');
    this.picked.set(null);
    this.unitId.set(null);
  }

  protected search(value: ObjectOption | string): void {
    if (typeof value === 'string') {
      this.query.set(value);
      this.picked.set(null);
      this.unitId.set(null);
    }
  }

  protected pick(option: ObjectOption): void {
    this.picked.set(option);
    this.unitId.set(null);
  }

  protected next(): void {
    const object = this.object();
    if (object) {
      this.dialogRef.close(object);
    }
  }

  private async find(type: ProcessObjectType, q: string): Promise<ObjectOption[]> {
    const search = { size: SEARCH_SIZE, ...(q ? { q } : {}) };
    switch (type) {
      case 'LEASE': {
        const page = await this.api.invoke(listLeases, search);
        return page.items.map((l) => ({
          id: l.id,
          label: l.tenantNames.join(', ') || (l.reference ?? String(l.id)),
          hint: [l.reference, l.propertyName, l.unitNames.join(', ')].filter(Boolean).join(' · '),
        }));
      }
      case 'TICKET': {
        const page = await this.api.invoke(listTickets, { ...search, open: true });
        return page.items.map((tk) => ({ id: tk.id, label: tk.title, hint: tk.propertyName }));
      }
      default: {
        const page = await this.api.invoke(listProperties, search);
        return page.items.map((p) => ({
          id: p.id,
          label: p.name,
          hint: `${p.address.street} ${p.address.houseNumber}, ${p.address.city}`,
        }));
      }
    }
  }
}
