import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideMarkdown } from 'ngx-markdown';

import { Api, getPortalMe, listPortalCommunities } from '../api';
import { translocoTesting } from '../../testing/transloco-testing';
import { helpChapter, helpChapters } from './help-chapters';
import { HelpContentService } from './help-content.service';
import { HelpPage } from './help-page';
import { portalHelpAudiences } from './portal-help-audiences';

describe('portal help (decision 117)', () => {
  it('offers portal chapters by audience and never staff chapters', () => {
    // "On phone and tablet" (requirement 117) and "Search" (requirement 141) are for every portal reader.
    expect(helpChapters('portal', ['tenant']).map((c) => c.id)).toEqual([
      'portal-tenant',
      'portal-utility-statement',
      'portal-phone-and-tablet',
      'portal-search',
    ]);
    expect(helpChapters('portal', ['owner', 'weg-owner']).map((c) => c.id)).toEqual([
      'portal-owner',
      'portal-phone-and-tablet',
      'portal-search',
    ]);
    expect(helpChapters('portal', ['tenant', 'owner']).map((c) => c.id)).toEqual([
      'portal-tenant',
      'portal-utility-statement',
      'portal-owner',
      'portal-phone-and-tablet',
      'portal-search',
    ]);
    expect(helpChapter('portal-owner', 'portal', ['tenant'])).toBeUndefined();
    expect(helpChapter('getting-started', 'portal', ['tenant'])).toBeUndefined();
  });

  it('derives the audiences from the portal account and the communities', async () => {
    const invoke = vi.fn((fn: unknown) =>
      Promise.resolve(
        fn === getPortalMe
          ? { displayName: 'O', organizationName: 'A', owner: true, tenant: false }
          : [
              { id: 1, name: 'WEG', propertyName: 'P', boardMember: false },
              { id: 2, name: 'WEG 2', propertyName: 'Q', boardMember: true },
            ],
      ),
    );
    TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: { invoke } }] });

    const audiences = await TestBed.runInInjectionContext(() =>
      portalHelpAudiences(undefined as never, undefined as never),
    );

    expect(audiences).toEqual(['owner', 'weg-owner', 'board']);
    expect(invoke).toHaveBeenCalledWith(listPortalCommunities, {});
  });

  it('shows an owner only the owner chapter and hides the WEG sections', async () => {
    const load = vi.fn(() =>
      Promise.resolve(
        [
          '# Owner portal',
          '## Profile {#profile}',
          'For all owners.',
          '<!-- audience: weg-owner -->',
          '## House money account {#house-money}',
          'Only WEG owners.',
          '<!-- /audience -->',
        ].join('\n'),
      ),
    );
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        provideRouter(
          [
            {
              path: 'portal/help',
              data: { helpArea: 'portal', helpAudiences: ['owner'] },
              children: [
                { path: '', component: HelpPage },
                { path: ':chapter', component: HelpPage },
              ],
            },
          ],
          withComponentInputBinding(),
        ),
        provideMarkdown(),
        {
          provide: HelpContentService,
          useValue: { load, search: vi.fn(), mobileVariants: () => Promise.resolve(new Set()) },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const harness = await RouterTestingHarness.create('/portal/help');
    const element = harness.routeNativeElement as HTMLElement;
    await vi.waitFor(() => expect(element.querySelector('h2#profile')).not.toBeNull());
    harness.detectChanges();

    expect(load).toHaveBeenCalledWith('en', 'portal-owner');
    expect(element.querySelector('h2#house-money')).toBeNull();
    expect(element.querySelector('[data-testid="help-chapter-portal-tenant"]')).toBeNull();
    expect(element.querySelector('[data-testid="help-chapter-getting-started"]')).toBeNull();
    expect(
      element.querySelector('[data-testid="help-chapter-portal-owner"]')?.getAttribute('href'),
    ).toBe('/portal/help/portal-owner');
  });
});
