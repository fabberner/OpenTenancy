import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  EnergyDto,
  ListingDataResponse,
  ListingRequest,
  createListing,
  listPictures,
  updateListing,
} from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HelpLink } from '../../help/help-link';
import { Thumbnail } from '../documents/thumbnail';
import { ENERGY_CLASSES, missingEnergy } from './reletting';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';

export interface ListingDialogData {
  readonly unitId: number;
  readonly propertyId: number;
  /** The proposal for a new listing, or the data of the listing to change. */
  readonly data: ListingDataResponse;
  /** Set when an existing listing is changed. */
  readonly listingId?: number;
  readonly version?: number;
}

/**
 * Prepare or change a listing (requirement 180, decision 500): rent, deposit, description, features, pictures of the
 * unit in a chosen order, viewing note and the energy details an ad must contain (§ 87 GEG).
 */
@Component({
  selector: 'ot-listing-dialog',
  imports: [
    EmptyState,
    Notice,
    DATE_PICKER,
    FormsModule,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTooltipModule,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title class="ot-title">
        {{ t(data.listingId ? 'reletting.dialog.editTitle' : 'reletting.dialog.title') }}
        <ot-help-link chapter="reletting" anchor="listing" />
      </h2>
      <mat-dialog-content>
        <div class="grid">
          <mat-form-field class="wide">
            <mat-label>{{ t('reletting.fields.title') }}</mat-label>
            <input
              matInput
              required
              maxlength="200"
              [(ngModel)]="form.title"
              data-testid="listing-title"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.fields.availableFrom') }}</mat-label>
            <input
              matInput
              required
              [matDatepicker]="picker"
              [(ngModel)]="form.availableFrom"
              data-testid="listing-available-from"
            />
            <mat-datepicker-toggle matIconSuffix [for]="picker" />
            <mat-datepicker #picker />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.fields.baseRent') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              required
              [(ngModel)]="form.baseRent"
              data-testid="listing-base-rent"
            />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.fields.utilityPrepayment') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              [(ngModel)]="form.utilityPrepayment"
            />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.fields.heatingPrepayment') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              [(ngModel)]="form.heatingPrepayment"
            />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.fields.deposit') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.01"
              [(ngModel)]="form.deposit"
              data-testid="listing-deposit"
            />
            <span matTextSuffix>€</span>
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('reletting.fields.description') }}</mat-label>
            <textarea
              matInput
              rows="4"
              maxlength="4000"
              [(ngModel)]="form.description"
              data-testid="listing-description"
            ></textarea>
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('reletting.fields.features') }}</mat-label>
            <textarea
              matInput
              rows="3"
              [(ngModel)]="features"
              data-testid="listing-features"
            ></textarea>
            <mat-hint>{{ t('reletting.fields.featuresHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field class="wide">
            <mat-label>{{ t('reletting.fields.viewingNote') }}</mat-label>
            <input matInput maxlength="1000" [(ngModel)]="form.viewingNote" />
          </mat-form-field>
        </div>

        <h3>{{ t('reletting.fields.pictures') }}</h3>
        @if (pictures().length === 0) {
          <ot-empty-state [text]="t('reletting.fields.noPictures')" />
        }
        <div class="pictures" data-testid="listing-pictures">
          @for (p of pictures(); track p.id) {
            <button
              type="button"
              class="picture"
              [class.chosen]="order(p.id) > 0"
              (click)="togglePicture(p.id)"
              [attr.aria-pressed]="order(p.id) > 0"
              [attr.aria-label]="p.caption || p.fileName"
              [attr.data-testid]="'listing-picture-' + p.id"
            >
              <ot-thumbnail [documentId]="p.id" [alt]="p.caption || p.fileName" />
              @if (order(p.id) > 0) {
                <span class="badge">{{ order(p.id) }}</span>
              }
            </button>
          }
        </div>

        <h3>{{ t('reletting.energy.title') }}</h3>
        <div class="grid">
          <mat-form-field>
            <mat-label>{{ t('reletting.energy.kind') }}</mat-label>
            <mat-select [(ngModel)]="energy.kind" data-testid="listing-energy-kind">
              <mat-option [value]="undefined">–</mat-option>
              <mat-option value="DEMAND">{{ t('reletting.energy.kinds.DEMAND') }}</mat-option>
              <mat-option value="CONSUMPTION">{{
                t('reletting.energy.kinds.CONSUMPTION')
              }}</mat-option>
            </mat-select>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.energy.value') }}</mat-label>
            <input
              matInput
              type="number"
              min="0"
              step="0.1"
              [(ngModel)]="energy.value"
              data-testid="listing-energy-value"
            />
            <span matTextSuffix>kWh/(m²·a)</span>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.energy.source') }}</mat-label>
            <input
              matInput
              maxlength="100"
              [(ngModel)]="energy.source"
              data-testid="listing-energy-source"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.energy.year') }}</mat-label>
            <input
              matInput
              type="number"
              min="1600"
              max="2200"
              [(ngModel)]="energy.year"
              data-testid="listing-energy-year"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('reletting.energy.class') }}</mat-label>
            <mat-select [(ngModel)]="energy.efficiencyClass" data-testid="listing-energy-class">
              <mat-option [value]="undefined">–</mat-option>
              @for (c of classes; track c) {
                <mat-option [value]="c">{{ c }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        </div>
        @if (missing().length > 0) {
          <ot-notice tone="warning" role="status" data-testid="listing-energy-warning">
            <span>{{
              t('reletting.energy.warning', {
                missing: missingLabels(t),
              })
            }}</span>
          </ot-notice>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        <button
          matButton="filled"
          type="button"
          [disabled]="!valid() || busy()"
          (click)="save()"
          data-testid="listing-save"
        >
          {{ t('common.save') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
      column-gap: var(--ot-space-3);
    }
    .wide {
      grid-column: 1 / -1;
    }
    .pictures {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-2);
    }
    .picture {
      position: relative;
      padding: 0;
      border: 2px solid transparent;
      border-radius: 8px;
      background: none;
      cursor: pointer;
    }
    .picture.chosen {
      border-color: var(--mat-sys-primary);
    }
    .picture ot-thumbnail {
      width: 96px;
      height: 72px;
    }
    .badge {
      position: absolute;
      top: 4px;
      left: 4px;
      min-width: 20px;
      border-radius: 10px;
      background: var(--mat-sys-primary);
      color: var(--mat-sys-on-primary);
      font: var(--mat-sys-label-medium);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class ListingDialog {
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ListingDialog, number>);
  private readonly feedback = inject(SaveFeedback);
  protected readonly data = inject<ListingDialogData>(MAT_DIALOG_DATA);
  protected readonly classes = ENERGY_CLASSES;

  protected readonly form = {
    title: this.data.data.title,
    availableFrom: this.data.data.availableFrom,
    baseRent: this.data.data.baseRent as number | null,
    utilityPrepayment: this.data.data.utilityPrepayment as number | null | undefined,
    heatingPrepayment: this.data.data.heatingPrepayment as number | null | undefined,
    deposit: this.data.data.deposit as number | null | undefined,
    description: this.data.data.description ?? '',
    viewingNote: this.data.data.viewingNote ?? '',
  };
  protected features = this.data.data.features.join('\n');
  protected readonly energy: EnergyDto = { ...this.data.data.energy };
  private readonly chosen = signal<number[]>([...this.data.data.pictureIds]);
  protected readonly busy = signal(false);

  private readonly allPictures = resource({
    loader: () =>
      this.api.invoke(listPictures, { propertyId: this.data.propertyId, unitId: this.data.unitId }),
  });
  /** Own pictures of the unit or the property (no handover or ticket photos). */
  protected readonly pictures = computed(() =>
    (this.allPictures.value() ?? []).filter(
      (p) =>
        p.source === 'PROPERTY' &&
        (p.unitId === undefined || p.unitId === null || p.unitId === this.data.unitId),
    ),
  );

  /** The § 87 GEG details still missing; evaluated with every change of the form. */
  protected missing(): string[] {
    return missingEnergy(this.energy);
  }

  protected order(id: number): number {
    return this.chosen().indexOf(id) + 1;
  }

  protected togglePicture(id: number): void {
    this.chosen.update((c) => (c.includes(id) ? c.filter((x) => x !== id) : [...c, id]));
  }

  protected missingLabels(t: (key: string) => string): string {
    return this.missing()
      .map((m) => t('reletting.energy.' + m))
      .join(', ');
  }

  protected valid(): boolean {
    return (
      this.form.title.trim().length > 0 &&
      !!this.form.availableFrom &&
      this.form.baseRent !== null &&
      this.form.baseRent >= 0
    );
  }

  protected async save(): Promise<void> {
    this.busy.set(true);
    const body: ListingRequest = {
      title: this.form.title.trim(),
      availableFrom: this.form.availableFrom,
      baseRent: this.form.baseRent ?? 0,
      utilityPrepayment: amount(this.form.utilityPrepayment),
      heatingPrepayment: amount(this.form.heatingPrepayment),
      deposit: amount(this.form.deposit),
      description: this.form.description.trim() || undefined,
      features: this.features
        .split('\n')
        .map((f) => f.trim())
        .filter((f) => f.length > 0),
      pictureIds: this.chosen(),
      viewingNote: this.form.viewingNote.trim() || undefined,
      energy: {
        kind: this.energy.kind || undefined,
        value: amount(this.energy.value),
        source: this.energy.source?.trim() || undefined,
        year: amount(this.energy.year),
        efficiencyClass: this.energy.efficiencyClass || undefined,
      },
      version: this.data.version,
    };
    try {
      const listing = this.data.listingId
        ? await this.api.invoke(updateListing, { id: this.data.listingId, body })
        : await this.api.invoke(createListing, {
            body: { unitId: this.data.unitId, listing: body },
          });
      this.feedback.saved();
      this.ref.close(listing.id);
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}

function amount(value: number | null | undefined): number | undefined {
  return value === null || value === undefined || Number.isNaN(value) ? undefined : value;
}
