import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import { Api } from '../../api/api';
import { listPortalCirculars } from '../../api/fn/portal/list-portal-circulars';
import { markPortalCircularRead } from '../../api/fn/portal/mark-portal-circular-read';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PortalNotices } from './portal-notices';

const NOTICES = [
  {
    id: 1,
    subject: 'Wasserabsperrung',
    body: 'Liebe Bewohner,\n\n**Datum:** 12.01.2028',
    propertyName: 'Lindenhof',
    visibleFrom: '2028-01-05',
    visibleTo: '2028-01-13',
    current: true,
    publishedAt: '2028-01-05T09:00:00Z',
  },
  {
    id: 2,
    subject: 'Treppenhausreinigung',
    body: 'Text',
    propertyName: 'Lindenhof',
    visibleFrom: '2027-10-01',
    visibleTo: '2027-10-14',
    current: false,
    publishedAt: '2027-10-01T09:00:00Z',
    readAt: '2027-10-02T09:00:00Z',
  },
];

describe('portal notices (requirement 178)', () => {
  async function render(currentOnly: boolean) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(fn === listPortalCirculars ? NOTICES : undefined),
      ),
    };
    TestBed.configureTestingModule({
      imports: [PortalNotices, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        provideRouter([]),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    const fixture = TestBed.createComponent(PortalNotices);
    fixture.componentRef.setInput('currentOnly', currentOnly);
    await fixture.whenStable();
    fixture.detectChanges();
    return { api, fixture, element: fixture.nativeElement as HTMLElement };
  }

  it('shows only current notices on the start page and links to the older ones', async () => {
    const { element } = await render(true);
    expect(element.querySelector('[data-testid="portal-notice-1"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="portal-notice-2"]')).toBeNull();
    expect(element.querySelector('a[href="/portal/notices"]')).not.toBeNull();
  });

  it('marks an unread notice read when it is opened, once', async () => {
    const { api, fixture, element } = await render(false);
    const header = () =>
      element.querySelector<HTMLElement>(
        '[data-testid="portal-notice-1"] mat-expansion-panel-header',
      )!;
    header().click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(markPortalCircularRead, { id: 1 });
    header().click();
    header().click();
    await fixture.whenStable();
    expect(api.invoke.mock.calls.filter((c) => c[0] === markPortalCircularRead)).toHaveLength(1);
    // An already read notice is not marked again.
    element
      .querySelector<HTMLElement>('[data-testid="portal-notice-2"] mat-expansion-panel-header')!
      .click();
    await fixture.whenStable();
    expect(api.invoke.mock.calls.filter((c) => c[0] === markPortalCircularRead)).toHaveLength(1);
  });
});
