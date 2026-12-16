import { type Provider } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { IDBFactory } from 'fake-indexeddb';

import { translocoTesting } from '../../../testing/transloco-testing';
import { deviceId } from './device';
import { KEPT, OfflineSiteInspectionList, startOffline } from './offline-app';
import { type LocalInspection, OfflineStore } from './offline-store';

/** "No connection" with the walk-throughs kept on this device (requirement 223, gap L35). */
function inspection(id: number, device: string, propertyName: string): LocalInspection {
  return {
    id,
    propertyId: id,
    propertyName,
    templateName: 'Yearly walk-through',
    createdAt: '2026-12-10T09:00:00Z',
    buildingIds: [],
    deviceId: device,
    buildings: [],
    units: [],
    items: [
      {
        clientId: `${id}-a`,
        position: 0,
        section: 'Roof',
        text: 'Gutter',
        extra: false,
        photos: [
          { clientId: 'p1', uploaded: false },
          { clientId: 'p2', uploaded: true },
          { clientId: 'p3', uploaded: false },
        ],
      },
    ],
    pending: {},
    deletedItems: [],
    deletedPhotos: [],
    takenOver: false,
    revision: 0,
  };
}

/** Starts the offline app with a fake bootstrap and returns the walk-throughs it would list, or null. */
async function start(kept: LocalInspection[]): Promise<readonly LocalInspection[] | null> {
  const store = new OfflineStore(new IDBFactory());
  for (const item of kept) {
    await store.put(item);
  }
  let listed: readonly LocalInspection[] | null = null;
  const started = await startOffline(store, undefined, async (_root, providers) => {
    const kept = (providers as Provider[]).find(
      (p): p is { provide: unknown; useValue: readonly LocalInspection[] } =>
        typeof p === 'object' && p !== null && 'provide' in p && p.provide === KEPT,
    );
    listed = kept?.useValue ?? null;
  });
  return started ? listed : null;
}

describe('offline app', () => {
  it('lists the walk-throughs of this device, not those of another one', async () => {
    const listed = await start([
      inspection(2, deviceId(), 'Lindenhof'),
      inspection(3, 'another-device', 'Ahornweg'),
      inspection(4, deviceId(), 'Birkenallee'),
    ]);
    expect(listed?.map((i) => i.propertyName)).toEqual(['Birkenallee', 'Lindenhof']);
  });

  it('does not start without walk-throughs of this device, so "No connection" follows', async () => {
    expect(await start([])).toBeNull();
    expect(await start([inspection(3, 'another-device', 'Ahornweg')])).toBeNull();
    expect(await startOffline(new OfflineStore(undefined))).toBe(false);
  });

  it('shows property, template, start and the photos waiting, each linking to its page', async () => {
    TestBed.configureTestingModule({
      imports: [OfflineSiteInspectionList, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: KEPT, useValue: [inspection(4, deviceId(), 'Birkenallee')] },
      ],
    });
    const fixture = TestBed.createComponent(OfflineSiteInspectionList);
    await fixture.whenStable();
    const page = fixture.nativeElement as HTMLElement;

    expect(page.querySelector('h1')?.textContent).toBe('No connection to your installation');
    expect(page.textContent).toContain('Site inspections on this device');
    const row = page.querySelector<HTMLAnchorElement>('[data-testid="offline-site-inspection"]');
    expect(row?.getAttribute('href')).toBe('/site-inspections/4');
    expect(row?.textContent).toContain('Birkenallee');
    expect(row?.textContent).toContain('Yearly walk-through');
    expect(row?.textContent).toMatch(/started on \S*2026/);
    expect(
      page.querySelector('[data-testid="offline-site-inspection-photos"]')?.textContent?.trim(),
    ).toBe('Photos waiting: 2');
  });
});
