import { FormControl, FormGroup } from '@angular/forms';

import { RentDueChoice, rentDueDayValid, rentDueRequest, rentDueText } from './rent-due';

describe('rent due date of a lease (requirement 066)', () => {
  const group = (choice: RentDueChoice, day: number | null) =>
    new FormGroup(
      { rentDue: new FormControl(choice), rentDueDay: new FormControl(day) },
      { validators: rentDueDayValid },
    );

  it('checks the day against the rule', () => {
    expect(group('DEFAULT', null).valid).toBe(true);
    expect(group('LAST_DAY', null).valid).toBe(true);
    expect(group('WORKING_DAY', 10).valid).toBe(true);
    expect(group('WORKING_DAY', 11).hasError('rentDueDay')).toBe(true);
    expect(group('DAY_OF_MONTH', 28).valid).toBe(true);
    expect(group('DAY_OF_MONTH', 29).hasError('rentDueDay')).toBe(true);
    expect(group('DAY_OF_MONTH', null).hasError('rentDueDay')).toBe(true);
  });

  it('sends no rule for the default and no day for the last day', () => {
    expect(rentDueRequest('DEFAULT', 5)).toEqual({});
    expect(rentDueRequest('LAST_DAY', 5)).toEqual({ rentDueRule: 'LAST_DAY' });
    expect(rentDueRequest('WORKING_DAY', 3)).toEqual({ rentDueRule: 'WORKING_DAY', rentDueDay: 3 });
  });

  it('names the rule of a lease', () => {
    expect(rentDueText({})).toEqual({
      key: 'leases.rentDue.show.DEFAULT',
      params: { day: undefined },
    });
    expect(rentDueText({ rentDueRule: 'DAY_OF_MONTH', rentDueDay: 15 })).toEqual({
      key: 'leases.rentDue.show.DAY_OF_MONTH',
      params: { day: 15 },
    });
  });
});
