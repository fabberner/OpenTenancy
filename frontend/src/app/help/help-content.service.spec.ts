import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { HELP_CHAPTERS } from './help-chapters';
import { HelpContentService } from './help-content.service';

const CHAPTERS: Record<string, string> = {
  'getting-started': [
    '# Getting started',
    'Welcome to leases.',
    '## Roles {#roles}',
    'The administrator may do everything.',
    '## Kündigung {#notice}',
    'Termination rules.',
  ].join('\n'),
  'whats-new':
    '# What’s new\n## Phase 7 {#phase-7}\nHelp for administrators.\n## Roles for teams {#phase-5}\nNew.',
  glossary: '# Glossary\n## Leases {#leases}\n| Kaution | Deposit |',
};

describe('HelpContentService', () => {
  let service: HelpContentService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(HelpContentService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function answerAll(language = 'en'): void {
    for (const chapter of HELP_CHAPTERS.filter((c) => c.area === 'staff')) {
      for (const request of http.match(`help-content/${language}/${chapter.id}.md`)) {
        // Other chapters are empty, so they never match.
        request.flush(CHAPTERS[chapter.id] ?? '# Chapter');
      }
    }
  }

  it('loads a chapter once per language', async () => {
    const first = service.load('de', 'glossary');
    http.expectOne('help-content/de/glossary.md').flush('# Glossar');
    expect(await first).toBe('# Glossar');
    expect(await service.load('de', 'glossary')).toBe('# Glossar');
    http.expectNone('help-content/de/glossary.md');
  });

  it('loads a chapter again after a failure', async () => {
    const failed = service.load('en', 'glossary');
    http
      .expectOne('help-content/en/glossary.md')
      .flush('', { status: 500, statusText: 'Server error' });
    await expect(failed).rejects.toBeTruthy();

    const retry = service.load('en', 'glossary');
    http.expectOne('help-content/en/glossary.md').flush('# Glossary');
    expect(await retry).toBe('# Glossary');
  });

  it('finds sections in chapter order with a snippet', async () => {
    const result = service.search('administrator', 'en', 'staff', null);
    answerAll();
    const hits = await result;

    expect(hits.map((hit) => [hit.chapter.id, hit.anchor])).toEqual([
      ['getting-started', 'roles'],
      ['whats-new', 'phase-7'],
    ]);
    expect(hits[0].title).toBe('Roles');
    expect(hits[0].snippet).toContain('administrator');
  });

  it('lists title hits before text hits', async () => {
    const result = service.search('teams', 'en', 'staff', null);
    answerAll();
    expect((await result).map((hit) => hit.anchor)).toEqual(['phase-5']);

    // The glossary comes after "Getting started", but its title matches.
    const leases = service.search('leases', 'en', 'staff', null);
    expect((await leases).map((hit) => [hit.chapter.id, hit.anchor])).toEqual([
      ['glossary', 'leases'],
      ['getting-started', null],
    ]);
  });

  it('requires all words and ignores umlauts and case', async () => {
    const result = service.search('KUNDIGUNG rules', 'en', 'staff', null);
    answerAll();
    expect((await result).map((hit) => hit.anchor)).toEqual(['notice']);
  });

  it('does not search for single characters', async () => {
    expect(await service.search('a', 'en', 'staff', null)).toEqual([]);
  });
});
