import { Api } from '../api';
import { SecurityContext } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { TranslocoService } from '@jsverse/transloco';
import { SANITIZE, provideMarkdown } from 'ngx-markdown';

import { translocoTesting } from '../../testing/transloco-testing';
import { HelpContentService } from './help-content.service';
import { HelpPage } from './help-page';

const SOURCES: Record<string, string> = {
  'en/getting-started': [
    '# Getting started',
    'Read the [glossary](glossary.md#leases).',
    '## Roles {#roles}',
    'Who may do what.',
    '## Forms {#forms}',
    '| Field | Meaning |',
    '|---|---|',
    '| Name | The name |',
  ].join('\n'),
  'de/getting-started':
    '# Erste Schritte\n## Rollen {#roles}\nWer was darf.\n## Formulare {#forms}\nText.',
  'en/glossary': '# Glossary\n## Leases {#leases}\nTerms.',
};

async function waitFor(condition: () => boolean): Promise<void> {
  for (let attempt = 0; attempt < 50 && !condition(); attempt++) {
    await new Promise((resolve) => setTimeout(resolve, 10));
  }
}

describe('HelpPage', () => {
  let load: ReturnType<typeof vi.fn<(language: string, id: string) => Promise<string>>>;

  async function open(url: string) {
    load = vi.fn((language: string, id: string) => {
      const source = SOURCES[`${language}/${id}`];
      return source ? Promise.resolve(source) : Promise.reject(new Error('404'));
    });
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter(
          [
            { path: 'help', component: HelpPage },
            { path: 'help/:chapter', component: HelpPage },
          ],
          withComponentInputBinding(),
        ),
        provideMarkdown({ sanitize: { provide: SANITIZE, useValue: SecurityContext.HTML } }),
        {
          provide: HelpContentService,
          useValue: {
            load,
            search: vi.fn(() => Promise.resolve([])),
            mobileVariants: () => Promise.resolve(new Set(['shot'])),
          },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
        {
          provide: Api,
          useValue: {
            invoke: vi.fn(() =>
              Promise.resolve({
                version: '2026.12.0-alpha.1',
                license: 'AGPL-3.0-only',
                sourceUrl: 'https://github.com/fabberner/OpenTenancy/tree/v2026.12.0-alpha.1',
              }),
            ),
          },
        },
      ],
    });
    const harness = await RouterTestingHarness.create(url);
    const element = harness.routeNativeElement as HTMLElement;
    await waitFor(() => element.querySelector('.help-markdown h1') !== null);
    harness.detectChanges();
    return { harness, element };
  }

  it('shows the installed version and the link to its source below the chapters (requirements 080, 101)', async () => {
    const { harness, element } = await open('/help');
    await waitFor(() => element.querySelector('[data-testid="help-version"]') !== null);
    harness.detectChanges();
    expect(element.querySelector('[data-testid="help-version"]')?.textContent).toContain(
      'Version 2026.12.0-alpha.1',
    );
    expect(element.querySelector('[data-testid="help-source"]')?.getAttribute('href')).toBe(
      'https://github.com/fabberner/OpenTenancy/tree/v2026.12.0-alpha.1',
    );
  });

  it('opens the start chapter with anchors and a table of contents', async () => {
    const { element } = await open('/help');

    expect(load).toHaveBeenCalledWith('en', 'getting-started');
    expect(element.querySelector('h1')?.textContent).toBe('Getting started');
    expect(element.querySelector('h2#roles')?.textContent).toBe('Roles');
    expect(element.querySelector('.table-scroll table')).not.toBeNull();
    const toc = Array.from(element.querySelectorAll('.toc a')).map((a) => a.textContent?.trim());
    expect(toc).toEqual(['Roles', 'Forms']);
    expect(
      element
        .querySelector('[data-testid="help-chapter-getting-started"]')
        ?.getAttribute('aria-current'),
    ).toBe('page');
  });

  it('navigates inside the application when a chapter link is clicked', async () => {
    const { element, harness } = await open('/help/getting-started');
    const link = element.querySelector<HTMLAnchorElement>('.help-markdown a');
    expect(link?.getAttribute('href')).toBe('/help/glossary#leases');

    link!.click();
    await waitFor(() => element.querySelector('h2#leases') !== null);
    harness.detectChanges();

    expect(TestBed.inject(Router).url).toBe('/help/glossary#leases');
    expect(element.querySelector('h1')?.textContent).toBe('Glossary');
  });

  it('reloads the chapter in the new language', async () => {
    const { element, harness } = await open('/help/getting-started#forms');

    TestBed.inject(TranslocoService).setActiveLang('de');
    await waitFor(() => element.querySelector('h1')?.textContent === 'Erste Schritte');
    harness.detectChanges();

    expect(load).toHaveBeenCalledWith('de', 'getting-started');
    expect(element.querySelector('h2#forms')?.textContent).toBe('Formulare');
    expect(TestBed.inject(Router).url).toBe('/help/getting-started#forms');
  });

  it('says so for an unknown chapter', async () => {
    const { element } = await open('/help/unknown');
    expect(element.querySelector('[data-testid="help-not-found"]')).not.toBeNull();
    expect(load).not.toHaveBeenCalled();
  });

  it('offers to try again when a chapter cannot be loaded', async () => {
    load = vi.fn();
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter(
          [{ path: 'help/:chapter', component: HelpPage }],
          withComponentInputBinding(),
        ),
        provideMarkdown(),
        {
          provide: HelpContentService,
          useValue: {
            load: vi
              .fn()
              .mockRejectedValueOnce(new Error('offline'))
              .mockResolvedValue('# Glossary'),
            search: vi.fn(),
            mobileVariants: () => Promise.resolve(new Set()),
          },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const harness = await RouterTestingHarness.create('/help/glossary');
    const element = harness.routeNativeElement as HTMLElement;
    await waitFor(() => element.querySelector('[data-testid="help-load-failed"]') !== null);
    harness.detectChanges();
    expect(element.querySelector('[data-testid="help-load-failed"]')).not.toBeNull();

    element.querySelector<HTMLButtonElement>('.chapter button')!.click();
    await waitFor(() => element.querySelector('.help-markdown h1') !== null);
    harness.detectChanges();
    expect(element.querySelector('h1')?.textContent).toBe('Glossary');
  });

  it('lists search hits and opens the section', async () => {
    const { element, harness } = await open('/help');
    const search = TestBed.inject(HelpContentService).search as ReturnType<typeof vi.fn>;
    search.mockResolvedValue([
      {
        chapter: { id: 'glossary', group: 'reference', icon: 'translate', area: 'staff' },
        anchor: 'leases',
        title: 'Leases',
        snippet: 'Terms.',
      },
    ]);

    const input = element.querySelector<HTMLInputElement>('[data-testid="help-search"]')!;
    input.value = 'lease';
    input.dispatchEvent(new Event('input'));
    await waitFor(() => element.querySelector('[data-testid="help-hit"]') !== null);
    harness.detectChanges();
    expect(search).toHaveBeenCalledWith('lease', 'en', 'staff', null);

    element.querySelector<HTMLButtonElement>('[data-testid="help-hit"]')!.click();
    await waitFor(() => element.querySelector('h2#leases') !== null);
    expect(TestBed.inject(Router).url).toBe('/help/glossary#leases');
  });
});
