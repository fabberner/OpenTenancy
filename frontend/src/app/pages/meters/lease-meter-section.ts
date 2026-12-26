import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, LeaseResponse, listLeaseMeters } from '../../api';
import { formatDate, formatDecimal } from '../../core/format';
import { LeaseMeterReadingsDialog, LeaseMeterReadingsData } from './lease-meter-readings-dialog';
import { SectionHeader } from '../../core/layout/section-header';

/** Meters of the leased units with their last reading; move-in and move-out readings (requirement 013). */
@Component({
  selector: 'ot-lease-meter-section',
  imports: [SectionHeader, MatButtonModule, MatIconModule, MatTableModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="lease-meter-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <h2>{{ t('meters.title') }}</h2>
        @if (canRecord() && meters.hasValue() && meters.value().length) {
          <button
            matButton
            type="button"
            data-testid="lease-readings-add"
            [disabled]="!meters.hasValue()"
            (click)="record()"
          >
            <mat-icon>speed</mat-icon>
            {{ t('meters.lease.record') }}
          </button>
        }
      </ot-section-header>
      <table
        mat-table
        class="table"
        [dataSource]="meters.hasValue() ? meters.value() : []"
        data-testid="lease-meter-table"
      >
        <ng-container matColumnDef="meter">
          <th mat-header-cell *matHeaderCellDef>{{ t('meters.fields.meter') }}</th>
          <td mat-cell *matCellDef="let m">
            {{ t('meters.types.' + m.type) }} · {{ m.place }}
            <div class="hint">{{ m.officialId }}</div>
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
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr mat-row *matRowDef="let m; columns: columns"></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('meters.lease.empty') }}
          </td>
        </tr>
      </table>
    </section>
  `,
})
export class LeaseMeterSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);

  readonly lease = input.required<LeaseResponse>();
  readonly canRecord = input.required<boolean>();

  protected readonly meters = resource({
    params: () => ({ leaseId: this.lease().id }),
    loader: ({ params }) => this.api.invoke(listLeaseMeters, params),
  });
  protected readonly columns = ['meter', 'lastReading'];
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;

  protected async record(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<LeaseMeterReadingsDialog, LeaseMeterReadingsData, unknown>(LeaseMeterReadingsDialog, {
          data: { lease: this.lease(), meters: this.meters.hasValue() ? this.meters.value() : [] },
        })
        .afterClosed(),
    );
    if (result) {
      this.meters.reload();
    }
  }
}
