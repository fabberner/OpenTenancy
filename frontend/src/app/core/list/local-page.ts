import { FilterValues, Page, PageQuery } from './paged-list';

/** How a list that is loaded completely is searched, filtered and sorted in the browser (requirement 043). */
export interface LocalListSpec<T> {
  /** The text that the search looks into (case-insensitive "contains"). */
  readonly search?: (item: T) => string;
  /** Per filter name: whether an item matches one of the chosen values. */
  readonly filters?: Readonly<Record<string, (item: T, values: readonly string[]) => boolean>>;
  /** Per sort key: the value to sort by. */
  readonly sort?: Readonly<Record<string, (item: T) => string | number | null | undefined>>;
}

/**
 * One page of a completely loaded list, filtered, searched and sorted like a list endpoint, so that small lists
 * (users, rent adjustments, owner statements) use `PagedList` and the list toolbar as well. Without `paged` all
 * matching items are returned on one page.
 */
export function localPage<T>(
  items: readonly T[],
  query: PageQuery & { readonly filters?: FilterValues },
  spec: LocalListSpec<T>,
  paged = true,
): Page<T> {
  const text = query.q?.trim().toLocaleLowerCase();
  let rows = items.filter(
    (item) =>
      (!text || !spec.search || spec.search(item).toLocaleLowerCase().includes(text)) &&
      Object.entries(query.filters ?? {}).every(
        ([name, values]) =>
          !values.length || !spec.filters?.[name] || spec.filters[name](item, values),
      ),
  );
  const [key, direction] = (query.sort ?? '').split(',');
  const value = key ? spec.sort?.[key] : undefined;
  if (value) {
    const collator = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
    const factor = direction === 'desc' ? -1 : 1;
    rows = [...rows].sort((a, b) => {
      const x = value(a);
      const y = value(b);
      if (x === y) {
        return 0;
      }
      // Empty values last in both directions.
      if (x === null || x === undefined || x === '') {
        return 1;
      }
      if (y === null || y === undefined || y === '') {
        return -1;
      }
      return (
        factor *
        (typeof x === 'number' && typeof y === 'number'
          ? x - y
          : collator.compare(String(x), String(y)))
      );
    });
  }
  const start = paged ? query.page * query.size : 0;
  return {
    items: paged ? rows.slice(start, start + query.size) : rows,
    page: paged ? query.page : 0,
    size: paged ? query.size : rows.length,
    totalItems: rows.length,
  };
}
