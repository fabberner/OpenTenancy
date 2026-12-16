import { UnitRequest } from '../../api';

export type UnitType = UnitRequest['type'];

export const UNIT_TYPES: readonly UnitType[] = [
  'APARTMENT',
  'COMMERCIAL',
  'PARKING_SPACE',
  'GARAGE',
  'CELLAR',
  'OTHER',
];

/** Area is required (backend: UnitType.requiresArea). */
export function requiresArea(type: UnitType): boolean {
  return type === 'APARTMENT' || type === 'COMMERCIAL';
}

/** Rooms, bathrooms, balconies, floors, garden, kitchen, renovation (backend: hasLivingDetails). */
export function hasLivingDetails(type: UnitType): boolean {
  return type === 'APARTMENT' || type === 'COMMERCIAL';
}

/** Subsidized housing applies to apartments only (backend: canBeSubsidized). */
export function canBeSubsidized(type: UnitType): boolean {
  return type === 'APARTMENT';
}
