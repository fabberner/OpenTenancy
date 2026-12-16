import { EnvironmentInjector, runInInjectionContext } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Route, Router, UrlTree } from '@angular/router';

import { routes } from './app.routes';

describe('routes', () => {
  it('redirects the old document inbox to the inbox tab of "Documents" (requirement 166)', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const shell = routes.find((route) => route.path === '' && route.children);
    const inbox = shell?.children?.find((route: Route) => route.path === 'document-inbox');
    const redirect = inbox?.redirectTo as () => UrlTree;

    const target = runInInjectionContext(TestBed.inject(EnvironmentInjector), () => redirect());

    expect(TestBed.inject(Router).serializeUrl(target)).toBe('/documents?tab=inbox');
  });
});
