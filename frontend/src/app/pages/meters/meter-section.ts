import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BuildingResponse,
  MeterResponse,
  UnitResponse,
  deleteMeter,
  listMeters,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { MeterDialog, MeterDialogData } from './meter-dialog';
import { MeterReadingsDialog, MeterReadingsDialogData } from './meter-readings-dialog';
import { MeterReplaceDialog } from './meter-replace-dialog';
import { MeterPlace } from './meters';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

/** Meters of the buildings and units of a property with their last reading (requirement 013). */
@Component({
  selector: 'ot-meter-section',
  imports: [
    Notice,
    SectionHeader,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="meter-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('meters.title') }}</h2>
          <ot-help-link chapter="meters" anchor="list" />
        </div>
        @if (canEdit()) {
          <button matButton type="button" data-testid="meter-add" (click)="edit()">
            <mat-icon>add</mat-icon>
            {{ t('meters.add') }}
          </button>
        }
      </ot-section-header>
      @if (meters.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else {
        <table
          mat-table
          class="table"
          [dataSource]="shown()"
          [trackBy]="trackById"
          data-testid="meter-table"
        >
          <ng-container matColumnDef="place">
            <th mat-header-cell *matHeaderCellDef>{{ t('meters.fields.place') }}</th>
            <td mat-cell *matCellDef="let m">{{ m.place }}</td>
          </ng-container>
          <ng-container matColumnDef="meter">
            <th mat-header-cell *matHeaderCellDef>{{ t('meters.fields.meter') }}</th>
            <td mat-cell *matCellDef="let m">
              {{ t('meters.types.' + m.type) }}
              <div class="hint">{{ m.officialId }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="calibration">
            <th mat-header-cell *matHeaderCellDef>{{ t('meters.fields.calibratedUntil') }}</th>
            <td mat-cell *matCellDef="let m">
              @if (m.removedDate) {
                <span class="hint">
                  {{ t('meters.removedOn', { date: formatDate(m.removedDate, lang) }) }}
                </span>
              } @else {
                {{ formatDate(m.calibratedUntil, lang) }}
                @if (m.calibrationExpired) {
                  <mat-icon
                    class="expired"
                    [attr.data-testid]="'meter-expired-' + m.id"
                    [matTooltip]="t('meters.calibrationExpired')"
                    [attr.aria-label]="t('meters.calibrationExpired')"
                  >
                    warning
                  </mat-icon>
                }
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="lastReading">
            <th mat-header-cell *matHeaderCellDef class="number">
              {{ t('meters.fields.lastReading') }}
            </th>
            <td mat-cell *matCellDef="let m" class="number">
              @if (m.lastReadingDate) {
                {{ formatDecimal(m.lastReadingValue, lang, 3) }}
                {{ t('meters.units.' + m.measurementUnit) }}
                <div class="hint">{{ formatDate(m.lastReadingDate, lang) }}</div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let m" class="row-actions">
              <button
                matButton
                type="button"
                [attr.data-testid]="'meter-readings-' + m.id"
                (click)="readings(m)"
              >
                {{ t('meters.readings.action') }}
              </button>
              @if (canEdit() && !m.removedDate) {
                <button
                  matIconButton
                  type="button"
                  [attr.data-testid]="'meter-actions-' + m.id"
                  [attr.aria-label]="t('meters.actions')"
                  [matTooltip]="t('meters.actions')"
                  [matMenuTriggerFor]="menu"
                  [disabled]="busy()"
                >
                  <mat-icon>more_vert</mat-icon>
                </button>
                <mat-menu #menu="matMenu">
                  <button mat-menu-item type="button" data-testid="meter-edit" (click)="edit(m)">
                    <mat-icon>edit</mat-icon>
                    {{ t('common.edit') }}
                  </button>
                  <button
                    mat-menu-item
                    type="button"
                    data-testid="meter-replace"
                    (click)="replace(m)"
                  >
                    <mat-icon>swap_horiz</mat-icon>
                    {{ t('meters.replace.action') }}
                  </button>
                  @if (!m.lastReadingDate) {
                    <button
                      mat-menu-item
                      type="button"
                      data-testid="meter-delete"
                      (click)="remove(m)"
                    >
                      <mat-icon>delete</mat-icon>
                      {{ t('common.delete') }}
                    </button>
                  }
                </mat-menu>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr
            mat-row
            *matRowDef="let m; columns: columns"
            [class.removed]="m.removedDate"
            [attr.data-testid]="'meter-' + m.officialId"
          ></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="columns.length">
              {{ t('meters.empty') }}
            </td>
          </tr>
        </table>
      }
    </section>
  `,
  styles: `
    .removed {
      opacity: 0.6;
    }
    .expired {
      color: var(--mat-sys-error);
      vertical-align: middle;
      font-size: 1.125rem;
      height: 1.125rem;
      width: 1.125rem;
    }
  `,
})
export class MeterSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly buildings = input.required<readonly BuildingResponse[]>();
  readonly units = input.required<readonly UnitResponse[]>();
  /** Master data editors of a property that is not archived: add, change, replace meters. */
  readonly canEdit = input.required<boolean>();
  /** Users who record readings (also accountants) of a property that is not archived. */
  readonly canRecord = input.required<boolean>();
  /** Show only the meters of the given units and buildings (unit page, requirement 058). */
  readonly scoped = input(false);

  protected readonly meters = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listMeters, params),
  });
  /** All meters of the property, or only those at the given places. */
  protected readonly shown = computed<readonly MeterResponse[]>(() => {
    const all = this.meters.hasValue() ? this.meters.value() : [];
    if (!this.scoped()) {
      return all;
    }
    const units = new Set(this.units().map((u) => u.id));
    const buildings = new Set(this.buildings().map((b) => b.id));
    return all.filter((m) =>
      m.unitId == null ? m.buildingId != null && buildings.has(m.buildingId) : units.has(m.unitId),
    );
  });
  protected readonly busy = signal(false);
  protected readonly columns = ['place', 'meter', 'calibration', 'lastReading', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly trackById = (_: number, meter: MeterResponse) => meter.id;

  /** Buildings (if there are several) and units as places for meters. */
  private readonly places = computed<MeterPlace[]>(() => {
    const buildings = this.buildings();
    return [
      ...buildings.map((b) => ({ value: `b${b.id}`, label: b.name })),
      ...this.units().map((u) => ({
        value: `u${u.id}`,
        label:
          buildings.length > 1
            ? `${u.name} (${buildings.find((b) => b.id === u.buildingId)?.name ?? ''})`
            : u.name,
      })),
    ];
  });

  protected async edit(meter?: MeterResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<MeterDialog, MeterDialogData, unknown>(MeterDialog, {
          data: { propertyId: this.propertyId(), places: this.places(), meter },
        })
        .afterClosed(),
    );
    if (result) {
      this.meters.reload();
    }
  }

  protected async readings(meter: MeterResponse): Promise<void> {
    const changed = await firstValueFrom(
      this.dialog
        .open<MeterReadingsDialog, MeterReadingsDialogData, boolean>(MeterReadingsDialog, {
          data: { meter, canRecord: this.canRecord() },
        })
        .afterClosed(),
    );
    if (changed) {
      this.meters.reload();
    }
  }

  protected async replace(meter: MeterResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog.open(MeterReplaceDialog, { data: meter }).afterClosed(),
    );
    if (result) {
      this.meters.reload();
    }
  }

  protected async remove(meter: MeterResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'meters.delete.title',
      messageKey: 'meters.delete.message',
      messageParams: { id: meter.officialId },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteMeter, {
        propertyId: meter.propertyId,
        meterId: meter.id,
        version: meter.version,
      });
      this.meters.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.meters.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
