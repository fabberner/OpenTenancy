import { formatDate, formatDateTime, formatDecimal, formatPeriod } from './format';

describe('formatDecimal', () => {
  it('uses the notation of the UI language', () => {
    expect(formatDecimal(1250.5, 'de')).toBe('1.250,5');
    expect(formatDecimal(1250.5, 'en')).toBe('1,250.5');
  });

  it('rounds to the given fraction digits and is empty without value', () => {
    expect(formatDecimal(1.005, 'en', 1)).toBe('1');
    expect(formatDecimal(null, 'de')).toBe('');
    expect(formatDecimal(undefined, 'de')).toBe('');
  });
});

describe('formatDate', () => {
  it('formats the day in the notation of the UI language without shifting it', () => {
    expect(formatDate('2026-12-31', 'de')).toBe('31.12.2026');
    expect(formatDate('2026-01-01', 'en')).toBe('01/01/2026');
    expect(formatDate(undefined, 'de')).toBe('');
  });
});

describe('formatPeriod', () => {
  it('shows open ends as an ellipsis and nothing if both are open', () => {
    expect(formatPeriod('2020-01-01', '2020-12-31', 'de')).toBe('01.01.2020 – 31.12.2020');
    expect(formatPeriod('2020-01-01', undefined, 'de')).toBe('01.01.2020 – …');
    expect(formatPeriod(null, '2020-12-31', 'de')).toBe('… – 31.12.2020');
    expect(formatPeriod(undefined, null, 'de')).toBe('');
  });
});

describe('formatDateTime', () => {
  it('shows the time in Berlin, also across daylight saving time', () => {
    expect(formatDateTime('2026-11-19T09:05:00Z', 'de')).toBe('19.11.2026, 10:05');
    expect(formatDateTime('2026-07-01T22:30:00Z', 'de')).toBe('02.07.2026, 00:30');
    expect(formatDateTime(null, 'de')).toBe('');
  });
});
