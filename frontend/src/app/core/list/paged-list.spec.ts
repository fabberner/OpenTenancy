import { Injector, runInInjectionContext, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, ParamMap, Params, Router, convertToParamMap } from '@angular/router';
import { BehaviorSubject } from 'rxjs';

import {
  DEFAULT_PAGE_SIZE,
  ListOptions,
  Page,
  PageQuery,
  PagedList,
  SEARCH_DEBOUNCE_MS,
} from './paged-list';

describe('PagedList', () => {
  let load: ReturnType<typeof vi.fn<(query: PageQuery) => Promise<Page<string>>>>;
  let list: PagedList<string>;

  beforeEach(() => {
    vi.useFakeTimers();
    load = vi.fn((query: PageQuery) =>
      Promise.resolve({
        items: [`page ${query.page}`],
        page: query.page,
        size: query.size,
        totalItems: 42,
      }),
    );
    list = runInInjectionContext(TestBed.inject(Injector), () => new PagedList(load));
  });

  afterEach(() => vi.useRealTimers());

  async function settle() {
    TestBed.tick();
    await vi.runAllTimersAsync();
    TestBed.tick();
  }

  it('loads the first page with the default size', async () => {
    await settle();

    expect(load).toHaveBeenLastCalledWith({ page: 0, size: DEFAULT_PAGE_SIZE });
    expect(list.items()).toEqual(['page 0']);
    expect(list.totalItems()).toBe(42);
  });

  it('follows the paginator', async () => {
    list.onPage({ pageIndex: 2, pageSize: 50, previousPageIndex: 0, length: 42 });
    await settle();

    expect(load).toHaveBeenLastCalledWith({ page: 2, size: 50 });
    expect(list.pageIndex()).toBe(2);
    expect(list.pageSize()).toBe(50);
  });

  it('sorts and starts again on the first page', async () => {
    list.onPage({ pageIndex: 2, pageSize: 20, previousPageIndex: 0, length: 42 });
    list.onSort({ active: 'city', direction: 'desc' });
    await settle();
    expect(load).toHaveBeenLastCalledWith({ page: 0, size: 20, sort: 'city,desc' });

    list.onSort({ active: 'city', direction: '' });
    await settle();
    expect(load).toHaveBeenLastCalledWith({ page: 0, size: 20 });
  });

  it('searches after a pause in typing and starts on the first page', async () => {
    await settle();
    load.mockClear();

    list.search('Ber');
    await vi.advanceTimersByTimeAsync(SEARCH_DEBOUNCE_MS / 2);
    list.search(' Berlin ');
    await settle();

    expect(load).toHaveBeenCalledOnce();
    expect(load).toHaveBeenLastCalledWith({ page: 0, size: DEFAULT_PAGE_SIZE, q: 'Berlin' });
  });

  it('has no items while the list cannot be loaded', async () => {
    load.mockImplementation(() => Promise.reject(new Error('500')));
    list.reload();
    await settle();

    expect(list.items()).toEqual([]);
    expect(list.totalItems()).toBe(0);
    expect(list.error()).toBeTruthy();
  });

  it('passes additional filters and starts again on the first page', async () => {
    const includeArchived = signal(false);
    const filtered = runInInjectionContext(
      TestBed.inject(Injector),
      () => new PagedList(load, () => ({ includeArchived: includeArchived() })),
    );
    filtered.onPage({ pageIndex: 1, pageSize: 20, previousPageIndex: 0, length: 42 });
    await settle();
    expect(load).toHaveBeenLastCalledWith({ page: 1, size: 20, includeArchived: false });

    includeArchived.set(true);
    filtered.firstPage();
    await settle();
    expect(load).toHaveBeenLastCalledWith({ page: 0, size: 20, includeArchived: true });
  });
});

describe('PagedList with filters and URL (requirement 043)', () => {
  let load: ReturnType<typeof vi.fn<(query: PageQuery) => Promise<Page<string>>>>;
  let navigate: ReturnType<typeof vi.fn>;
  let queryParams$: BehaviorSubject<ParamMap>;

  beforeEach(() => {
    vi.useFakeTimers();
    load = vi.fn(() => Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 }));
    navigate = vi.fn(() => Promise.resolve(true));
  });

  afterEach(() => vi.useRealTimers());

  function create(params: Params, options: ListOptions): PagedList<string> {
    queryParams$ = new BehaviorSubject(convertToParamMap(params));
    const route = {
      snapshot: {
        get queryParamMap() {
          return queryParams$.value;
        },
        get queryParams() {
          return Object.fromEntries(
            queryParams$.value.keys.map((key) => {
              const values = queryParams$.value.getAll(key);
              return [key, values.length > 1 ? values : values[0]];
            }),
          );
        },
      },
      queryParamMap: queryParams$.asObservable(),
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: ActivatedRoute, useValue: route },
        { provide: Router, useValue: { navigate, currentNavigation: () => null } },
      ],
    });
    return runInInjectionContext(
      TestBed.inject(Injector),
      () => new PagedList<string>(load, undefined, { url: true, ...options }),
    );
  }

  async function settle() {
    TestBed.tick();
    await vi.runAllTimersAsync();
    TestBed.tick();
  }

  const options: ListOptions = {
    filters: ['status', 'propertyId'],
    allowed: { status: ['OPEN', 'DONE'] },
    sortable: ['name'],
  };

  it('starts with the state of the URL and ignores invalid values', async () => {
    const list = create(
      {
        page: '3',
        size: '50',
        sort: 'name,desc',
        q: 'Linden',
        status: ['OPEN', 'FOO'],
        propertyId: '7',
      },
      options,
    );
    await settle();

    expect(load).toHaveBeenLastCalledWith({
      page: 2,
      size: 50,
      sort: 'name,desc',
      q: 'Linden',
      filters: { status: ['OPEN'], propertyId: ['7'] },
    });
    expect(list.searchValue()).toBe('Linden');
    expect(list.sortActive()).toBe('name');
    expect(list.sortDirection()).toBe('desc');
    // The invalid status is removed from the URL.
    expect(navigate).toHaveBeenCalledWith(
      [],
      expect.objectContaining({
        queryParams: expect.objectContaining({ status: ['OPEN'] }),
        replaceUrl: true,
      }),
    );
  });

  it('ignores a sort key that is not sortable', async () => {
    const list = create({ sort: 'password' }, options);
    await settle();

    expect(list.sortActive()).toBe('');
    expect(load).toHaveBeenLastCalledWith({ page: 0, size: 20, filters: {} });
  });

  it('writes filters to the URL as a new history entry and starts on the first page', async () => {
    const list = create({}, options);
    await settle();
    list.onPage({ pageIndex: 2, pageSize: 20, previousPageIndex: 0, length: 100 });
    await settle();
    navigate.mockClear();

    list.setFilter('status', ['OPEN', 'DONE']);
    await settle();

    expect(list.pageIndex()).toBe(0);
    expect(navigate).toHaveBeenLastCalledWith([], {
      relativeTo: expect.anything(),
      queryParams: {
        page: null,
        size: null,
        sort: null,
        q: null,
        status: ['OPEN', 'DONE'],
        propertyId: null,
      },
      queryParamsHandling: 'merge',
      replaceUrl: false,
    });
    expect(list.hasActiveFilters()).toBe(true);
  });

  it('uses prefixed parameters for a second list on the same page', async () => {
    const list = create(
      { page: '2', propertyId: '9', openPage: '3', openSort: 'name,desc', openPropertyId: '7' },
      { ...options, prefix: 'open' },
    );
    await settle();

    expect(load).toHaveBeenLastCalledWith({
      page: 2,
      size: 20,
      sort: 'name,desc',
      filters: { propertyId: ['7'] },
    });
    navigate.mockClear();
    list.setFilter('status', ['DONE']);
    await settle();

    expect(navigate).toHaveBeenLastCalledWith(
      [],
      expect.objectContaining({
        queryParams: {
          openPage: null,
          openSize: null,
          openSort: 'name,desc',
          openQ: null,
          openStatus: ['DONE'],
          openPropertyId: ['7'],
        },
      }),
    );
  });

  it('takes over the state when the URL changes (browser back)', async () => {
    const list = create({ status: 'OPEN' }, options);
    await settle();

    queryParams$.next(convertToParamMap({ status: 'DONE', page: '2' }));
    await settle();

    expect(list.filter('status')).toEqual(['DONE']);
    expect(list.pageIndex()).toBe(1);
  });

  it('applies defaults without parameter, keeps an explicitly empty filter and resets to the defaults', async () => {
    const withDefaults: ListOptions = { ...options, defaults: { status: ['OPEN'] } };
    const list = create({}, withDefaults);
    await settle();
    expect(list.filter('status')).toEqual(['OPEN']);
    expect(list.hasActiveFilters()).toBe(false);

    list.setFilter('status', []);
    await settle();
    expect(navigate).toHaveBeenLastCalledWith(
      [],
      expect.objectContaining({ queryParams: expect.objectContaining({ status: '' }) }),
    );
    expect(list.hasActiveFilters()).toBe(true);

    list.clearFilters();
    expect(list.filter('status')).toEqual(['OPEN']);
  });

  it('keeps a filter switched off by an empty parameter despite its default', () => {
    const list = create({ status: '' }, { ...options, defaults: { status: ['OPEN'] } });
    expect(list.filter('status')).toEqual([]);
  });

  it('works without router, e.g. in sections of detail pages', async () => {
    const list = runInInjectionContext(
      TestBed.inject(Injector),
      () => new PagedList<string>(load, undefined, { filters: ['status'] }),
    );
    list.setFilter('status', ['OPEN']);
    await settle();

    expect(load).toHaveBeenLastCalledWith({ page: 0, size: 20, filters: { status: ['OPEN'] } });
  });
});
