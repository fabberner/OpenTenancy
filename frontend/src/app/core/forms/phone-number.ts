import { ValidatorFn } from '@angular/forms';
import { isValidPhoneNumber, parsePhoneNumberWithError } from 'libphonenumber-js/max';

/**
 * Phone numbers like the backend's PhoneNumbers (ADR-023): numbers without country code are German; the backend
 * stores valid numbers in the international format. The full metadata ("max") checks number ranges like Google's
 * libphonenumber; it is loaded only with the forms that import this file.
 */
const DEFAULT_COUNTRY = 'DE';
const ALLOWED = /^\+?[0-9 ()/.-]{3,40}$/;

/** A valid phone number; empty is valid (optional fields). */
export const phoneNumber: ValidatorFn = (control) => {
  const value = ((control.value as string | null) ?? '').trim();
  return value === '' || isValidPhone(value) ? null : { phone: true };
};

/** The number in the international format ("+49 30 1234567") if valid, otherwise unchanged. */
export function formatPhoneNumber(value: string): string {
  const trimmed = value.trim();
  if (!isValidPhone(trimmed)) {
    return value;
  }
  return parsePhoneNumberWithError(trimmed, DEFAULT_COUNTRY).formatInternational();
}

function isValidPhone(value: string): boolean {
  return ALLOWED.test(value) && isValidPhoneNumber(value, DEFAULT_COUNTRY);
}
