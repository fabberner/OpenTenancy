import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  BulkRunItemResponse,
  getBulkRun,
  getBulkRunDocument,
  listBulkRunItems,
  retryBulkRunItem,
  stopBulkRun,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { saveFile } from '../../core/files/save-file';
import { formatDateTime } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { PAGE_SIZE_OPTIONS, PagedList } from '../../core/list/paged-list';
import { DOCUMENT_KINDS, bulkCode, bulkDetails, bulkLink } from './bulk';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

/** While a run is queued or running, its progress is polled every two seconds. */
const POLL_MILLIS = 2000;

/** A bulk run with progress and the result per item; stop, retry of failed items, letters (requirement 026). */
@Component({
  selector: 'ot-bulk-run-page',
  imports: [
    PageHeader,
    Status,
    PaginatorVisibility,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  styles: `
    .progress {
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
  `,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (run.hasValue()) {
        @let r = run.value();
        <ot-page-header
          [crumbs]="[{ label: t('bulk.title'), link: '/bulk-runs', testId: 'back-to-bulk-runs' }]"
        >
          <div class="ot-title">
            <h1>{{ t('bulk.kinds.' + r.kind) }}</h1>
          </div>
          <ng-container ngProjectAs="[pageHeaderActions]">
            @if (documentAvailable()) {
              <button matButton type="button" data-testid="bulk-document" (click)="document()">
                <mat-icon>print</mat-icon>
                {{ t('bulk.document') }}
              </button>
            }
            @if (active() && currentUser.canRunBulk()) {
              <button
                matButton
                type="button"
                data-testid="bulk-stop"
                [disabled]="busy()"
                (click)="stop()"
              >
                <mat-icon>stop</mat-icon>
                {{ t('bulk.stop') }}
              </button>
            }
          </ng-container>
        </ot-page-header>
        <p>
          <span data-testid="bulk-status">{{ t('bulk.runStatuses.' + r.status) }}</span>
          · {{ formatDateTime(r.startedAt, lang) }} · {{ r.startedByName }}
        </p>
        <p data-testid="bulk-counts">{{ t('bulk.counts', r.counts) }}</p>
        @if (r.letters.de + r.letters.en > 0) {
          <p data-testid="bulk-letters">
            {{ t('bulk.letterLanguages', { german: r.letters.de, english: r.letters.en }) }}
          </p>
        }
        <mat-progress-bar
          class="progress"
          [mode]="r.status === 'QUEUED' ? 'indeterminate' : 'determinate'"
          [value]="progress()"
        />
      }
      <table mat-table class="table" [dataSource]="items.items()" data-testid="bulk-items">
        <ng-container matColumnDef="label">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.item') }}</th>
          <td mat-cell *matCellDef="let i">
            @if (link(i); as l) {
              <a [routerLink]="l">{{ i.label }}</a>
            } @else {
              {{ i.label }}
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.status') }}</th>
          <td mat-cell *matCellDef="let i">
            <ot-status [value]="i.status" [hint]="t('bulk.statusHints.' + i.status)">{{
              t('bulk.statuses.' + i.status)
            }}</ot-status>
          </td>
        </ng-container>
        <ng-container matColumnDef="result">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.result') }}</th>
          <td mat-cell *matCellDef="let i">
            @if (i.resultCode) {
              <div>{{ bulkCode(i.resultCode, t) }}</div>
            }
            <div class="hint">{{ bulkDetails(i, t, lang) }}</div>
          </td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let i" class="row-actions">
            @if (i.status === 'FAILED' && currentUser.canRunBulk()) {
              <button
                matButton
                type="button"
                [attr.data-testid]="'bulk-retry-' + i.id"
                [disabled]="busy()"
                (click)="retry(i)"
              >
                {{ t('bulk.retry') }}
              </button>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let i; columns: columns"
          [attr.data-testid]="'bulk-item-' + i.id"
        ></tr>
      </table>
      <mat-paginator
        [length]="items.totalItems()"
        [pageIndex]="items.pageIndex()"
        [pageSize]="items.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="items.onPage($event)"
      />
    </ng-container>
  `,
})
export class BulkRunPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  readonly id = input.required<string>();
  private readonly runId = computed(() => Number(this.id()));

  protected readonly busy = signal(false);
  protected readonly run = resource({
    params: () => ({ id: this.runId() }),
    loader: ({ params }) => this.api.invoke(getBulkRun, params),
  });
  protected readonly items = new PagedList<BulkRunItemResponse, { id: number }>(
    (query) => this.api.invoke(listBulkRunItems, query),
    () => ({ id: this.runId() }),
  );
  protected readonly active = computed(
    () =>
      this.run.hasValue() &&
      (this.run.value().status === 'QUEUED' || this.run.value().status === 'RUNNING'),
  );
  protected readonly progress = computed(() => {
    if (!this.run.hasValue()) {
      return 0;
    }
    const c = this.run.value().counts;
    return c.total ? ((c.total - c.pending) * 100) / c.total : 100;
  });
  protected readonly documentAvailable = computed(
    () =>
      this.run.hasValue() &&
      DOCUMENT_KINDS.includes(this.run.value().kind) &&
      this.run.value().parameters['channel'] !== 'EMAIL' &&
      this.run.value().counts.done > 0,
  );
  protected readonly columns = ['label', 'status', 'result', 'actions'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDateTime = formatDateTime;
  protected readonly bulkCode = bulkCode;
  protected readonly bulkDetails = bulkDetails;
  protected readonly link = bulkLink;

  constructor() {
    const timer = setInterval(() => {
      if (this.active()) {
        this.refresh();
      }
    }, POLL_MILLIS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
    // When the run has finished, the items show their final result.
    let wasActive = false;
    effect(() => {
      const isActive = this.active();
      if (wasActive && !isActive) {
        this.items.reload();
      }
      wasActive = isActive;
    });
  }

  protected async stop(): Promise<void> {
    await this.act(() => this.api.invoke(stopBulkRun, { id: this.runId() }));
  }

  protected async retry(item: BulkRunItemResponse): Promise<void> {
    await this.act(() => this.api.invoke(retryBulkRunItem, { id: this.runId(), itemId: item.id }));
  }

  protected async document(): Promise<void> {
    const content = await this.api.invoke(getBulkRunDocument, { id: this.runId() });
    saveFile(new Blob([content], { type: 'application/pdf' }), 'letters.pdf');
  }

  private refresh(): void {
    this.run.reload();
    this.items.reload();
  }

  private async act(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.refresh());
    } finally {
      this.busy.set(false);
      this.refresh();
    }
  }
}
