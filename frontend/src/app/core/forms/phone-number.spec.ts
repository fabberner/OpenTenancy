import { FormControl } from '@angular/forms';

import { formatPhoneNumber, phoneNumber } from './phone-number';
import { validationMessage } from './validation-messages';

describe('phone numbers', () => {
  it.each([
    ['030 1234567', '+49 30 1234567'],
    ['030/1234567', '+49 30 1234567'],
    ['0171-7654321', '+49 171 7654321'],
    ['+49 (0)171 7654321', '+49 171 7654321'],
    ['0049 171 7654321', '+49 171 7654321'],
    ['+43 664 1234567', '+43 664 1234567'],
  ])('accepts %s and formats it as %s, like the backend', (input, formatted) => {
    expect(new FormControl(input, [phoneNumber]).errors).toBeNull();
    expect(formatPhoneNumber(input)).toBe(formatted);
  });

  it.each(['see note', '123', '0171 12', '0800-FLOWERS', '+49 171 7654321 ext'])(
    'rejects %s and keeps it unchanged',
    (input) => {
      expect(new FormControl(input, [phoneNumber]).errors).toEqual({ phone: true });
      expect(formatPhoneNumber(input)).toBe(input);
    },
  );

  it('accepts an empty field and has a message', () => {
    expect(new FormControl('', [phoneNumber]).errors).toBeNull();
    expect(validationMessage({ phone: true })).toEqual({ key: 'validation.phone' });
    expect(validationMessage({ server: 'PhoneNumber' })).toEqual({ key: 'validation.phone' });
  });
});
