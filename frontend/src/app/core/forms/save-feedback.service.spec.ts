import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { FormControl, FormGroup } from '@angular/forms';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Subject } from 'rxjs';

import { translocoTesting } from '../../../testing/transloco-testing';
import { SaveFeedback } from './save-feedback.service';

describe('SaveFeedback', () => {
  const action = new Subject<void>();
  const snackBar = { open: vi.fn(() => ({ onAction: () => action })) };
  let feedback: SaveFeedback;
  let form: FormGroup;
  const reload = vi.fn();

  beforeEach(() => {
    snackBar.open.mockClear();
    reload.mockReset();
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [{ provide: MatSnackBar, useValue: snackBar }],
    });
    feedback = TestBed.inject(SaveFeedback);
    form = new FormGroup({ name: new FormControl('x') });
  });

  function problem(status: number, body: object) {
    return new HttpErrorResponse({ status, error: { status, ...body } });
  }

  it('confirms a successful save', () => {
    feedback.saved();

    expect(snackBar.open).toHaveBeenCalledWith('Changes saved.', undefined, { duration: 4000 });
  });

  it('offers to reload after a concurrent modification', () => {
    feedback.failed(problem(409, { code: 'CONCURRENT_MODIFICATION' }), form, reload);

    expect(snackBar.open).toHaveBeenCalledWith(
      expect.stringContaining('changed this record in the meantime'),
      'Reload',
      { duration: 10000 },
    );
    expect(reload).not.toHaveBeenCalled();
    action.next();
    expect(reload).toHaveBeenCalledOnce();
  });

  it('shows validation errors at the fields without a general message', () => {
    feedback.failed(
      problem(400, { code: 'VALIDATION_FAILED', errors: [{ field: 'name', code: 'Size' }] }),
      form,
      reload,
    );

    expect(form.get('name')?.errors).toEqual({ server: 'Size' });
    expect(snackBar.open).not.toHaveBeenCalled();
  });

  it('shows a general message for errors that do not belong to a field', () => {
    feedback.failed(
      problem(400, { code: 'VALIDATION_FAILED', errors: [{ field: null, code: 'X' }] }),
      form,
      reload,
    );
    feedback.failed(new Error('network'), form, reload);

    expect(snackBar.open).toHaveBeenCalledTimes(2);
    expect(snackBar.open).toHaveBeenLastCalledWith('The changes could not be saved.', undefined, {
      duration: 8000,
    });
  });

  it('explains known conflicts and works without a form', () => {
    feedback.failed(problem(409, { code: 'PROPERTY_ARCHIVED' }), undefined, reload);

    expect(snackBar.open).toHaveBeenCalledWith(
      'The property is archived. Restore it before changing it.',
      undefined,
      { duration: 8000 },
    );
  });

  it('names a broken template with its language, and the letter layout (requirement 217)', () => {
    feedback.failed(
      problem(409, { code: 'TEMPLATE_BROKEN', template: 'UTILITY_STATEMENT', language: 'en' }),
      undefined,
      reload,
    );
    expect(snackBar.open).toHaveBeenLastCalledWith(
      'The template “Utility statement” (English) has errors. Fix or reset it under Settings › Templates.',
      undefined,
      { duration: 8000 },
    );
    expect(
      feedback.conflictMessage(problem(409, { code: 'TEMPLATE_BROKEN', template: 'LAYOUT' })),
    ).toContain('“Letter layout” has errors');
    // Without the name: the general text of the code.
    expect(feedback.conflictMessage(problem(409, { code: 'TEMPLATE_BROKEN' }))).toContain(
      'must be fixed in the settings',
    );
    expect(feedback.conflictMessage(problem(409, { code: 'UNKNOWN_CODE' }))).toBeNull();
    expect(feedback.conflictMessage(problem(400, { code: 'PROPERTY_ARCHIVED' }))).toBeNull();
  });

  it('shows a general message for validation errors without a form', () => {
    feedback.failed(
      problem(400, { code: 'VALIDATION_FAILED', errors: [{ field: 'name', code: 'X' }] }),
      undefined,
      reload,
    );

    expect(snackBar.open).toHaveBeenCalledWith('The changes could not be saved.', undefined, {
      duration: 8000,
    });
  });

  it('names the request of an unexpected error for the operator (requirement 128)', () => {
    feedback.failed(problem(500, { requestId: '4f2c9a1b77de0a11' }), form, reload);
    expect(snackBar.open).toHaveBeenLastCalledWith(
      'The changes could not be saved. Reference: 4f2c9a1b77de0a11',
      'Close',
      { duration: 10000 },
    );

    // Refused requests are no faults: no reference.
    feedback.failed(problem(403, { requestId: 'aaaaaaaaaaaaaaaa' }), form, reload);
    expect(snackBar.open).toHaveBeenLastCalledWith('The changes could not be saved.', undefined, {
      duration: 8000,
    });
  });
});
