import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

import { LeaseResponse } from '../../api';

/** The due date choices of the lease form (requirement 066); DEFAULT stores no own rule. */
export type RentDueChoice = 'DEFAULT' | NonNullable<LeaseResponse['rentDueRule']>;

export const RENT_DUE_CHOICES: readonly RentDueChoice[] = [
  'DEFAULT',
  'WORKING_DAY',
  'DAY_OF_MONTH',
  'LAST_DAY',
];

/** Highest day a rule accepts; 0 for rules without a day. */
export function maxRentDueDay(choice: RentDueChoice): number {
  switch (choice) {
    case 'WORKING_DAY':
      return 10;
    case 'DAY_OF_MONTH':
      return 28;
    default:
      return 0;
  }
}

/** Checks the day against the chosen rule; on the group with the controls rentDue and rentDueDay. */
export const rentDueDayValid: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const choice = group.get('rentDue')?.value as RentDueChoice | undefined;
  const day = group.get('rentDueDay')?.value as number | null | undefined;
  const max = choice ? maxRentDueDay(choice) : 0;
  if (max === 0) {
    return null;
  }
  return day !== null && day !== undefined && Number.isInteger(day) && day >= 1 && day <= max
    ? null
    : { rentDueDay: { max } };
};

/** The rule and day to send to the API. */
export function rentDueRequest(
  choice: RentDueChoice,
  day: number | null,
): Pick<LeaseResponse, 'rentDueRule' | 'rentDueDay'> {
  if (choice === 'DEFAULT') {
    return {};
  }
  return maxRentDueDay(choice) === 0
    ? { rentDueRule: choice }
    : { rentDueRule: choice, rentDueDay: day ?? undefined };
}

/** Transloco key and parameters to show the due date of a lease. */
export function rentDueText(lease: Pick<LeaseResponse, 'rentDueRule' | 'rentDueDay'>): {
  key: string;
  params: Record<string, unknown>;
} {
  return {
    key: 'leases.rentDue.show.' + (lease.rentDueRule ?? 'DEFAULT'),
    params: { day: lease.rentDueDay },
  };
}
