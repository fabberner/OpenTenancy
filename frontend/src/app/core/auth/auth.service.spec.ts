import { TestBed } from '@angular/core/testing';
import { OidcSecurityService } from 'angular-auth-oidc-client';
import { BehaviorSubject, of } from 'rxjs';

import { AuthService } from './auth.service';

describe('AuthService', () => {
  const userData$ = new BehaviorSubject<{ userData: unknown }>({ userData: null });
  const isAuthenticated$ = new BehaviorSubject({ isAuthenticated: false });
  const oidc = { userData$, isAuthenticated$, logoff: vi.fn(() => of(null)) };

  beforeEach(() => {
    oidc.logoff.mockClear();
    TestBed.configureTestingModule({
      providers: [{ provide: OidcSecurityService, useValue: oidc }],
    });
  });

  it('has no display name before login', () => {
    userData$.next({ userData: null });
    expect(TestBed.inject(AuthService).displayName()).toBeNull();
  });

  it('uses the name claim, falling back to the username', () => {
    const service = TestBed.inject(AuthService);

    userData$.next({ userData: { name: 'Alice Admin', preferred_username: 'admin.a' } });
    expect(service.displayName()).toBe('Alice Admin');

    userData$.next({ userData: { preferred_username: 'admin.a' } });
    expect(service.displayName()).toBe('admin.a');
  });

  it('knows whether there is a login', () => {
    const service = TestBed.inject(AuthService);

    isAuthenticated$.next({ isAuthenticated: false });
    expect(service.authenticated()).toBe(false);
    isAuthenticated$.next({ isAuthenticated: true });
    expect(service.authenticated()).toBe(true);
  });

  it('logs out via the OIDC library', () => {
    TestBed.inject(AuthService).logout();
    expect(oidc.logoff).toHaveBeenCalledOnce();
  });
});
