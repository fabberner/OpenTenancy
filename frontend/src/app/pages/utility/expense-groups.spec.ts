import { apportionableGroup, byExpenseGroup, defaultTaxCategory } from './expense-groups';

describe('expense groups (requirement 067)', () => {
  it('passes on only operating and heating costs', () => {
    expect(apportionableGroup('OPERATING')).toBe(true);
    expect(apportionableGroup('HEATING')).toBe(true);
    expect(apportionableGroup('MAINTENANCE')).toBe(false);
    expect(apportionableGroup('OTHER')).toBe(false);
  });

  it('suggests the tax category of the group', () => {
    expect(defaultTaxCategory('MODERNIZATION')).toBe('DEPRECIABLE');
    expect(defaultTaxCategory('FINANCING')).toBe('FINANCING_COSTS');
    expect(defaultTaxCategory('LEGAL')).toBe('OTHER');
  });

  it('groups cost types in catalogue order', () => {
    const groups = byExpenseGroup([
      { id: 1, expenseGroup: 'MAINTENANCE' as const },
      { id: 2, expenseGroup: 'OPERATING' as const },
      { id: 3, expenseGroup: 'OPERATING' as const },
    ]);

    expect(groups.map((g) => g.group)).toEqual(['OPERATING', 'MAINTENANCE']);
    expect(groups[0].costTypes.map((c) => c.id)).toEqual([2, 3]);
  });
});
