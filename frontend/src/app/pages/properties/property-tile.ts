import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { PropertySummaryResponse } from '../../api';
import { formatAddress } from '../../core/forms/address-form';
import { Thumbnail } from '../documents/thumbnail';
import { pinnedNoteText } from '../communication/pinned-note';

/**
 * A property as a framed tile of the grid view (requirement 137, decision 375): large picture (or a drawn placeholder
 * with the initials), name, address, buildings and units, the occupancy today and the open tickets. The whole tile is
 * the link to the property.
 */
@Component({
  selector: 'ot-property-tile',
  imports: [MatIconModule, MatTooltipModule, RouterLink, Thumbnail, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let p = property();
    <a
      class="tile"
      [routerLink]="['/properties', p.id]"
      [attr.data-testid]="'property-tile-' + p.id"
      *transloco="let t"
    >
      <div class="picture">
        @if (p.coverDocumentId) {
          <ot-thumbnail [documentId]="p.coverDocumentId" [alt]="p.name" />
        } @else {
          <span class="initials" aria-hidden="true">{{ initials() }}</span>
        }
        @if (p.archived) {
          <span class="badge archived">{{ t('properties.archived') }}</span>
        }
      </div>
      <div class="body">
        <h2 class="name">
          {{ p.name }}
          @if (p.pinnedNotes) {
            <mat-icon
              class="pinned-notes"
              [attr.aria-label]="pinnedNoteText(p, t)"
              [matTooltip]="pinnedNoteText(p, t)"
              [attr.data-testid]="'property-pinned-notes-' + p.id"
              >keep</mat-icon
            >
          }
        </h2>
        <p class="address">{{ formatAddress(p.address) }}</p>
        <p class="counts">
          {{
            t(p.buildingCount === 1 ? 'properties.tile.building' : 'properties.tile.buildings', {
              count: p.buildingCount,
            })
          }}
          ·
          {{
            t(p.unitCount === 1 ? 'properties.tile.unit' : 'properties.tile.units', {
              count: p.unitCount,
            })
          }}
        </p>
        @if (p.unitCount > 0) {
          <div class="occupancy" [attr.data-testid]="'property-tile-occupancy-' + p.id">
            <span>{{
              t('properties.tile.occupied', { occupied: p.occupiedUnits, units: p.unitCount })
            }}</span>
            <span class="bar" aria-hidden="true"><span [style.width.%]="occupancy()"></span></span>
          </div>
        }
        @if (p.openTickets > 0) {
          <span class="tickets" [attr.data-testid]="'property-tile-tickets-' + p.id">
            <mat-icon aria-hidden="true">build</mat-icon>
            {{ t('properties.tile.openTickets', { count: p.openTickets }) }}
          </span>
        }
      </div>
    </a>
  `,
  styles: `
    .pinned-notes {
      color: var(--mat-sys-primary);
      font-size: 20px;
      width: 20px;
      height: 20px;
      vertical-align: middle;
      margin-inline-start: var(--ot-space-1);
    }
    .tile {
      display: flex;
      flex-direction: column;
      height: 100%;
      overflow: hidden;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 16px;
      background: var(--mat-sys-surface-container-lowest);
      color: inherit;
      text-decoration: none;
    }
    .tile:hover {
      border-color: var(--mat-sys-outline);
      box-shadow: var(--mat-sys-level1);
    }
    .tile:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .picture {
      position: relative;
      aspect-ratio: 16 / 10;
      overflow: hidden;
      background: var(--mat-sys-primary-container);
    }
    /* Every picture fills the same 16:10 frame. */
    .picture ot-thumbnail {
      display: block;
      width: 100%;
      height: 100%;
    }
    .picture ot-thumbnail ::ng-deep img {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    .initials {
      display: flex;
      align-items: center;
      justify-content: center;
      height: 100%;
      color: var(--mat-sys-on-primary-container);
      font: var(--mat-sys-display-small);
    }
    .badge {
      position: absolute;
      top: 8px;
      inset-inline-start: 8px;
      padding: 2px var(--ot-space-2);
      border-radius: 8px;
      background: var(--mat-sys-surface);
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-label-medium);
    }
    .body {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      padding: var(--ot-space-3) var(--ot-space-4) var(--ot-space-4);
    }
    .name {
      margin: 0;
      font: var(--mat-sys-title-medium);
      font-weight: 500;
    }
    .address,
    .counts {
      margin: 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    .occupancy {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      margin-top: var(--ot-space-1);
      font: var(--mat-sys-body-small);
    }
    .bar {
      height: 6px;
      border-radius: 3px;
      background: var(--mat-sys-surface-container-highest);
      overflow: hidden;
    }
    .bar span {
      display: block;
      height: 100%;
      background: var(--mat-sys-primary);
    }
    .tickets {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      align-self: flex-start;
      margin-top: var(--ot-space-1);
      padding: 2px var(--ot-space-2);
      border-radius: 8px;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
      font: var(--mat-sys-label-medium);
    }
    .tickets mat-icon {
      font-size: 16px;
      width: 16px;
      height: 16px;
    }
  `,
})
export class PropertyTile {
  readonly property = input.required<PropertySummaryResponse>();

  protected readonly formatAddress = formatAddress;
  protected readonly pinnedNoteText = pinnedNoteText;
  protected readonly initials = computed(() =>
    this.property()
      .name.split(/\s+/)
      .filter((word) => /^[\p{L}\d]/u.test(word))
      .slice(0, 2)
      .map((word) => word[0].toUpperCase())
      .join(''),
  );
  protected readonly occupancy = computed(() => {
    const p = this.property();
    return p.unitCount ? Math.round((100 * p.occupiedUnits) / p.unitCount) : 0;
  });
}
