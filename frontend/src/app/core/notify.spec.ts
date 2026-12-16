import { TestBed } from '@angular/core/testing';
import { MatSnackBar } from '@angular/material/snack-bar';

import { NOTIFY_DURATION, Notify } from './notify';

describe('Notify', () => {
  const open = vi.fn();

  beforeEach(() => {
    open.mockReset();
    TestBed.configureTestingModule({ providers: [{ provide: MatSnackBar, useValue: { open } }] });
  });

  it('shows confirmations for 4 s', () => {
    TestBed.inject(Notify).confirm('Saved');
    expect(open).toHaveBeenCalledWith('Saved', undefined, { duration: 4000 });
  });

  it('shows errors for 8 s', () => {
    TestBed.inject(Notify).error('Could not save');
    expect(open).toHaveBeenCalledWith('Could not save', undefined, { duration: 8000 });
  });

  it('shows messages with an action for 10 s', () => {
    TestBed.inject(Notify).withAction('Changed by someone else', 'Reload');
    expect(open).toHaveBeenCalledWith('Changed by someone else', 'Reload', { duration: 10000 });
  });

  it('has exactly three durations', () => {
    expect(Object.values(NOTIFY_DURATION)).toEqual([4000, 8000, 10000]);
  });
});
