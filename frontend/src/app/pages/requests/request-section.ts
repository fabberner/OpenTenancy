import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { displayStatus } from './requests';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listRequests } from '../../api';
import { formatInstantDate } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { SectionHeader } from '../../core/layout/section-header';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';

/** Whose requests are listed: a lease or a contact. */
export type RequestSource = { readonly leaseId: number } | { readonly contactId: number };

const SECTION_SIZE = 20;

/** Requests from the portal of a lease or a contact, newest first (requirement 059). */
@Component({
  selector: 'ot-request-section',
  imports: [
    Notice,
    Status,
    SectionHeader,
    HelpLink,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-detail-page.scss'],
  template: `
    <section class="card" data-testid="request-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('requests.title') }}</h2>
          <ot-help-link chapter="requests" anchor="list" />
        </div>
      </ot-section-header>
      @if (requests.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else {
        <table
          mat-table
          class="table"
          [dataSource]="requests.hasValue() ? requests.value().items : []"
        >
          <ng-container matColumnDef="type">
            <th mat-header-cell *matHeaderCellDef>{{ t('requests.fields.type') }}</th>
            <td mat-cell *matCellDef="let r">
              <a [routerLink]="['/requests', r.id]">{{ t('requests.types.' + r.type) }}</a>
              <div class="hint">{{ r.contactName }}</div>
            </td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('requests.fields.status') }}</th>
            <td mat-cell *matCellDef="let r">
              @let shown = displayStatus(r.status, r.openTasks);
              <ot-status [value]="shown" [hint]="t('requests.statusHints.' + shown)">
                {{ t('requests.statuses.' + shown) }}
              </ot-status>
            </td>
          </ng-container>
          <ng-container matColumnDef="submittedAt">
            <th mat-header-cell *matHeaderCellDef>{{ t('requests.fields.submittedAt') }}</th>
            <td mat-cell *matCellDef="let r">{{ formatInstantDate(r.submittedAt, lang) }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row otRowLink *matRowDef="let r; columns: columns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="columns.length">
              {{ t('requests.emptySection') }}
            </td>
          </tr>
        </table>
      }
    </section>
  `,
})
export class RequestSection {
  protected readonly displayStatus = displayStatus;
  private readonly api = inject(Api);

  readonly source = input.required<RequestSource>();

  protected readonly requests = resource({
    params: () => this.source(),
    loader: ({ params }) => this.api.invoke(listRequests, { ...params, size: SECTION_SIZE }),
  });
  protected readonly columns = ['type', 'status', 'submittedAt'];
  protected readonly formatInstantDate = formatInstantDate;
}
