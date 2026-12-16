import { HttpErrorResponse } from '@angular/common/http';
import { FormArray, FormControl, FormGroup } from '@angular/forms';

import { applyServerErrors, problemOf } from './problem';

describe('problem details', () => {
  it('reads the problem from a failed API call', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: { status: 409, code: 'CONCURRENT_MODIFICATION', detail: 'changed' },
    });

    expect(problemOf(error)).toEqual({
      status: 409,
      code: 'CONCURRENT_MODIFICATION',
      detail: 'changed',
    });
  });

  it('reads problem details sent as text (calls without response body)', () => {
    const error = new HttpErrorResponse({
      status: 409,
      error: '{"status":409,"code":"PROPERTY_HAS_UNITS"}',
    });

    expect(problemOf(error)).toEqual({ status: 409, code: 'PROPERTY_HAS_UNITS' });
  });

  it('returns null for errors without problem details', () => {
    expect(problemOf(new Error('network'))).toBeNull();
    expect(problemOf(new HttpErrorResponse({ status: 0, error: null }))).toBeNull();
    expect(problemOf(new HttpErrorResponse({ status: 502, error: 'Bad Gateway' }))).toBeNull();
  });

  it('shows server errors at the matching controls, including array elements', () => {
    const form = new FormGroup({
      name: new FormControl('x'),
      addresses: new FormArray([new FormGroup({ zipCode: new FormControl('1') })]),
    });

    const unmatched = applyServerErrors(form, {
      status: 400,
      code: 'VALIDATION_FAILED',
      errors: [
        { field: 'name', code: 'Size' },
        { field: 'addresses[0].zipCode', code: 'Pattern' },
        { field: 'unknown', code: 'NotNull' },
        { field: null, code: 'ValidPeriod' },
      ],
    });

    expect(form.get('name')?.errors).toEqual({ server: 'Size' });
    expect(form.get('name')?.touched).toBe(true);
    expect(form.get('addresses.0.zipCode')?.errors).toEqual({ server: 'Pattern' });
    expect(unmatched).toEqual([
      { field: 'unknown', code: 'NotNull' },
      { field: null, code: 'ValidPeriod' },
    ]);
  });

  it('removes the server error with the next change', () => {
    const form = new FormGroup({ name: new FormControl('x') });
    applyServerErrors(form, { status: 400, errors: [{ field: 'name', code: 'Size' }] });

    form.get('name')?.setValue('y');

    expect(form.get('name')?.errors).toBeNull();
  });
});
