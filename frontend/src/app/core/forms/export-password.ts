import { ValidatorFn } from '@angular/forms';

/**
 * Password of a protected export (requirement 206): 10 to 100 printable ASCII characters without spaces, as in the
 * backend – ZIP programs encode other characters differently. Empty is valid (no change).
 */
export const exportPassword: ValidatorFn = (control) => {
  const value = control.value as string;
  return !value || /^[\x21-\x7E]{10,100}$/.test(value) ? null : { exportPassword: true };
};
