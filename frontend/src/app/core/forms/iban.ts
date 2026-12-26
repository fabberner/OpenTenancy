import { ValidatorFn } from '@angular/forms';

/** Without spaces, upper case (like the backend's Iban.normalize). */
export function normalizeIban(value: string): string {
  return value.replaceAll(/\s/g, '').toUpperCase();
}

/** Format and checksum (ISO 13616, mod 97), like the backend's @ValidIban. */
export function isValidIban(value: string): boolean {
  const iban = normalizeIban(value);
  if (!/^[A-Z]{2}\d{2}[A-Z0-9]{11,30}$/.test(iban)) {
    return false;
  }
  const rearranged = iban.slice(4) + iban.slice(0, 4);
  const digits = [...rearranged]
    .map((c) => (/[A-Z]/.test(c) ? String(c.charCodeAt(0) - 55) : c))
    .join('');
  return BigInt(digits) % 97n === 1n;
}

export const ibanValidator: ValidatorFn = (control) => {
  const value = (control.value as string | null) ?? '';
  return value.trim() === '' || isValidIban(value) ? null : { iban: true };
};

/** Groups of four for display: DE89 3704 0044 0532 0130 00; a shortened one (…3000) stays as it is. */
export function formatIban(value: string | null | undefined): string {
  if (value?.startsWith('…')) {
    return value;
  }
  return value ? normalizeIban(value).replaceAll(/(.{4})(?=.)/g, '$1 ') : '';
}
