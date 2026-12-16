import {
  DestroyRef,
  ResourceRef,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { PageEvent } from '@angular/material/paginator';
import { Sort, SortDirection } from '@angular/material/sort';
import { ActivatedRoute, ParamMap, Params, Router } from '@angular/router';
import { debounceTime, distinctUntilChanged, skip } from 'rxjs';

/** Query parameters of list endpoints (backend: PageQuery). */
export interface PageQuery {
  readonly page: number;
  readonly size: number;
  readonly sort?: string;
  readonly q?: string;
}

/** One page of a list endpoint (backend: PageResponse). */
export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
}

/** Values of the filters of a list by filter name; a filter without values is not active. */
export type FilterValues = Readonly<Record<string, readonly string[]>>;

/** Options of a list page (requirement 043, ADR-025). */
export interface ListOptions {
  /** Names of the filters of the list, e.g. `['status', 'propertyId']`; their values are passed as `filters`. */
  readonly filters?: readonly string[];
  /** Keeps search, filters, sorting and page in the query string of the page (only for list pages). */
  readonly url?: boolean;
  /** Allowed values per filter (e.g. the statuses); other values in the URL are ignored. */
  readonly allowed?: Readonly<Record<string, readonly string[]>>;
  /** Sortable columns; another `sort` in the URL is ignored. */
  readonly sortable?: readonly string[];
  /** The order the endpoint uses without `sort` (e.g. `createdAt,desc`), shown by the sort header. */
  readonly defaultSort?: string;
  /** Values of filters when the page is opened without them, e.g. only recorded bills; "Reset filters" returns to them. */
  readonly defaults?: FilterValues;
  /**
   * Prefix of the query parameters, for a second list with `url` on the same page: `open` keeps `openPage`,
   * `openSort`, `openPropertyId` … instead of `page`, `sort`, `propertyId`.
   */
  readonly prefix?: string;
}

/** Filter values from the URL must look like a code, an ID or a date. */
const FILTER_VALUE = /^[A-Za-z0-9_.:-]{1,50}$/;

export const DEFAULT_PAGE_SIZE = 20;
export const PAGE_SIZE_OPTIONS = [10, 20, 50, 100];
export const SEARCH_DEBOUNCE_MS = 300;

interface ListState {
  readonly page: number;
  readonly size: number;
  readonly sort: string | undefined;
  readonly q: string;
  readonly filters: FilterValues;
}

/** The first value of a filter, or undefined if it is not active (for endpoints with single-value filters). */
export function single(values: readonly string[] | undefined): string | undefined {
  return values?.length ? values[0] : undefined;
}

/**
 * State of a paginated, sortable, searchable and filterable list page. Bind `mat-paginator` to `pageIndex`,
 * `pageSize`, `totalItems` and `onPage`, `matSort` to `onSort`, `sortActive` and `sortDirection`, and use
 * `ot-list-toolbar` for search and filters. Must be created in an injection context (e.g. a component field
 * initializer).
 */
export class PagedList<T, F extends object = object> {
  private readonly pageIndexState = signal(0);
  private readonly pageSizeState = signal(DEFAULT_PAGE_SIZE);
  private readonly sortState = signal<string | undefined>(undefined);
  private readonly searchText = signal('');
  private readonly debouncedSearch = signal('');
  private readonly filterState = signal<FilterValues>({});
  private readonly filterNames: readonly string[];
  private readonly options: ListOptions;

  /** The current query; changes trigger a reload. */
  readonly query = computed<PageQuery>(() => {
    const q = this.debouncedSearch().trim();
    return {
      page: this.pageIndexState(),
      size: this.pageSizeState(),
      ...(this.sortState() ? { sort: this.sortState() } : {}),
      ...(q ? { q } : {}),
    };
  });

  private readonly result: ResourceRef<Page<T> | undefined>;
  private readonly extra: () => F;

  readonly pageIndex = this.pageIndexState.asReadonly();
  readonly pageSize = this.pageSizeState.asReadonly();
  /** The search text as typed (not debounced), e.g. for the value of the search field. */
  readonly searchValue = this.searchText.asReadonly();
  readonly filters = this.filterState.asReadonly();
  readonly sortActive = computed(
    () => (this.sortState() ?? this.options.defaultSort)?.split(',')[0] ?? '',
  );
  readonly sortDirection = computed<SortDirection>(() => {
    const sort = this.sortState() ?? this.options.defaultSort;
    if (!sort) {
      return '';
    }
    return sort.endsWith(',desc') ? 'desc' : 'asc';
  });
  /** True if a search text is set or a filter differs from its default. */
  readonly hasActiveFilters = computed(() => {
    const defaults = this.options.defaults ?? {};
    const filters = this.filterState();
    return (
      this.searchText().trim() !== '' ||
      this.filterNames.some(
        (name) => (filters[name] ?? []).join('\u0000') !== (defaults[name] ?? []).join('\u0000'),
      )
    );
  });
  // value() throws while the resource is in error state, hence hasValue().
  readonly items = computed<readonly T[]>(() =>
    this.result.hasValue() ? (this.result.value()?.items ?? []) : [],
  );
  readonly totalItems = computed(() =>
    this.result.hasValue() ? (this.result.value()?.totalItems ?? 0) : 0,
  );
  readonly isLoading = computed(() => this.result.isLoading());
  readonly error = computed(() => this.result.error());

  /**
   * @param load fetches one page; gets the query, the values of `extra` and – if the list has filters – `filters`
   * @param extra additional, page-specific parameters read from signals (e.g. the record of a section); call
   *   `firstPage()` when they change
   * @param options filters and URL synchronization of list pages
   */
  constructor(
    load: (query: PageQuery & F & { readonly filters?: FilterValues }) => Promise<Page<T>>,
    extra?: () => F,
    options: ListOptions = {},
  ) {
    this.extra = extra ?? (() => ({}) as F);
    this.options = options;
    this.filterNames = options.filters ?? [];
    this.filterState.set(options.defaults ?? {});
    toObservable(this.searchText)
      .pipe(debounceTime(SEARCH_DEBOUNCE_MS), distinctUntilChanged(), takeUntilDestroyed())
      .subscribe((text) => this.debouncedSearch.set(text));
    if (options.url) {
      this.syncWithUrl();
    }
    this.result = resource({
      params: () => ({
        ...this.query(),
        ...this.extra(),
        ...(this.filterNames.length ? { filters: this.activeFilters() } : {}),
      }),
      loader: ({ params }) => load(params),
    });
  }

  onPage(event: PageEvent): void {
    this.pageSizeState.set(event.pageSize);
    this.pageIndexState.set(event.pageIndex);
  }

  onSort(sort: Sort): void {
    this.sortState.set(sort.direction ? `${sort.active},${sort.direction}` : undefined);
    this.pageIndexState.set(0);
  }

  search(text: string): void {
    this.searchText.set(text);
    this.pageIndexState.set(0);
  }

  /** The values of one filter; empty if it is not active. */
  filter(name: string): readonly string[] {
    return this.filterState()[name] ?? [];
  }

  /** Sets the values of a filter (an empty list removes it) and goes to the first page. */
  setFilter(name: string, values: readonly string[]): void {
    this.filterState.update((filters) => ({ ...filters, [name]: [...values] }));
    this.pageIndexState.set(0);
  }

  /** Removes the search text and all filters. */
  clearFilters(): void {
    this.filterState.set(this.options.defaults ?? {});
    this.searchText.set('');
    this.debouncedSearch.set('');
    this.pageIndexState.set(0);
  }

  firstPage(): void {
    this.pageIndexState.set(0);
  }

  reload(): void {
    this.result.reload();
  }

  /** The filters with values, in the order of the filter names (stable for the resource). */
  private activeFilters(): FilterValues {
    const filters = this.filterState();
    const active: Record<string, readonly string[]> = {};
    for (const name of this.filterNames) {
      if (filters[name]?.length) {
        active[name] = filters[name];
      }
    }
    return active;
  }

  private state(): ListState {
    return {
      page: this.pageIndexState(),
      size: this.pageSizeState(),
      sort: this.sortState(),
      q: this.debouncedSearch().trim(),
      filters: this.activeFilters(),
    };
  }

  private apply(state: ListState): void {
    this.pageIndexState.set(state.page);
    this.pageSizeState.set(state.size);
    this.sortState.set(state.sort);
    this.searchText.set(state.q);
    this.debouncedSearch.set(state.q);
    this.filterState.set(state.filters);
  }

  /**
   * Query string ↔ state (ADR-025): `page` (1-based), `size`, `sort`, `q` and one parameter per filter (repeated
   * for several values). Unknown parameters (e.g. `tab`) are kept. Typing in the search field replaces the history
   * entry; filters, sorting and paging add one, so that "back" restores the previous list.
   */
  private syncWithUrl(): void {
    const route = inject(ActivatedRoute, { optional: true });
    const router = inject(Router, { optional: true });
    if (!route || !router) {
      return;
    }
    this.apply(this.fromParams(route.snapshot.queryParamMap));

    let lastSearch = this.debouncedSearch();
    let first = true;
    effect(() => {
      const state = this.state();
      untracked(() => {
        const params = this.toParams(state);
        if (sameParams(params, route.snapshot.queryParams, this.paramNames())) {
          return;
        }
        // A navigation that is under way (e.g. a click on a row right after typing a search) wins: writing the list
        // state now would take the user back to the list (requirement 134).
        if (router.currentNavigation() !== null) {
          return;
        }
        // The first navigation only cleans up the URL (invalid values); typing replaces the history entry.
        const replace = first || state.q !== lastSearch;
        first = false;
        lastSearch = state.q;
        void router.navigate([], {
          relativeTo: route,
          queryParams: params,
          queryParamsHandling: 'merge',
          replaceUrl: replace,
        });
      });
    });

    // Browser back and forward: take over the state of the URL.
    route.queryParamMap.pipe(skip(1), takeUntilDestroyed(inject(DestroyRef))).subscribe((map) => {
      const state = this.fromParams(map);
      if (!sameParams(this.toParams(state), this.toParams(this.state()), this.paramNames())) {
        this.apply(state);
      }
    });
  }

  private paramNames(): readonly string[] {
    return ['page', 'size', 'sort', 'q', ...this.filterNames].map((name) => this.param(name));
  }

  /** The query parameter of a list parameter or filter, with the prefix of the list. */
  private param(name: string): string {
    const prefix = this.options.prefix;
    return prefix ? prefix + name.charAt(0).toUpperCase() + name.slice(1) : name;
  }

  private fromParams(map: ParamMap): ListState {
    const page = Number(map.get(this.param('page')));
    const size = Number(map.get(this.param('size')));
    const sort = map.get(this.param('sort'));
    const filters: Record<string, readonly string[]> = {};
    for (const name of this.filterNames) {
      const allowed = this.options.allowed?.[name];
      const values = map
        .getAll(this.param(name))
        .filter((value) => FILTER_VALUE.test(value) && (!allowed || allowed.includes(value)));
      // Without the parameter the default applies; an empty parameter means "no filter" despite a default.
      const chosen = map.has(this.param(name)) ? values : (this.options.defaults?.[name] ?? []);
      if (chosen.length) {
        filters[name] = chosen;
      }
    }
    return {
      page: Number.isInteger(page) && page > 1 ? page - 1 : 0,
      size: PAGE_SIZE_OPTIONS.includes(size) ? size : DEFAULT_PAGE_SIZE,
      sort: this.validSort(sort),
      q: (map.get(this.param('q')) ?? '').slice(0, 100),
      filters,
    };
  }

  private validSort(sort: string | null): string | undefined {
    const match = sort ? /^([A-Za-z]+)(,(asc|desc))?$/.exec(sort) : null;
    if (!match || (this.options.sortable && !this.options.sortable.includes(match[1]))) {
      return undefined;
    }
    return sort!;
  }

  /** Parameters of the state; null removes a parameter from the URL. */
  private toParams(state: ListState): Params {
    const params: Record<string, string | readonly string[] | null> = {
      [this.param('page')]: state.page > 0 ? String(state.page + 1) : null,
      [this.param('size')]: state.size === DEFAULT_PAGE_SIZE ? null : String(state.size),
      [this.param('sort')]: state.sort ?? null,
      [this.param('q')]: state.q || null,
    };
    for (const name of this.filterNames) {
      const values = state.filters[name] ?? [];
      const hasDefault = !!this.options.defaults?.[name]?.length;
      const isDefault =
        values.join('\u0000') === (this.options.defaults?.[name] ?? []).join('\u0000');
      const param = this.param(name);
      if (hasDefault && isDefault) {
        params[param] = null;
      } else if (values.length) {
        params[param] = values;
      } else {
        params[param] = hasDefault ? '' : null;
      }
    }
    return params;
  }
}

/** Compares the list parameters of two parameter objects (null and missing are the same). */
function sameParams(a: Params, b: Params, names: readonly string[]): boolean {
  const normalize = (value: unknown): string => {
    if (value === null || value === undefined) {
      // Missing differs from an empty value (an empty value switches off a default filter).
      return '\u0001';
    }
    return Array.isArray(value) ? value.join('\u0000') : String(value);
  };
  return names.every((name) => normalize(a[name]) === normalize(b[name]));
}
