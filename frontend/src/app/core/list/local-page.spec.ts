import { localPage } from './local-page';

interface Row {
  readonly name: string;
  readonly type: string;
  readonly amount: number | null;
}

const ROWS: readonly Row[] = [
  { name: 'Weber', type: 'INDEX', amount: 900 },
  { name: 'Alt', type: 'STANDARD', amount: null },
  { name: 'müller', type: 'INDEX', amount: 1200 },
  { name: 'Zander', type: 'STEPPED', amount: 700 },
];

const SPEC = {
  search: (r: Row) => r.name,
  filters: { type: (r: Row, values: readonly string[]) => values.includes(r.type) },
  sort: { name: (r: Row) => r.name, amount: (r: Row) => r.amount },
};

describe('localPage', () => {
  it('searches, filters with several values and pages', () => {
    const page = localPage(
      ROWS,
      { page: 0, size: 2, filters: { type: ['INDEX', 'STEPPED'] } },
      SPEC,
    );
    expect(page.totalItems).toBe(3);
    expect(page.items.map((r) => r.name)).toEqual(['Weber', 'müller']);

    expect(
      localPage(ROWS, { page: 0, size: 20, q: 'MÜLL' }, SPEC).items.map((r) => r.name),
    ).toEqual(['müller']);
  });

  it('sorts text without case and numbers, empty values last', () => {
    expect(
      localPage(ROWS, { page: 0, size: 20, sort: 'name' }, SPEC).items.map((r) => r.name),
    ).toEqual(['Alt', 'müller', 'Weber', 'Zander']);
    expect(
      localPage(ROWS, { page: 0, size: 20, sort: 'amount,desc' }, SPEC).items.map((r) => r.amount),
    ).toEqual([1200, 900, 700, null]);
  });

  it('returns all matching items on one page if not paged', () => {
    const page = localPage(ROWS, { page: 3, size: 1 }, SPEC, false);
    expect(page.items).toHaveLength(4);
    expect(page.totalItems).toBe(4);
  });
});
