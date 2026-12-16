import { PermissionResponse } from '../../api';
import {
  currentPeriod,
  daysLeft,
  overlappingPermissions,
  registrationDeadline,
  resultingPersons,
  sameIban,
  subleasePermissions,
} from './request-review';

/** Requirement 220 with the hand-calculated examples of requirement 061 (line 142). */
describe('request review facts', () => {
  // Two tenants, one period from 01/01/2025 with 2 persons, no co-residents.
  const before = [{ validFrom: '2025-01-01', numberOfPersons: 2 }];
  // After the partner moved in on 01/07/2027.
  const after = [...before, { validFrom: '2027-07-01', numberOfPersons: 3 }];

  it('a partner moving in on 01/07/2027 makes 3 persons from that day', () => {
    expect(resultingPersons(before, 'MOVE_IN', '2027-07-01')).toEqual({
      from: '2027-07-01',
      persons: 3,
    });
  });

  it('the partner moving out on 31/10/2027 makes 2 persons from the day after', () => {
    expect(resultingPersons(after, 'MOVE_OUT', '2027-10-31')).toEqual({
      from: '2027-11-01',
      persons: 2,
    });
  });

  it('a move-out after the end of the lease changes nothing', () => {
    expect(resultingPersons(after, 'MOVE_OUT', '2027-10-31', '2027-10-31')).toBeUndefined();
    expect(resultingPersons(after, 'MOVE_OUT', '2027-10-30', '2027-10-31')).toEqual({
      from: '2027-10-31',
      persons: 2,
    });
  });

  it('a period starting on the date counts with its own number', () => {
    expect(resultingPersons(after, 'MOVE_IN', '2027-07-01')).toEqual({
      from: '2027-07-01',
      persons: 4,
    });
    expect(resultingPersons([], 'MOVE_IN', '2027-07-01')).toEqual({
      from: '2027-07-01',
      persons: 1,
    });
  });

  it('the current period is the latest one starting on or before the day', () => {
    expect(currentPeriod(after, '2027-06-30')?.numberOfPersons).toBe(2);
    expect(currentPeriod(after, '2027-07-01')?.numberOfPersons).toBe(3);
    expect(currentPeriod(after, '2024-12-31')).toBeUndefined();
  });

  const permission = (
    id: number,
    validFrom: string,
    validTo?: string,
    decision = 'GRANTED',
    kind = 'SUBLEASE',
  ): PermissionResponse => ({
    id,
    kind,
    persons: 'Ana Lima',
    scope: 'PART',
    validFrom,
    validTo,
    decision,
  });

  it('a granted sublease overlapping the requested period is found; open ends are endless', () => {
    const granted = permission(1, '2027-03-01', '2027-08-31');
    const permissions = [
      granted,
      permission(2, '2027-08-01', undefined, 'REFUSED'),
      permission(3, '2027-01-01', undefined, 'GRANTED', 'CO_RESIDENT'),
    ];

    expect(overlappingPermissions(permissions, '2027-08-01', '2028-01-31')).toEqual([granted]);
    expect(overlappingPermissions(permissions, '2027-09-01')).toEqual([]);
    expect(overlappingPermissions(permissions, '2026-01-01')).toEqual([granted]);
    expect(overlappingPermissions(permissions, '2026-01-01', '2027-02-28')).toEqual([]);
    const open = permission(4, '2028-01-01');
    expect(overlappingPermissions([open], '2030-01-01', '2030-02-01')).toEqual([open]);
  });

  it('lists sublease permissions newest first', () => {
    const older = permission(1, '2026-01-01', '2026-06-30', 'REFUSED');
    const newer = permission(2, '2027-03-01', '2027-08-31');
    expect(
      subleasePermissions([
        older,
        permission(3, '2027-05-01', undefined, 'GRANTED', 'CO_RESIDENT'),
        newer,
      ]),
    ).toEqual([newer, older]);
  });

  it('the landlord confirmation is due two weeks after moving in', () => {
    // Move-in 10/07/2027 -> deadline 24/07/2027.
    const deadline = registrationDeadline('2027-07-10');
    expect(deadline).toBe('2027-07-24');
    expect(daysLeft(deadline, '2027-07-19')).toBe(5);
    expect(daysLeft(deadline, '2027-07-24')).toBe(0);
    expect(daysLeft(deadline, '2027-07-26')).toBe(-2);
  });

  it('compares IBANs without spaces and case', () => {
    expect(sameIban('DE89 3704 0044 0532 0130 00', 'de89370400440532013000')).toBe(true);
    expect(sameIban('DE89370400440532013000', 'DE02120300000000202051')).toBe(false);
    expect(sameIban('', '')).toBe(false);
  });
});
