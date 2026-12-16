import { HttpErrorResponse } from '@angular/common/http';
import { AbstractControl, FormGroup } from '@angular/forms';

/** Codes in the `code` property of the backend's problem details (backend: ProblemCodes). */
export const PROBLEM_CODES = {
  validationFailed: 'VALIDATION_FAILED',
  concurrentModification: 'CONCURRENT_MODIFICATION',
  invalidSort: 'INVALID_SORT',
} as const;

export interface FieldViolation {
  /** JSON path of the field, e.g. `name` or `addresses[0].zipCode`; null for object-level errors. */
  readonly field: string | null;
  /** Constraint name, e.g. `NotBlank`. */
  readonly code: string;
}

/** Problem details (RFC 9457) as returned by the backend. */
export interface Problem {
  readonly status: number;
  readonly code?: string;
  readonly detail?: string;
  readonly errors?: readonly FieldViolation[];
  /** The id of the request in the server log (requirement 128). */
  readonly requestId?: string;
}

/**
 * The problem details of a failed API call, or null for other errors (e.g. network). Calls without
 * response body (e.g. DELETE) are made with responseType 'text', so the body may be JSON text.
 */
export function problemOf(error: unknown): Problem | null {
  if (!(error instanceof HttpErrorResponse)) {
    return null;
  }
  const body = typeof error.error === 'string' ? parseJson(error.error) : error.error;
  if (typeof body !== 'object' || body === null) {
    return null;
  }
  return { ...(body as Partial<Problem>), status: error.status } as Problem;
}

function parseJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

/**
 * Shows validation errors of the backend at the matching form controls as `{ server: code }`.
 * The error disappears with the next change of the value. Returns the violations without a
 * matching control, so the caller can show them in a general message.
 */
export function applyServerErrors(form: FormGroup, problem: Problem): FieldViolation[] {
  const unmatched: FieldViolation[] = [];
  for (const violation of problem.errors ?? []) {
    const control: AbstractControl | null = violation.field
      ? form.get(violation.field.replaceAll(/\[(\d+)]/g, '.$1'))
      : null;
    if (control) {
      control.setErrors({ ...control.errors, server: violation.code });
      control.markAsTouched();
    } else {
      unmatched.push(violation);
    }
  }
  return unmatched;
}
