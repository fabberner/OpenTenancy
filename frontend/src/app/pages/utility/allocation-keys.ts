import { AllocationRuleResponse, CostTypeResponse } from '../../api';

export type AllocationKey = CostTypeResponse['defaultAllocationKey'];
export type UnitScope = AllocationRuleResponse['unitScope'];

/** Keys in the order of the selection (decision 36). */
export const ALLOCATION_KEYS: readonly AllocationKey[] = [
  'AREA',
  'PERSONS',
  'UNITS',
  'CONSUMPTION',
  'CO_OWNERSHIP_SHARE',
  'DIRECT',
  'HEATING_COSTS',
];

export const UNIT_SCOPES: readonly UnitScope[] = ['ALL', 'RESIDENTIAL', 'COMMERCIAL', 'SELECTED'];

/** Meter types usable with the consumption key (requirement 013). */
export const METER_TYPES = [
  'WATER',
  'COLD_WATER',
  'HOT_WATER',
  'ELECTRICITY',
  'GAS',
  'HEATING',
  'HEAT_COST_ALLOCATOR',
] as const;

/** Keys of an allocation rule: the keys of cost types and the mixed key (requirement 074). */
export const RULE_KEYS: readonly AllocationKey[] = [...ALLOCATION_KEYS, 'MIXED'];

/** Keys a mixed key can combine (decision 243): not direct, heating cost regulation or mixed. */
export const PART_KEYS: readonly AllocationKey[] = [
  'AREA',
  'PERSONS',
  'UNITS',
  'CO_OWNERSHIP_SHARE',
  'CONSUMPTION',
];

/** A part of a mixed key as entered or returned. */
export interface KeyPart {
  readonly allocationKey: AllocationKey;
  readonly meterType?: string;
  readonly percent: number;
}

/** Whether the parts are valid: two or three, each above 0 and below 100 %, adding up to 100 %. */
export function partsValid(parts: readonly KeyPart[]): boolean {
  const cents = parts.map((p) => Math.round((p.percent ?? 0) * 100));
  return (
    parts.length >= 2 &&
    parts.length <= 3 &&
    cents.every((c) => c > 0 && c < 10000) &&
    cents.reduce((a, b) => a + b, 0) === 10000 &&
    parts.every((p) => p.allocationKey !== 'CONSUMPTION' || !!p.meterType)
  );
}
