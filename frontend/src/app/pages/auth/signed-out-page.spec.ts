import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { IDLE_NOTICE_KEY, RETURN_KEY, SIGNED_OUT_KEY } from '../../core/auth/idle.service';
import { SignedOutPage } from './signed-out-page';

describe('SignedOutPage', () => {
  let navigate: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      imports: [SignedOutPage],
      providers: [provideRouter([])],
    });
    navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
  });

  it('after an automatic logout leads straight back to the page the user was on and keeps the reason', () => {
    sessionStorage.setItem(SIGNED_OUT_KEY, '30');
    sessionStorage.setItem(RETURN_KEY, '/leases/7');
    TestBed.createComponent(SignedOutPage).detectChanges();
    expect(navigate).toHaveBeenCalledWith('/leases/7', { replaceUrl: true });
    // The reason is shown as a message after the next login, once.
    expect(sessionStorage.getItem(IDLE_NOTICE_KEY)).toBe('30');
    expect(sessionStorage.getItem(SIGNED_OUT_KEY)).toBeNull();
  });

  it('after a logout of the user leads to the start page without a reason', () => {
    TestBed.createComponent(SignedOutPage).detectChanges();
    expect(navigate).toHaveBeenCalledWith('/', { replaceUrl: true });
    expect(sessionStorage.getItem(IDLE_NOTICE_KEY)).toBeNull();
  });

  it('never leads to another site', () => {
    sessionStorage.setItem(RETURN_KEY, '//evil.example/path');
    TestBed.createComponent(SignedOutPage).detectChanges();
    expect(navigate).toHaveBeenCalledWith('/', { replaceUrl: true });
  });
});
