import {
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  computed,
  inject,
  resource,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, search, searchPortal } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { RecentRecords } from '../../core/search/recent-records';
import {
  PortalSearchKind,
  SEARCH_ICONS,
  SEARCH_KINDS,
  SearchKind,
  portalSearchLink,
  searchLink,
} from '../../core/search/search-links';
import { Highlight, Passage } from '../../core/search/highlight';
import { LetterActions } from '../letters/letter-actions.service';
import { TicketActions } from '../tickets/ticket-actions.service';
import { EmptyState } from '../../core/layout/empty-state';

export interface SearchDialogData {
  /** The small search of the portals over the own documents, requests and damage reports (decision 377). */
  readonly portal: boolean;
}

/** One row of the panel: a hit, a recently opened record or an action. */
interface Row {
  readonly id: string;
  readonly kind: SearchKind | PortalSearchKind;
  readonly label: string;
  readonly detail?: string;
  /** Documents found by their text: the passage with the words found (requirement 167). */
  readonly passage?: string;
  readonly badge?: string;
  readonly archived?: boolean;
  readonly link?: string;
  readonly icon: string;
  readonly run?: () => void;
}

interface RowGroup {
  readonly key: string;
  readonly title: string;
  readonly total?: number;
  readonly rows: readonly Row[];
}

type Filter = 'ALL' | SearchKind;

const FILTERS: readonly Filter[] = ['ALL', ...SEARCH_KINDS];
const PORTAL_ICONS: Readonly<Record<PortalSearchKind, string>> = {
  DOCUMENT: 'draft',
  REQUEST: 'inbox',
  TICKET: 'build',
};
const MIN_LENGTH = 2;
const PAUSE_MS = 200;

/**
 * The search panel (requirement 141): one field, hits grouped by kind as the user types, filter chips, the keyboard
 * (↑/↓, Enter, Ctrl/Cmd+Enter for a new tab, Esc), actions for the best hit and the recently opened records. Opened
 * from the header field or with "/"; full screen on phones.
 */
@Component({
  selector: 'ot-search-dialog',
  imports: [
    EmptyState,
    Highlight,
    Passage,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    MatTooltipModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <div class="field">
        <button
          matIconButton
          type="button"
          class="close"
          mat-dialog-close
          data-testid="search-close"
          [aria-label]="t('search.close')"
          [matTooltip]="t('search.close')"
        >
          <mat-icon>arrow_back</mat-icon>
        </button>
        <mat-icon class="lens" aria-hidden="true">search</mat-icon>
        <input
          #field
          type="search"
          role="combobox"
          aria-autocomplete="list"
          aria-controls="ot-search-results"
          [attr.aria-expanded]="rows().length > 0"
          [attr.aria-activedescendant]="activeRow()?.id ?? null"
          [attr.aria-label]="t(data.portal ? 'search.portalPlaceholder' : 'search.placeholder')"
          [placeholder]="t(data.portal ? 'search.portalPlaceholder' : 'search.placeholder')"
          autocomplete="off"
          spellcheck="false"
          data-testid="search-input"
          [value]="query()"
          (input)="type($any($event.target).value)"
          (keydown)="key($event)"
        />
        <kbd class="esc" aria-hidden="true">Esc</kbd>
      </div>
      @if (!data.portal) {
        <div class="filters" role="group" [attr.aria-label]="t('search.filter')">
          @for (f of filters; track f) {
            <button
              type="button"
              class="chip"
              [class.on]="filter() === f"
              [attr.aria-pressed]="filter() === f"
              [attr.data-testid]="'search-filter-' + f"
              (click)="setFilter(f)"
            >
              {{ t(f === 'ALL' ? 'search.all' : 'search.kinds.' + f) }}
            </button>
          }
        </div>
      }
      @if (results.isLoading()) {
        <mat-progress-bar mode="indeterminate" class="loading" />
      } @else {
        <div class="loading"></div>
      }
      <div class="sr-only" aria-live="polite" data-testid="search-count">
        @if (searching()) {
          @if (!results.isLoading()) {
            {{ t('search.count', { count: hitCount() }) }}
          }
        }
      </div>
      <div
        class="results"
        id="ot-search-results"
        role="listbox"
        [attr.aria-label]="t('search.results')"
      >
        @for (group of groups(); track group.key) {
          <div role="group" [attr.aria-labelledby]="'ot-search-group-' + group.key">
            <div class="group-title" [id]="'ot-search-group-' + group.key">
              <span>{{ group.title }}</span>
              @if (group.total !== undefined) {
                <span class="total">{{ group.total }}</span>
              }
            </div>
            @for (row of group.rows; track row.id) {
              <div
                role="option"
                class="row"
                [id]="row.id"
                [class.active]="activeRow()?.id === row.id"
                [attr.aria-selected]="activeRow()?.id === row.id"
                [attr.data-testid]="'search-row-' + row.id"
                tabindex="-1"
                (click)="choose(row, $event.ctrlKey || $event.metaKey)"
                (keydown.enter)="choose(row, false)"
                (mousemove)="hover(row)"
              >
                <span class="icon" [class.action]="!!row.run"
                  ><mat-icon aria-hidden="true">{{ row.icon }}</mat-icon></span
                >
                <span class="text">
                  <span
                    class="label"
                    [otHighlight]="row.label"
                    [otHighlightQuery]="marked()"
                  ></span>
                  @if (row.detail) {
                    <span class="detail">{{ row.detail }}</span>
                  }
                  @if (row.passage) {
                    <span
                      class="passage"
                      [otPassage]="row.passage"
                      [attr.data-testid]="'search-passage-' + row.id"
                    ></span>
                  }
                </span>
                @if (row.archived) {
                  <span class="badge archived">{{ t('search.archived') }}</span>
                } @else if (row.badge) {
                  <span class="badge">{{ row.badge }}</span>
                }
              </div>
            }
          </div>
        }
        @if (searching() && !results.isLoading() && hitCount() === 0 && !results.error()) {
          <ot-empty-state
            [text]="t('search.nothing', { query: query().trim() })"
            data-testid="search-nothing"
          />
        }
        @if (results.error()) {
          <p class="nothing" role="alert">{{ t('search.error') }}</p>
        }
        @if (!searching() && groups().length === 0) {
          <p class="nothing">
            {{ t(data.portal ? 'search.portalHint' : 'search.hint') }}
          </p>
        }
      </div>
      <div class="footer">
        <span class="keys" aria-hidden="true">
          <span><kbd>↑</kbd><kbd>↓</kbd> {{ t('search.keys.select') }}</span>
          <span><kbd>↵</kbd> {{ t('search.keys.open') }}</span>
          <span
            ><kbd>{{ mac ? '⌘' : 'Ctrl' }}</kbd
            ><kbd>↵</kbd> {{ t('search.keys.newTab') }}</span
          >
        </span>
        @if (!data.portal && searching() && hitCount() > 0) {
          <a
            class="all"
            data-testid="search-show-all"
            [routerLink]="['/search']"
            [queryParams]="{ q: query().trim(), kind: filter() === 'ALL' ? null : filter() }"
            (click)="ref.close()"
            >{{ t('search.showAll', { count: hitCount() }) }}</a
          >
        }
      </div>
    </ng-container>
  `,
  styleUrl: './search-dialog.scss',
})
export class SearchDialog {
  protected readonly data = inject<SearchDialogData>(MAT_DIALOG_DATA);
  protected readonly ref = inject<MatDialogRef<SearchDialog>>(MatDialogRef);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly currentUser = inject(CurrentUserService);
  private readonly recent = inject(RecentRecords);
  private readonly tickets = inject(TicketActions);
  private readonly letters = inject(LetterActions);
  private readonly field = viewChild.required<ElementRef<HTMLInputElement>>('field');

  protected readonly filters = FILTERS;
  protected readonly mac = /Mac|iPhone|iPad/.test(globalThis.navigator?.platform ?? '');
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('ALL');
  private readonly active = signal(0);

  protected readonly searching = computed(() => this.query().trim().length >= MIN_LENGTH);
  protected readonly marked = computed(() => (this.searching() ? this.query().trim() : ''));

  protected readonly results = resource({
    params: () =>
      this.searching() ? { q: this.query().trim(), filter: this.filter() } : undefined,
    loader: async ({ params, abortSignal }) => {
      await pause(PAUSE_MS, abortSignal);
      if (this.data.portal) {
        const groups = await this.api.invoke(searchPortal, { q: params.q });
        return groups.map((g) => ({
          key: g.kind,
          title: this.transloco.translate('search.portalKinds.' + g.kind),
          total: g.total,
          rows: g.hits.map<Row>((h) => ({
            id: `${g.kind}-${h.id}`,
            kind: h.kind,
            label: h.label ?? this.transloco.translate('requests.types.' + h.type),
            detail: h.detail,
            passage: h.passage,
            badge: this.status(h.kind, h.status),
            link: portalSearchLink(h),
            icon: PORTAL_ICONS[h.kind],
          })),
        }));
      }
      const groups = await this.api.invoke(search, {
        q: params.q,
        ...(params.filter === 'ALL' ? {} : { kinds: [params.filter] }),
      });
      return groups.map((g) => ({
        key: g.kind,
        title: this.transloco.translate('search.kinds.' + g.kind),
        total: g.total,
        rows: g.hits.map<Row>((h) => ({
          id: `${g.kind}-${h.id}`,
          kind: h.kind,
          label:
            h.kind === 'REQUEST'
              ? [this.transloco.translate('requests.types.' + h.type), h.label]
                  .filter(Boolean)
                  .join(' · ')
              : h.label,
          detail: h.detail,
          passage: h.passage,
          archived: h.archived,
          badge: this.status(h.kind, h.status, h.type),
          link: searchLink(h),
          icon: SEARCH_ICONS[h.kind],
        })),
      }));
    },
  });

  protected readonly hitCount = computed(() =>
    this.results.hasValue() ? this.results.value().reduce((sum, g) => sum + (g.total ?? 0), 0) : 0,
  );

  protected readonly groups = computed<readonly RowGroup[]>(() => {
    if (!this.searching()) {
      if (this.data.portal) {
        return [];
      }
      const recent = this.recent.list();
      return recent.length
        ? [
            {
              key: 'recent',
              title: this.transloco.translate('search.recent'),
              rows: recent.map((r) => ({
                id: `recent-${r.kind}-${r.id}`,
                kind: r.kind,
                label: r.label,
                detail: this.transloco.translate('search.kind.' + r.kind),
                link: r.link,
                icon: SEARCH_ICONS[r.kind],
              })),
            },
          ]
        : [];
    }
    if (!this.results.hasValue()) {
      return [];
    }
    const groups: RowGroup[] = [...this.results.value()];
    const actions = this.actions(groups[0]?.rows[0]);
    if (actions.length) {
      groups.push({
        key: 'actions',
        title: this.transloco.translate('search.actions'),
        rows: actions,
      });
    }
    return groups;
  });

  protected readonly rows = computed(() => this.groups().flatMap((g) => g.rows));
  protected readonly activeRow = computed<Row | undefined>(() => this.rows()[this.active()]);

  protected type(value: string): void {
    this.query.set(value);
    this.active.set(0);
  }

  protected setFilter(filter: Filter): void {
    this.filter.set(filter);
    this.active.set(0);
    this.field().nativeElement.focus();
  }

  protected hover(row: Row): void {
    const index = this.rows().indexOf(row);
    if (index >= 0 && index !== this.active()) {
      this.active.set(index);
    }
  }

  protected key(event: KeyboardEvent): void {
    const count = this.rows().length;
    switch (event.key) {
      case 'ArrowDown':
        event.preventDefault();
        if (count) {
          this.active.set((this.active() + 1) % count);
          this.reveal();
        }
        break;
      case 'ArrowUp':
        event.preventDefault();
        if (count) {
          this.active.set((this.active() - 1 + count) % count);
          this.reveal();
        }
        break;
      case 'Enter': {
        const row = this.activeRow();
        if (row) {
          event.preventDefault();
          this.choose(row, event.ctrlKey || event.metaKey);
        }
        break;
      }
    }
  }

  protected choose(row: Row, newTab: boolean): void {
    if (row.run) {
      this.ref.close();
      row.run();
      return;
    }
    if (!row.link) {
      return;
    }
    if (newTab) {
      globalThis.open(row.link, '_blank', 'noopener');
      return;
    }
    if (!this.data.portal && row.kind !== 'DOCUMENT') {
      this.recent.visited({
        kind: row.kind as SearchKind,
        id: Number(row.id.split('-').pop()),
        label: row.label,
        link: row.link,
      });
    }
    this.ref.close();
    void this.router.navigateByUrl(row.link);
  }

  /** What the user can do with the best hit (requirement 141, step 5): only what the role allows. */
  private actions(best: Row | undefined): Row[] {
    if (!best || this.data.portal) {
      return [];
    }
    const id = Number(best.id.split('-').pop());
    const name = best.label;
    const t = (key: string) => this.transloco.translate(key, { name });
    const actions: Row[] = [];
    if (best.kind === 'PROPERTY' && this.currentUser.canEditMasterData()) {
      actions.push({
        id: 'action-ticket',
        kind: best.kind,
        label: t('search.action.ticket'),
        icon: 'add',
        run: () => void this.newTicket(id),
      });
    }
    if ((best.kind === 'CONTACT' || best.kind === 'LEASE') && this.currentUser.canWriteLetters()) {
      actions.push({
        id: 'action-letter',
        kind: best.kind,
        label: t('search.action.letter'),
        icon: 'edit_note',
        run: () =>
          void this.letters.write(best.kind === 'CONTACT' ? { contactId: id } : { leaseId: id }),
      });
    }
    return actions;
  }

  private async newTicket(propertyId: number): Promise<void> {
    const result = await this.tickets.edit({ propertyId });
    if (result && result !== 'reload') {
      void this.router.navigate(['/tickets', result.id]);
    }
  }

  private status(kind: string, status?: string, type?: string): string | undefined {
    if (status && kind === 'TICKET') {
      return this.transloco.translate('tickets.statuses.' + status);
    }
    if (status && kind === 'REQUEST') {
      return this.transloco.translate('requests.statuses.' + status);
    }
    if (type && kind === 'DOCUMENT') {
      return this.transloco.translate('documents.categories.' + type);
    }
    return undefined;
  }

  private reveal(): void {
    queueMicrotask(() => {
      const id = this.activeRow()?.id;
      if (id) {
        globalThis.document?.getElementById(id)?.scrollIntoView?.({ block: 'nearest' });
      }
    });
  }
}

function pause(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => {
      clearTimeout(timer);
      reject(signal.reason);
    });
  });
}
