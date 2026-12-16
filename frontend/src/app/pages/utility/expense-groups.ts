import { CostTypeResponse } from '../../api';

/** Expense groups of cost types (requirement 067, decision 226), in the order of the catalogue. */
export type ExpenseGroup = CostTypeResponse['expenseGroup'];
export type TaxCategory = CostTypeResponse['taxCategory'];

export const EXPENSE_GROUPS: readonly ExpenseGroup[] = [
  'OPERATING',
  'HEATING',
  'MAINTENANCE',
  'MODERNIZATION',
  'MANAGEMENT',
  'INSURANCE',
  'FINANCING',
  'LEGAL',
  'OTHER',
];

export const TAX_CATEGORIES: readonly TaxCategory[] = [
  'OPERATING_COSTS',
  'PROPERTY_TAX',
  'MAINTENANCE',
  'DEPRECIABLE',
  'MANAGEMENT',
  'FINANCING_COSTS',
  'INSURANCE',
  'OTHER',
];

/** Only operating and heating costs can be passed on to tenants (like the backend). */
export function apportionableGroup(group: ExpenseGroup): boolean {
  return group === 'OPERATING' || group === 'HEATING';
}

/** The tax category a cost type of the group gets by default (like the backend). */
export function defaultTaxCategory(group: ExpenseGroup): TaxCategory {
  switch (group) {
    case 'OPERATING':
    case 'HEATING':
      return 'OPERATING_COSTS';
    case 'MAINTENANCE':
      return 'MAINTENANCE';
    case 'MODERNIZATION':
      return 'DEPRECIABLE';
    case 'MANAGEMENT':
      return 'MANAGEMENT';
    case 'INSURANCE':
      return 'INSURANCE';
    case 'FINANCING':
      return 'FINANCING_COSTS';
    default:
      return 'OTHER';
  }
}

/** Cost types grouped by expense group, groups in catalogue order and only those with types. */
export function byExpenseGroup<T extends Pick<CostTypeResponse, 'expenseGroup'>>(
  costTypes: readonly T[],
): { group: ExpenseGroup; costTypes: T[] }[] {
  return EXPENSE_GROUPS.map((group) => ({
    group,
    costTypes: costTypes.filter((c) => c.expenseGroup === group),
  })).filter((g) => g.costTypes.length > 0);
}
