import { FormControl } from '@angular/forms';

import { formatIban, ibanValidator, isValidIban, normalizeIban } from './iban';

describe('IBAN', () => {
  it.each(['DE89370400440532013000', 'de89 3704 0044 0532 0130 00', 'AT611904300234573201'])(
    'accepts the valid IBAN %s',
    (iban) => expect(isValidIban(iban)).toBe(true),
  );

  it.each(['DE89370400440532013001', 'DE8937040044', 'XX89370400440532013000', ''])(
    'rejects %j',
    (iban) => expect(isValidIban(iban)).toBe(false),
  );

  it('normalizes and formats in groups of four', () => {
    expect(normalizeIban(' de89 3704 0044 0532 0130 00 ')).toBe('DE89370400440532013000');
    expect(formatIban('DE89370400440532013000')).toBe('DE89 3704 0044 0532 0130 00');
    expect(formatIban('…3000')).toBe('…3000');
    expect(formatIban(undefined)).toBe('');
  });

  it('validates form controls and ignores empty values', () => {
    expect(new FormControl('DE89370400440532013001', [ibanValidator]).errors).toEqual({
      iban: true,
    });
    expect(new FormControl('', [ibanValidator]).errors).toBeNull();
  });
});
