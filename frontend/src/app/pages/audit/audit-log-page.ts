import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';

import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, AuditEntryResponse, listAuditLog, listAuditLogTables } from '../../api';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { UserOptions } from '../../core/list/user-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { AuditEntry } from './audit-entry';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

type AuditAction = 'INSERT' | 'UPDATE' | 'DELETE';

/** The audit log of the organization for administrators (requirement 025, decision 84). */
@Component({
  selector: 'ot-audit-log-page',
  imports: [
    PageHeader,
    EmptyState,
    PaginatorVisibility,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    TranslocoDirective,
    AuditEntry,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('audit.title') }}</h1>
          <ot-help-link chapter="audit-log" anchor="list" />
        </div>
      </ot-page-header>
      <p class="hint">{{ t('audit.hint') }}</p>
      <ot-list-toolbar
        [list]="list"
        [searchLabel]="t('audit.searchRecord')"
        searchTestId="audit-search-record"
      >
        <ot-period-chip [list]="list" [label]="t('audit.filters.period')" testId="audit-period" />
        <ot-filter-chip
          [list]="list"
          name="userId"
          [label]="t('audit.filters.user')"
          [options]="users.options()"
          testId="audit-user"
        />
        <ot-filter-chip
          [list]="list"
          name="table"
          [label]="t('audit.filters.table')"
          [options]="tableOptions()"
          testId="audit-table"
        />
        <ot-filter-chip
          [list]="list"
          name="action"
          [label]="t('audit.filters.action')"
          [options]="actionOptions()"
          testId="audit-action"
        />
      </ot-list-toolbar>
      @if (list.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      <div data-testid="audit-entries">
        @for (e of list.items(); track e.id) {
          <ot-audit-entry class="entry" [entry]="e" (undone)="list.reload()" />
        } @empty {
          <ot-empty-state [text]="t('audit.empty')" />
        }
      </div>
      <mat-paginator
        [length]="list.totalItems()"
        [pageIndex]="list.pageIndex()"
        [pageSize]="list.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="list.onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .header,
    .filters {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-3);
    }
    .spacer {
      flex: 1;
    }
    /* The entries on the card surface like every list (decision 560, found by the walk of requirement 197). */
    [data-testid='audit-entries'] {
      padding: 0 var(--ot-space-4);
      background: var(--mat-sys-surface-container-lowest);
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 16px;
    }
    [data-testid='audit-entries']:empty {
      display: none;
    }
    .entry {
      display: block;
      padding: var(--ot-space-2) 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
    }
    .entry:last-child {
      border-bottom: none;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class AuditLogPage {
  private readonly api = inject(Api);

  protected readonly actions = ['INSERT', 'UPDATE', 'DELETE', 'UNDO'] as const;
  private readonly transloco = inject(TranslocoService);
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly tables = resource({ loader: () => this.api.invoke(listAuditLogTables) });
  protected readonly users = inject(UserOptions);
  protected readonly list = new PagedList<AuditEntryResponse>(
    // The search finds an object by its ID (requirement 221); other text filters nothing.
    ({ filters, q, ...query }) =>
      this.api.invoke(listAuditLog, {
        ...query,
        recordId: optionalId(q?.trim()),
        userId: optionalId(single(filters?.['userId'])),
        from: single(filters?.['from']),
        to: single(filters?.['to']),
        table: single(filters?.['table']),
        action: single(filters?.['action']) as AuditAction | undefined,
      }),
    undefined,
    {
      filters: ['from', 'to', 'table', 'action', 'userId'],
      url: true,
      allowed: { action: this.actions },
    },
  );
  protected readonly tableOptions = translatedOptions(
    this.transloco,
    () => (this.tables.hasValue() ? this.tables.value() : []),
    'audit.tables.',
  );
  protected readonly actionOptions = translatedOptions(
    this.transloco,
    this.actions,
    'audit.actions.',
  );
}
