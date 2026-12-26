import { MediaMatcher } from '@angular/cdk/layout';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { HttpErrorResponse } from '@angular/common/http';

import { Api, getMe, getTaskSummary } from './api';

import { translocoTesting } from '../testing/transloco-testing';
import { App } from './app';
import { AuthService } from './core/auth/auth.service';
import { IDLE_NOTICE_KEY } from './core/auth/idle.service';
import { NAVIGATION, SECONDARY_NAVIGATION } from './core/navigation';

describe('App shell', () => {
  const auth = {
    displayName: signal<string | null>('Alice Admin'),
    authenticated: signal(true),
    logout: vi.fn(),
  };

  afterEach(() => localStorage.clear());

  beforeEach(async () => {
    localStorage.clear();
    auth.logout.mockReset();
    auth.authenticated.set(true);
    await TestBed.configureTestingModule({
      imports: [App, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: auth },
        {
          provide: Api,
          useValue: { invoke: vi.fn().mockResolvedValue({ dueForMe: 2, unassigned: 0 }) },
        },
      ],
    }).compileComponents();
  });

  it('shows the logged-in user and logs out', async () => {
    const { element } = await render();

    expect(element.querySelector('[data-testid="user-name"]')?.textContent).toContain(
      'Alice Admin',
    );
    (element.querySelector('[data-testid="logout"]') as HTMLElement).click();
    await vi.waitFor(() => expect(auth.logout).toHaveBeenCalledOnce());
  });

  it('says why after an automatic logout, once (requirement 149)', async () => {
    sessionStorage.setItem(IDLE_NOTICE_KEY, '30');
    await render();
    await vi.waitFor(() =>
      expect(document.body.textContent).toContain('logged out after 30 minutes'),
    );
    expect(sessionStorage.getItem(IDLE_NOTICE_KEY)).toBeNull();
  });

  it('opens the setup assistant for an administrator of a new organization, once per tab (requirement 154)', async () => {
    sessionStorage.clear();
    const api = TestBed.inject(Api) as unknown as { invoke: ReturnType<typeof vi.fn> };
    api.invoke.mockImplementation((fn: unknown) =>
      Promise.resolve(
        fn === getMe ? { setupPending: true, tour: 'NEW' } : { dueForMe: 0, unassigned: 0 },
      ),
    );
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    await render();
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith('/setup'));
    expect(sessionStorage.getItem('ot.setupShown')).toBe('true');
  });

  async function render() {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('draws no shell before the login, even when the session is known (requirement 086)', async () => {
    auth.authenticated.set(false);
    const api = TestBed.inject(Api) as unknown as { invoke: ReturnType<typeof vi.fn> };
    api.invoke.mockRejectedValue(new HttpErrorResponse({ status: 401 }));
    const { element } = await render();

    expect(element.querySelector('[data-testid="session-loading"]')).not.toBeNull();
    expect(element.querySelector('mat-toolbar')).toBeNull();
    expect(element.querySelector('[data-testid^="nav-"]')).toBeNull();
  });

  it('shows one navigation entry per domain area and the settings', async () => {
    const { element } = await render();

    const links = element.querySelectorAll('a[data-testid^="nav-"]');
    // The Paperless inbox is a tab of "Documents", not a navigation entry (requirement 166).
    expect(links).toHaveLength(NAVIGATION.length + SECONDARY_NAVIGATION.length);
    // Decision 541: 11 entries in four groups with a heading.
    expect(NAVIGATION).toHaveLength(11);
    expect(
      Array.from(element.querySelectorAll('[data-testid^="nav-group-"]')).map((g) =>
        g.textContent?.trim(),
      ),
    ).toEqual(['Portfolio', 'Operations', 'Communication and documents', 'Finance']);
    expect(element.querySelector('[data-testid="nav-communication"]')?.textContent).toContain(
      'Communication',
    );
    expect(element.querySelector('[data-testid="nav-document-inbox"]')).toBeNull();
    expect(element.querySelector('[data-testid="nav-settings"]')?.textContent).toContain(
      'Settings',
    );
    expect(element.querySelector('[data-testid="nav-properties"]')?.textContent).toContain(
      'Properties',
    );
  });

  it('switches the language to German and remembers it', async () => {
    const { fixture, element } = await render();

    (element.querySelector('[data-testid="language-menu"]') as HTMLElement).click();
    await fixture.whenStable();
    (document.querySelector('[data-testid="language-de"]') as HTMLElement).click();
    await fixture.whenStable();

    expect(element.querySelector('[data-testid="nav-properties"]')?.textContent).toContain(
      'Liegenschaften',
    );
    expect(document.documentElement.lang).toBe('de');
    expect(localStorage.getItem('ot.language')).toBe('de');
  });

  it('shows the portal navigation instead of the staff navigation to portal users (ADR-019)', async () => {
    const api = TestBed.inject(Api) as unknown as { invoke: ReturnType<typeof vi.fn> };
    api.invoke.mockImplementation((fn: unknown) =>
      fn === getMe
        ? Promise.reject(new HttpErrorResponse({ status: 403 }))
        : Promise.resolve({ displayName: 'Schulz, Jonas', organizationName: 'Demo A' }),
    );
    const { element } = await render();

    expect(element.querySelector('[data-testid="nav-properties"]')).toBeNull();
    expect(element.querySelector('[data-testid="portal-nav-documents"]')?.textContent).toContain(
      'Documents',
    );
    expect(element.querySelector('[data-testid="portal-nav-tickets"]')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(getTaskSummary);
  });

  for (const [tenant, owner, title] of [
    [true, false, 'Tenant portal'],
    [false, true, 'Owner portal'],
    [true, true, 'Tenant and owner portal'],
  ] as const) {
    it(`names the portal "${title}" for ${tenant ? 'tenants' : ''}${tenant && owner ? ' and ' : ''}${owner ? 'owners' : ''}`, async () => {
      const api = TestBed.inject(Api) as unknown as { invoke: ReturnType<typeof vi.fn> };
      api.invoke.mockImplementation((fn: unknown) =>
        fn === getMe
          ? Promise.reject(new HttpErrorResponse({ status: 403 }))
          : Promise.resolve({ displayName: 'O', organizationName: 'Demo A', tenant, owner }),
      );
      const { element } = await render();

      expect(element.querySelector('[data-testid="portal-title"]')?.textContent?.trim()).toBe(
        title,
      );
    });
  }

  it('lays the navigation over the page on phones (requirement 049)', async () => {
    TestBed.overrideProvider(MediaMatcher, {
      useValue: {
        matchMedia: (query: string) =>
          ({
            matches: query.includes('max-width: 599.98px'),
            media: query,
            addListener: () => undefined,
            removeListener: () => undefined,
          }) as unknown as MediaQueryList,
      },
    });
    const { fixture, element } = await render();
    await fixture.whenStable();

    const sidenav = element.querySelector('mat-sidenav')!;
    expect(sidenav.classList).toContain('mat-drawer-over');
    expect(sidenav.classList).not.toContain('mat-drawer-opened');
  });

  it('keeps the navigation open beside the page on wider screens', async () => {
    const { element } = await render();
    const sidenav = element.querySelector('mat-sidenav')!;
    expect(sidenav.classList).toContain('mat-drawer-side');
    expect(sidenav.classList).toContain('mat-drawer-opened');
  });
});
