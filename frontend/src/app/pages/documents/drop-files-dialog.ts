import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  resource,
  signal,
} from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, getContact, getLease, getUnit, listProperties, listUnits } from '../../api';
import { DocumentOwner } from './document-upload-dialog';

/** Where the user was when dropping the files (requirement 157): the record of the page. */
export interface DropContext {
  readonly propertyId?: number;
  readonly unitId?: number;
  readonly leaseId?: number;
  readonly contactId?: number;
}

export interface DropFilesData {
  readonly files: readonly File[];
  readonly context: DropContext;
}

/** What to do with the dropped files: file them, record a bill, or open an import. */
export type DropAction =
  | { readonly kind: 'document'; readonly owner: DocumentOwner }
  | { readonly kind: 'bill'; readonly propertyId: number }
  | { readonly kind: 'workbook' }
  | { readonly kind: 'propertyImport' };

type Target = 'property' | 'lease' | 'contact';

/** Tables that the imports read (requirement 157). */
export function isTable(file: File): boolean {
  return /\.(xlsx|csv)$/i.test(file.name);
}

/**
 * Files dropped onto the application (requirement 157, decision 412): where they belong – the property (and unit), the
 * lease or the contact of the page, or another property – and whether a single invoice becomes a bill. Tables can go
 * to the imports instead. The next dialog (documents, bill, import) takes the files.
 */
@Component({
  selector: 'ot-drop-files-dialog',
  imports: [
    MatTooltipModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatRadioModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'documents.drop'">
      <h2 mat-dialog-title>
        {{ data.files.length === 1 ? t('titleOne') : t('title', { count: data.files.length }) }}
      </h2>
      <mat-dialog-content class="content">
        <ul class="files" data-testid="drop-files">
          @for (f of data.files; track $index) {
            <li><mat-icon>description</mat-icon>{{ f.name }}</li>
          }
        </ul>

        @if (tables()) {
          <section class="imports" data-testid="drop-imports">
            <h3>{{ t('importTitle') }}</h3>
            <div class="buttons">
              @if (workbook()) {
                <button
                  matButton="tonal"
                  type="button"
                  data-testid="drop-workbook"
                  (click)="choose({ kind: 'workbook' })"
                >
                  <mat-icon>table_view</mat-icon>{{ t('workbook') }}
                </button>
              }
              <button
                matButton="tonal"
                type="button"
                data-testid="drop-property-import"
                (click)="choose({ kind: 'propertyImport' })"
              >
                <mat-icon>upload_file</mat-icon>{{ t('propertyImport') }}
              </button>
            </div>
            <p class="hint">{{ t('orFile') }}</p>
          </section>
        }

        <h3>{{ t('where') }}</h3>
        <mat-radio-group
          [value]="target()"
          (change)="target.set($event.value)"
          class="targets"
          [attr.aria-label]="t('where')"
        >
          @if (lease.hasValue()) {
            <mat-radio-button value="lease" data-testid="drop-target-lease">
              {{ t('lease', { name: lease.value().reference }) }}
            </mat-radio-button>
          }
          @if (contact.hasValue()) {
            <mat-radio-button value="contact" data-testid="drop-target-contact">
              {{ t('contact', { name: contact.value().displayName }) }}
            </mat-radio-button>
          }
          <mat-radio-button value="property" data-testid="drop-target-property">
            {{ t('property') }}
          </mat-radio-button>
        </mat-radio-group>
        @if (target() === 'property') {
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('propertyLabel') }}</mat-label>
              <mat-select
                [value]="propertyIdValue()"
                (valueChange)="chooseProperty($event)"
                data-testid="drop-property"
              >
                @if (properties.hasValue()) {
                  @for (p of properties.value(); track p.id) {
                    <mat-option [value]="p.id">{{ p.name }}</mat-option>
                  }
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('unitLabel') }}</mat-label>
              <mat-select
                [value]="unitIdValue()"
                (valueChange)="unitIdValue.set($event)"
                data-testid="drop-unit"
              >
                <mat-option [value]="null">{{ t('wholeProperty') }}</mat-option>
                @if (units.hasValue()) {
                  @for (u of units.value(); track u.id) {
                    <mat-option [value]="u.id">{{ u.name }}</mat-option>
                  }
                }
              </mat-select>
            </mat-form-field>
          </div>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        @if (target() === 'property' && data.files.length === 1 && propertyIdValue()) {
          <button matButton="outlined" type="button" data-testid="drop-bill" (click)="bill()">
            <mat-icon>receipt_long</mat-icon>{{ t('bill') }}
          </button>
        }
        <button
          matButton="filled"
          type="button"
          data-testid="drop-file"
          [disabled]="target() === 'property' && !propertyIdValue()"
          disabledInteractive
          [matTooltip]="target() === 'property' && !propertyIdValue() ? t('propertyFirst') : ''"
          (click)="file()"
        >
          <mat-icon>folder</mat-icon>{{ t('file') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .content {
      min-width: min(36rem, 80vw);
    }
    .files {
      list-style: none;
      padding: 0;
      margin: 0 0 var(--ot-space-2);
    }
    .files li {
      display: flex;
      gap: var(--ot-space-2);
      align-items: center;
    }
    .imports {
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: var(--mat-sys-corner-medium);
      background: var(--mat-sys-surface-container);
    }
    .buttons,
    .row,
    .targets {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .targets {
      flex-direction: column;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class DropFilesDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly ref = inject<MatDialogRef<DropFilesDialog, DropAction>>(MatDialogRef);
  protected readonly data = inject<DropFilesData>(MAT_DIALOG_DATA);

  protected readonly tables = computed(
    () => this.data.files.length === 1 && isTable(this.data.files[0]),
  );
  protected readonly workbook = computed(() => /\.xlsx$/i.test(this.data.files[0]?.name ?? ''));
  protected readonly target = signal<Target>(
    this.data.context.leaseId ? 'lease' : this.data.context.contactId ? 'contact' : 'property',
  );
  private readonly selectedProperty = signal<number | null>(this.data.context.propertyId ?? null);
  protected readonly propertyIdValue = this.selectedProperty.asReadonly();
  protected readonly unitIdValue = signal<number | null>(this.data.context.unitId ?? null);

  protected chooseProperty(id: number | null): void {
    this.selectedProperty.set(id);
    this.unitIdValue.set(null);
  }

  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: 100, sort: 'name' })).items.map(
        ({ id, name }) => ({
          id,
          name,
        }),
      ),
  });
  protected readonly units = resource({
    params: () => (this.selectedProperty() ? { propertyId: this.selectedProperty()! } : undefined),
    loader: ({ params }) => this.api.invoke(listUnits, params),
  });
  protected readonly lease = resource({
    params: () => (this.data.context.leaseId ? { id: this.data.context.leaseId } : undefined),
    loader: ({ params }) => this.api.invoke(getLease, params),
  });
  protected readonly contact = resource({
    params: () => (this.data.context.contactId ? { id: this.data.context.contactId } : undefined),
    loader: ({ params }) => this.api.invoke(getContact, params),
  });

  ngOnInit(): void {
    // On a unit page the unit's property is chosen.
    if (this.data.context.unitId && !this.data.context.propertyId) {
      void this.api
        .invoke(getUnit, { unitId: this.data.context.unitId })
        .then((unit) => {
          this.selectedProperty.set(unit.propertyId);
          this.unitIdValue.set(this.data.context.unitId ?? null);
        })
        .catch(() => undefined);
    }
  }

  protected choose(action: DropAction): void {
    this.ref.close(action);
  }

  protected bill(): void {
    this.ref.close({ kind: 'bill', propertyId: this.selectedProperty()! });
  }

  protected file(): void {
    if (this.target() === 'lease' && this.data.context.leaseId) {
      this.ref.close({
        kind: 'document',
        owner: { kind: 'lease', leaseId: this.data.context.leaseId },
      });
    } else if (this.target() === 'contact' && this.data.context.contactId) {
      this.ref.close({
        kind: 'document',
        owner: { kind: 'contact', contactId: this.data.context.contactId },
      });
    } else {
      const units = this.units.hasValue() ? this.units.value() : [];
      this.ref.close({
        kind: 'document',
        owner: {
          kind: 'property',
          propertyId: this.selectedProperty()!,
          units: units.map((u) => ({ id: u.id, label: u.name })),
          ...(this.unitIdValue() ? { unitId: this.unitIdValue()! } : {}),
        },
      });
    }
  }
}
