import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, listContactLeases, listPropertyLeases } from '../../api';
import { formatMoney, formatPeriod } from '../../core/format';
import { LeaseFormData, LeaseFormDialog, LeaseFormResult } from './lease-form-dialog';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/** Whose leases are listed. */
export type LeaseSource =
  | { readonly kind: 'property'; readonly propertyId: number }
  | { readonly kind: 'contact'; readonly contactId: number };

/** Leases of a property or of a contact with links to them (requirement 006). */
@Component({
  selector: 'ot-lease-summary-section',
  imports: [
    Notice,
    Status,
    SectionHeader,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <section class="card" data-testid="lease-section">
        <ot-section-header>
          <h2>{{ t('leases.title') }}</h2>
          @if (canCreate()) {
            <button matButton type="button" data-testid="lease-section-add" (click)="create()">
              <mat-icon>add</mat-icon>
              {{ t('leases.create') }}
            </button>
          }
        </ot-section-header>
        @if (leases.error()) {
          <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
        } @else {
          <table mat-table class="table" [dataSource]="leases.hasValue() ? leases.value() : []">
            <ng-container matColumnDef="tenant">
              <th mat-header-cell *matHeaderCellDef>{{ t('leases.tenants') }}</th>
              <td mat-cell *matCellDef="let l">
                <a [routerLink]="['/leases', l.id]">{{ l.tenantNames.join('; ') || '–' }}</a>
              </td>
            </ng-container>
            <ng-container matColumnDef="property">
              <th mat-header-cell *matHeaderCellDef>{{ t('leases.fields.property') }}</th>
              <td mat-cell *matCellDef="let l">{{ l.propertyName }}</td>
            </ng-container>
            <ng-container matColumnDef="units">
              <th mat-header-cell *matHeaderCellDef>{{ t('leases.fields.units') }}</th>
              <td mat-cell *matCellDef="let l">{{ l.unitNames.join(', ') }}</td>
            </ng-container>
            <ng-container matColumnDef="period">
              <th mat-header-cell *matHeaderCellDef>{{ t('leases.fields.period') }}</th>
              <td mat-cell *matCellDef="let l">{{ formatPeriod(l.startDate, l.endDate, lang) }}</td>
            </ng-container>
            <ng-container matColumnDef="status">
              <th mat-header-cell *matHeaderCellDef>{{ t('leases.fields.status') }}</th>
              <td mat-cell *matCellDef="let l">
                <ot-status [value]="l.status" [hint]="t('leases.statusHints.' + l.status)">
                  {{ t('leases.statuses.' + l.status) }}
                </ot-status>
              </td>
            </ng-container>
            <ng-container matColumnDef="rent">
              <th mat-header-cell *matHeaderCellDef class="number">
                {{ t('leases.fields.rent') }}
              </th>
              <td mat-cell *matCellDef="let l" class="number">
                {{ formatMoney(l.currentRent, lang) }}
              </td>
            </ng-container>
            <tr mat-header-row *matHeaderRowDef="columns()"></tr>
            <tr
              mat-row
              otRowLink
              *matRowDef="let l; columns: columns()"
              [attr.data-testid]="'lease-summary-row-' + l.id"
            ></tr>
            <tr class="mat-row" *matNoDataRow>
              <td class="mat-cell empty" [attr.colspan]="columns().length">
                {{ t('leases.empty') }}
              </td>
            </tr>
          </table>
        }
      </section>
    </ng-container>
  `,
})
export class LeaseSummarySection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  readonly source = input.required<LeaseSource>();
  /** New leases can be created for a property by editors. */
  readonly canCreate = input(false);

  protected readonly leases = resource({
    params: () => this.source(),
    loader: ({ params }) =>
      params.kind === 'property'
        ? this.api.invoke(listPropertyLeases, { propertyId: params.propertyId })
        : this.api.invoke(listContactLeases, { contactId: params.contactId }),
  });
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;

  protected columns(): string[] {
    return this.source().kind === 'property'
      ? ['tenant', 'units', 'period', 'status', 'rent']
      : ['tenant', 'property', 'units', 'period', 'status'];
  }

  protected async create(): Promise<void> {
    const source = this.source();
    const result = await firstValueFrom(
      this.dialog
        .open<LeaseFormDialog, LeaseFormData, LeaseFormResult>(LeaseFormDialog, {
          data: source.kind === 'property' ? { propertyId: source.propertyId } : {},
        })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      void this.router.navigate(['/leases', result.id]);
    }
  }
}
