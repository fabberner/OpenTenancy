import type { EnergyDto } from '../../api';

/** Efficiency classes of residential buildings (GEG, Anlage 10). */
export const ENERGY_CLASSES = ['A+', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'] as const;

/** Statuses of a listing and of an applicant (requirement 180). */
export const LISTING_STATUSES = ['DRAFT', 'PUBLISHED', 'LET', 'WITHDRAWN'] as const;
export const APPLICANT_STATUSES = [
  'NEW',
  'INVITED',
  'VIEWED',
  'DISCLOSED',
  'SHORTLISTED',
  'SELECTED',
  'REJECTED',
  'WITHDRAWN',
] as const;
export type ApplicantStatus = (typeof APPLICANT_STATUSES)[number];

/** Whether the applicant is still in the running. */
export function openApplicant(status: string): boolean {
  return status !== 'SELECTED' && status !== 'REJECTED' && status !== 'WITHDRAWN';
}

/** The energy details an ad must contain but are missing (§ 87 GEG), as the backend reports them. */
export function missingEnergy(e: EnergyDto): string[] {
  const missing: string[] = [];
  if (!e.kind) missing.push('kind');
  if (e.value === undefined || e.value === null) missing.push('value');
  if (!e.source?.trim()) missing.push('source');
  if (e.year === undefined || e.year === null) missing.push('year');
  if (!e.efficiencyClass) missing.push('class');
  return missing;
}

/**
 * The day a new viewing is offered on by default: the day the flat is available from,
 * or today when that day has passed or is not set (ISO dates, requirement 180).
 */
export function firstViewingDay(availableFrom: string | undefined, today: string): string {
  return availableFrom && availableFrom > today ? availableFrom : today;
}
