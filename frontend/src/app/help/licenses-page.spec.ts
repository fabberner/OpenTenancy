import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { translocoTesting } from '../../testing/transloco-testing';
import { LicensesPage, ThirdPartyNotices } from './licenses-page';

describe('LicensesPage', () => {
  const notices: ThirdPartyNotices = {
    frontend: [
      {
        name: '@angular/core',
        version: '22.2.0',
        license: 'MIT',
        url: 'https://github.com/angular/angular',
      },
      {
        name: 'rxjs',
        version: '7.8.2',
        license: 'Apache-2.0',
        url: 'https://github.com/reactivex/rxjs',
      },
    ],
    backend: [
      {
        name: 'org.liquibase:liquibase-core',
        version: '5.0.4',
        license: 'Functional Source License, Version 1.1, ALv2 Future License',
        url: '',
      },
    ],
    other: [],
  };

  async function render() {
    await TestBed.configureTestingModule({
      imports: [LicensesPage, translocoTesting()],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(LicensesPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/licenses.json').flush(notices);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows the copyright and the components of each part with their licenses', async () => {
    const { element, byTestId } = await render();

    expect(byTestId('licenses-copyright')!.textContent).toContain('Fabian Berner');
    expect(byTestId('licenses-frontend')!.textContent).toContain('Web application (2)');
    expect(byTestId('licenses-frontend')!.querySelector('a')!.getAttribute('href')).toBe(
      'https://github.com/angular/angular',
    );
    expect(byTestId('licenses-backend')!.textContent).toContain('Functional Source License');
    // A component without a link is shown as text; empty parts are left out.
    expect(byTestId('licenses-backend')!.querySelector('a')).toBeNull();
    expect(byTestId('licenses-other')).toBeNull();
    expect(element.querySelectorAll('tbody tr')).toHaveLength(3);
  });

  it('filters by component or license', async () => {
    const { fixture, element, byTestId } = await render();

    const search = byTestId('licenses-search') as HTMLInputElement;
    search.value = 'apache';
    search.dispatchEvent(new Event('input'));
    await fixture.whenStable();

    expect(element.querySelectorAll('tbody tr')).toHaveLength(1);
    expect(byTestId('licenses-backend')).toBeNull();
  });
});
