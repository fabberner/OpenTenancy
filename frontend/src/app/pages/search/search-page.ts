import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, SearchGroupResponse, SearchHitResponse, search } from '../../api';
import { EmptyState } from '../../core/layout/empty-state';
import { Highlight, Passage } from '../../core/search/highlight';
import { SEARCH_ICONS, SEARCH_KINDS, SearchKind, searchLink } from '../../core/search/search-links';
import { HelpLink } from '../../help/help-link';
import { PageHeader } from '../../core/layout/page-header';

const FIRST = 10;
const STEP = 20;
/** The most hits of one kind the server returns; beyond that the user narrows the search. */
const MOST = 50;

/** All results of the search, grouped by kind with "Show more" per group (requirement 141, step 4). */
@Component({
  selector: 'ot-search-page',
  imports: [
    PageHeader,
    EmptyState,
    Highlight,
    HelpLink,
    Passage,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('search.title') }}</h1>
          <ot-help-link chapter="search" anchor="results" />
        </div>
      </ot-page-header>
      <form
        class="query"
        role="search"
        data-unsaved-ignore
        (submit)="$event.preventDefault(); apply(box.value)"
      >
        <mat-form-field subscriptSizing="dynamic">
          <mat-icon matPrefix>search</mat-icon>
          <mat-label>{{ t('search.placeholder') }}</mat-label>
          <input #box matInput type="search" data-testid="search-page-input" [value]="query()" />
        </mat-form-field>
        <button matButton="filled" type="submit">{{ t('search.submit') }}</button>
      </form>
      <div class="filters" role="group" [attr.aria-label]="t('search.filter')">
        @for (k of filters; track k) {
          <a
            class="chip"
            [class.on]="(kind() ?? 'ALL') === k"
            [attr.aria-current]="(kind() ?? 'ALL') === k ? 'true' : null"
            [routerLink]="[]"
            [queryParams]="{ q: query(), kind: k === 'ALL' ? null : k }"
            [attr.data-testid]="'search-page-filter-' + k"
            >{{ t(k === 'ALL' ? 'search.all' : 'search.kinds.' + k) }}</a
          >
        }
      </div>
      @if (results.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (results.hasValue()) {
        @for (group of results.value(); track group.kind) {
          <section class="group" [attr.data-testid]="'search-page-group-' + group.kind">
            <h2>
              {{ t('search.kinds.' + group.kind) }} <span class="total">{{ group.total }}</span>
            </h2>
            <ul>
              @for (hit of group.hits; track hit.id) {
                <li>
                  <a class="hit" [routerLink]="link(hit)">
                    <mat-icon aria-hidden="true">{{ icons[hit.kind] }}</mat-icon>
                    <span class="text">
                      <span
                        class="label"
                        [otHighlight]="label(hit)"
                        [otHighlightQuery]="query()"
                      ></span>
                      @if (hit.detail) {
                        <span class="detail">{{ hit.detail }}</span>
                      }
                      @if (hit.passage) {
                        <span
                          class="passage"
                          [otPassage]="hit.passage"
                          [attr.data-testid]="'search-page-passage-' + hit.id"
                        ></span>
                      }
                    </span>
                    @if (hit.archived) {
                      <span class="badge">{{ t('search.archived') }}</span>
                    }
                  </a>
                </li>
              }
            </ul>
            @if (group.hits.length < group.total) {
              @if (group.hits.length < most) {
                <button
                  matButton
                  type="button"
                  [attr.data-testid]="'search-page-more-' + group.kind"
                  (click)="more(group.kind)"
                >
                  {{ t('search.more', { count: group.total - group.hits.length }) }}
                </button>
              } @else {
                <p class="hint">{{ t('search.narrow') }}</p>
              }
            }
          </section>
        } @empty {
          <ot-empty-state icon="search_off" [text]="t('search.nothing', { query: query() })" />
        }
      }
      @if (!query()) {
        <ot-empty-state icon="search" [text]="t('search.hint')" />
      }
    </ng-container>
  `,
  styles: `
    .query {
      display: flex;
      gap: var(--ot-space-3);
      align-items: center;
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-3);
    }
    .query mat-form-field {
      flex: 1 1 20rem;
      max-width: 40rem;
    }
    .filters {
      display: flex;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-4);
    }
    .chip {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 8px;
      padding: 0.35rem var(--ot-space-3);
      font: var(--mat-sys-label-large);
      color: var(--mat-sys-on-surface-variant);
      text-decoration: none;
    }
    .chip.on {
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      border-color: transparent;
    }
    .group {
      margin-bottom: var(--ot-space-5);
      max-width: 60rem;
    }
    h2 {
      font: var(--mat-sys-title-medium);
      margin: 0 0 var(--ot-space-1);
    }
    .total {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    .hit {
      display: flex;
      gap: var(--ot-space-3);
      align-items: center;
      padding: var(--ot-space-2) var(--ot-space-3);
      border-radius: 8px;
      color: inherit;
      text-decoration: none;
      min-height: 48px;
    }
    .hit:hover,
    .hit:focus-visible {
      background: var(--mat-sys-surface-container-high);
    }
    .hit mat-icon {
      color: var(--mat-sys-primary);
    }
    .text {
      display: flex;
      flex-direction: column;
      min-width: 0;
      flex: 1;
      /* Long file names without spaces wrap instead of widening the page on phones. */
      overflow-wrap: anywhere;
    }
    .detail,
    .passage {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
    .badge {
      font: var(--mat-sys-label-small);
      padding: 2px var(--ot-space-2);
      border-radius: 999px;
      background: var(--mat-sys-tertiary-container);
      color: var(--mat-sys-on-tertiary-container);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      padding-left: var(--ot-space-3);
    }
  `,
})
export class SearchPage {
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly transloco = inject(TranslocoService);
  private readonly params = toSignal(inject(ActivatedRoute).queryParamMap, { requireSync: true });

  protected readonly filters: readonly ('ALL' | SearchKind)[] = ['ALL', ...SEARCH_KINDS];
  protected readonly icons = SEARCH_ICONS;
  protected readonly most = MOST;
  protected readonly query = computed(() => (this.params().get('q') ?? '').trim());
  protected readonly kind = computed(() => {
    const kind = this.params().get('kind') as SearchKind | null;
    return kind && SEARCH_KINDS.includes(kind) ? kind : null;
  });
  /** Hits shown per kind; "Show more" raises one. */
  private readonly limits = signal<Partial<Record<SearchKind, number>>>({});

  protected readonly results = resource({
    params: () =>
      this.query().length >= 2
        ? { q: this.query(), kind: this.kind(), limits: this.limits() }
        : undefined,
    loader: async ({ params }) => {
      const kinds = params.kind ? [params.kind] : [...SEARCH_KINDS];
      const first = params.kind ? STEP : FIRST;
      const raised = kinds.filter((k) => (params.limits[k] ?? first) !== first);
      const others = kinds.filter((k) => !raised.includes(k));
      const calls: Promise<SearchGroupResponse[]>[] = [];
      if (others.length) {
        calls.push(this.api.invoke(search, { q: params.q, kinds: others, limit: first }));
      }
      for (const k of raised) {
        calls.push(this.api.invoke(search, { q: params.q, kinds: [k], limit: params.limits[k] }));
      }
      const groups = (await Promise.all(calls)).flat();
      return SEARCH_KINDS.flatMap((k) => groups.filter((g) => g.kind === k));
    },
  });

  protected apply(value: string): void {
    this.limits.set({});
    void this.router.navigate([], {
      queryParams: { q: value.trim() || null },
      queryParamsHandling: 'merge',
    });
  }

  protected more(kind: SearchKind): void {
    const shown = this.results.value()?.find((g) => g.kind === kind)?.hits.length ?? FIRST;
    this.limits.update((limits) => ({ ...limits, [kind]: Math.min(MOST, shown + STEP) }));
  }

  protected link(hit: SearchHitResponse): string {
    return searchLink(hit);
  }

  protected label(hit: SearchHitResponse): string {
    return hit.kind === 'REQUEST'
      ? [this.transloco.translate('requests.types.' + hit.type), hit.label]
          .filter(Boolean)
          .join(' · ')
      : hit.label;
  }
}
