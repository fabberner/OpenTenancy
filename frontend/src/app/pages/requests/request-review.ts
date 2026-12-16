import { OccupancyResponse, PermissionResponse } from '../../api';

/**
 * Facts for deciding a request (requirement 220): pure functions on the lease, its occupants and permissions. They
 * show what a decision would mean; nothing here is stored.
 */

type Period = Pick<OccupancyResponse, 'validFrom' | 'numberOfPersons'>;

/** Days between two ISO dates (to − from), independent of the time zone. */
export function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

/** The ISO date some days after another. */
export function addDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** The occupancy period valid on the day: the latest one starting on or before it; undefined if none. */
export function currentPeriod<P extends Period>(periods: readonly P[], day: string): P | undefined {
  return [...periods]
    .filter((p) => p.validFrom <= day)
    .sort((a, b) => a.validFrom.localeCompare(b.validFrom))
    .at(-1);
}

/** The number of persons from a day on after a co-resident moves in or out. */
export interface ResultingPersons {
  /** The effective day: the date of moving in, the day after moving out. */
  readonly from: string;
  readonly persons: number;
}

/**
 * The number of persons after a co-resident moves in or out, as `OccupancyChange.apply` and `OccupantService.moveOut`
 * store it: from the date of moving in, or the day after moving out, one person more or less than on that day.
 * Undefined when the lease ends before the effective day of a move-out (no change).
 */
export function resultingPersons(
  periods: readonly Period[],
  event: 'MOVE_IN' | 'MOVE_OUT',
  date: string,
  leaseEnd?: string | null,
): ResultingPersons | undefined {
  const from = event === 'MOVE_IN' ? date : addDays(date, 1);
  if (event === 'MOVE_OUT' && leaseEnd && from > leaseEnd) {
    return undefined;
  }
  const current = currentPeriod(periods, from)?.numberOfPersons ?? 0;
  return { from, persons: Math.max(0, current + (event === 'MOVE_IN' ? 1 : -1)) };
}

/**
 * Granted sublease permissions whose period overlaps the requested one; open ends count as endless (requirement 061,
 * line 107).
 */
export function overlappingPermissions(
  permissions: readonly PermissionResponse[],
  from: string,
  to?: string | null,
): PermissionResponse[] {
  return permissions.filter(
    (p) =>
      p.kind === 'SUBLEASE' &&
      p.decision === 'GRANTED' &&
      (!p.validTo || p.validTo >= from) &&
      (!to || p.validFrom <= to),
  );
}

/** Sublease permissions of the lease, newest first. */
export function subleasePermissions(
  permissions: readonly PermissionResponse[],
): PermissionResponse[] {
  return permissions
    .filter((p) => p.kind === 'SUBLEASE')
    .sort((a, b) => b.validFrom.localeCompare(a.validFrom) || b.id - a.id);
}

/** Days of the registration deadline after moving in (§ 19 (3) BMG with § 17 (1) BMG; decision 632). */
export const REGISTRATION_DAYS = 14;

/** The day the landlord confirmation is due at the registration office: two weeks after moving in. */
export function registrationDeadline(moveIn: string): string {
  return addDays(moveIn, REGISTRATION_DAYS);
}

/** Days left until the deadline; 0 on the day, negative when overdue. */
export function daysLeft(deadline: string, today: string): number {
  return daysBetween(today, deadline);
}

/** An IBAN without spaces in upper case, for comparing. */
export function normalizeIban(iban: string | null | undefined): string {
  return (iban ?? '').replace(/\s+/g, '').toUpperCase();
}

/** Whether two IBANs are the same, ignoring spaces and case. */
export function sameIban(a: string | null | undefined, b: string | null | undefined): boolean {
  const left = normalizeIban(a);
  return left !== '' && left === normalizeIban(b);
}
