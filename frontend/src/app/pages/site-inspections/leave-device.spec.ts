import { Injector } from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { IDBFactory } from 'fake-indexeddb';

import { leaveDevice } from './leave-device';
import { LocalInspection, OfflineStore } from './offline-store';
import { SITE_INSPECTION_STORE } from './site-inspections';

describe('leaveDevice', () => {
  let store: OfflineStore;
  const open = vi.fn();
  const dialog = { open } as unknown as MatDialog;

  const inspection = (id: number, pending: Record<string, number>): LocalInspection =>
    ({ id, items: [], pending, deletedItems: [], deletedPhotos: [] }) as unknown as LocalInspection;

  function leave(): Promise<boolean> {
    return leaveDevice(
      dialog,
      Injector.create({ providers: [{ provide: SITE_INSPECTION_STORE, useValue: store }] }),
    );
  }

  beforeEach(() => {
    open.mockReset();
    store = new OfflineStore(new IDBFactory() as unknown as globalThis.IDBFactory);
  });

  it('removes sent walk-throughs and their photos without asking', async () => {
    await store.put(inspection(1, {}));
    await store.putPhoto({ clientId: 'p', inspectionId: 1, itemClientId: 'i', blob: new Blob() });

    expect(await leave()).toBe(true);
    expect(open).not.toHaveBeenCalled();
    expect(await store.all()).toEqual([]);
    expect(await store.photo('p')).toBeUndefined();
  });

  it('asks before unsent entries are lost and keeps them when the user stays', async () => {
    await store.put(inspection(1, { item: 1 }));
    open.mockReturnValue({ afterClosed: () => of(false) });

    expect(await leave()).toBe(false);
    expect(await store.all()).toHaveLength(1);

    open.mockReturnValue({ afterClosed: () => of(true) });
    expect(await leave()).toBe(true);
    expect(await store.all()).toEqual([]);
  });
});
