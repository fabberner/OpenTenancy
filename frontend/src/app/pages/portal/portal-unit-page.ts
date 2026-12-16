import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatCardModule } from '@angular/material/card';
import { MatChipsModule } from '@angular/material/chips';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, getPortalUnit } from '../../api';
import { formatDate, formatDecimal } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

/**
 * A unit in the owner portal (requirement 058, decision 167): master data, the own share, let or vacant and the
 * tickets with their status – no tenant names.
 */
@Component({
  selector: 'ot-portal-unit-page',
  imports: [
    PageHeader,
    EmptyState,
    Notice,
    Status,
    HelpLink,
    MatCardModule,
    MatChipsModule,
    MatProgressBarModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      @if (unit.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (unit.error()) {
        <ot-notice tone="error" role="alert">{{ t('portal.unit.notFound') }}</ot-notice>
      }
      @if (unit.hasValue()) {
        @let u = unit.value();
        <ot-page-header [crumbs]="[{ label: t('portal.owner.title'), link: '/portal/ownership' }]">
          <div class="ot-title">
            <h1 data-testid="portal-unit-title">{{ u.propertyName }} · {{ u.name }}</h1>
            <ot-help-link chapter="portal-owner" anchor="units" />
          </div>
          @if (u.currentOwner) {
            <mat-chip-set>
              @if (u.let) {
                <ot-status tone="success" data-testid="portal-unit-status">{{
                  t('portal.unit.let')
                }}</ot-status>
              } @else {
                <ot-status tone="neutral" data-testid="portal-unit-status">
                  {{
                    u.vacantSince
                      ? t('portal.unit.vacantSince', { date: date(u.vacantSince) })
                      : t('portal.unit.noLease')
                  }}
                </ot-status>
                @if (u.letFrom) {
                  <ot-status tone="info">{{
                    t('portal.unit.letFrom', { date: date(u.letFrom) })
                  }}</ot-status>
                }
              }
            </mat-chip-set>
          }
        </ot-page-header>
        @if (!u.currentOwner) {
          @for (s of u.shares; track $index) {
            @if (s.validTo) {
              <p class="hint">{{ t('portal.unit.formerOwner', { date: date(s.validTo) }) }}</p>
            }
          }
        }
        <mat-card appearance="outlined" class="card">
          <mat-card-content>
            <dl class="facts">
              <dt>{{ t('units.fields.type') }}</dt>
              <dd>{{ t('units.types.' + u.type) }}</dd>
              <dt>{{ t('units.fields.building') }}</dt>
              <dd>{{ u.buildingName }}</dd>
              @if (u.floor) {
                <dt>{{ t('units.fields.floor') }}</dt>
                <dd>{{ u.floor }}</dd>
              }
              @if (u.areaSqm) {
                <dt>{{ t('units.fields.areaSqm') }}</dt>
                <dd>{{ decimal(u.areaSqm, 2) }} m²</dd>
              }
              @if (u.numberOfRooms) {
                <dt>{{ t('units.fields.numberOfRooms') }}</dt>
                <dd>{{ decimal(u.numberOfRooms, 1) }}</dd>
              }
              <dt>{{ t('portal.unit.share') }}</dt>
              <dd data-testid="portal-unit-share">
                @for (s of u.shares; track $index) {
                  {{ s.shareNumerator }}/{{ s.shareDenominator }}
                  @if (s.wholeProperty) {
                    {{ t('portal.unit.wholeProperty') }}
                  }
                  <br />
                }
              </dd>
            </dl>
          </mat-card-content>
        </mat-card>
        @if (u.currentOwner) {
          <h2>{{ t('portal.unit.tickets') }}</h2>
          @if (u.tickets.length === 0) {
            <ot-empty-state [text]="t('portal.unit.noTickets')" />
          } @else {
            <ul class="ot-card-list" data-testid="portal-unit-tickets">
              @for (ticket of u.tickets; track ticket.reference) {
                <li>
                  <div class="ot-list-card">
                    <span class="ot-list-card-body">
                      <span class="ot-list-card-title">{{ ticket.title }}</span>
                      <span class="ot-list-card-meta"
                        >{{ ticket.reference }} · {{ date(ticket.reportedAt) }}</span
                      >
                    </span>
                    <span class="ot-list-card-end"
                      ><ot-status
                        [value]="ticket.status"
                        [hint]="t('portal.ticketStatusHints.' + ticket.status)"
                        >{{ t('tickets.statuses.' + ticket.status) }}</ot-status
                      ></span
                    >
                  </div>
                </li>
              }
            </ul>
          }
        }
        <p class="hint">{{ t('portal.unit.documentsHint') }}</p>
      }
    </ng-container>
  `,
  styles: `
    .card {
      margin: var(--ot-space-4) 0;
    }
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0;
    }
    .facts dd {
      margin: 0;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PortalUnitPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  /** Route parameter, bound via withComponentInputBinding(). */
  readonly id = input.required<string>();

  protected readonly unit = resource({
    params: () => ({ unitId: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalUnit, params),
  });

  protected date(value: string | null | undefined): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected decimal(value: number, digits: number): string {
    return formatDecimal(value, this.transloco.getActiveLang(), digits);
  }
}
