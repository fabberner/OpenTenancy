import { HttpErrorResponse } from '@angular/common/http';
import { IDBFactory } from 'fake-indexeddb';

import type { SiteInspectionResponse } from '../../api';
import { deviceName } from './device';
import { siteInspectionOf } from './offline-app';
import { LocalInspection, OfflineStore, fromServer, hasUnsent } from './offline-store';
import { SyncApi, synchronise } from './site-inspection-sync';

const RESPONSE = {
  id: 7,
  propertyId: 3,
  propertyName: 'Lindenhof',
  templateName: 'Allgemeine Objektbegehung',
  language: 'de',
  buildingIds: [],
  status: 'IN_PROGRESS',
  deviceId: 'phone',
  deviceName: 'iPhone',
  deviceSince: '2026-12-07T08:00:00Z',
  createdAt: '2026-12-07T08:00:00Z',
  defects: 0,
  answered: 0,
  itemCount: 2,
  version: 0,
  items: [
    {
      clientId: 'a',
      position: 0,
      section: 'Treppenhaus',
      text: 'Treppen',
      extra: false,
      photos: [],
    },
    { clientId: 'b', position: 1, section: 'Treppenhaus', text: 'Licht', extra: false, photos: [] },
  ],
} as SiteInspectionResponse;

function offline(): HttpErrorResponse {
  return new HttpErrorResponse({ status: 0 });
}

function fakeApi(): SyncApi & { calls: string[]; down: boolean } {
  const api = {
    calls: [] as string[],
    down: false,
    saveItem: vi.fn(
      async (_id: number, clientId: string, _d: string, body: { result?: string }) => {
        if (api.down) throw offline();
        api.calls.push(`item ${clientId} ${body.result ?? '-'}`);
      },
    ),
    deleteItem: vi.fn(async (_id: number, clientId: string) => {
      if (api.down) throw offline();
      api.calls.push(`delete ${clientId}`);
    }),
    uploadPhoto: vi.fn(async (_id: number, item: string, photo: string) => {
      if (api.down) throw offline();
      api.calls.push(`photo ${item} ${photo}`);
      return 99;
    }),
    deletePhoto: vi.fn(async (_id: number, item: string, photo: string) => {
      if (api.down) throw offline();
      api.calls.push(`delete photo ${item} ${photo}`);
    }),
  };
  return api;
}

async function change(store: OfflineStore, clientId: string, result: 'OK' | 'DEFECT') {
  await store.update(7, (s) => {
    s.items.find((i) => i.clientId === clientId)!.result = result;
    s.revision += 1;
    s.pending[clientId] = s.revision;
  });
}

describe('site inspection offline (requirement 179, ADR-053)', () => {
  let store: OfflineStore;

  beforeEach(async () => {
    store = new OfflineStore(new IDBFactory());
    await store.put(fromServer(RESPONSE, 'phone', [{ id: 1, name: 'Haus A' }]));
  });

  it('keeps results and photos on the device and sends them after the reconnect', async () => {
    const api = fakeApi();
    api.down = true;
    await change(store, 'a', 'DEFECT');
    await store.putPhoto({
      clientId: 'p1',
      inspectionId: 7,
      itemClientId: 'a',
      blob: new Blob(['jpeg'], { type: 'image/jpeg' }),
    });
    await store.update(7, (s) => s.items[0].photos.push({ clientId: 'p1', uploaded: false }));

    expect(await synchronise(store, api, 7)).toBe('offline');
    const kept = (await store.get(7))!;
    expect(kept.items[0].result).toBe('DEFECT');
    expect(hasUnsent(kept)).toBe(true);
    expect(await store.photos(7)).toHaveLength(1);

    api.down = false;
    expect(await synchronise(store, api, 7)).toBe('synced');
    expect(api.calls).toEqual(['item a DEFECT', 'photo a p1']);
    const synced = (await store.get(7))!;
    expect(hasUnsent(synced)).toBe(false);
    expect(synced.items[0].photos[0]).toEqual({ clientId: 'p1', uploaded: true, documentId: 99 });
    // The blob stays for the thumbnail until the walk-through is completed.
    expect(await store.photo('p1')).toBeDefined();
  });

  it('keeps photos as bytes, which Safari also stores in private windows, and reads older blobs', async () => {
    const factory = new IDBFactory();
    const photos = new OfflineStore(factory);
    const photo = { clientId: 'p1', inspectionId: 7, itemClientId: 'a' };
    await photos.putPhoto({ ...photo, blob: new Blob(['jpeg'], { type: 'image/jpeg' }) });
    const db = await new Promise<IDBDatabase>((resolve) => {
      const request = factory.open('ot-site-inspections', 1);
      request.onsuccess = () => resolve(request.result);
    });
    const table = () => db.transaction('photos', 'readwrite').objectStore('photos');
    const raw = await new Promise<Record<string, unknown>>((resolve) => {
      const request = table().get('p1');
      request.onsuccess = () => resolve(request.result);
    });
    expect(raw['blob']).toBeUndefined();
    expect(raw['type']).toBe('image/jpeg');
    const read = (await photos.photo('p1'))!.blob;
    expect(read.type).toBe('image/jpeg');
    expect(await read.text()).toBe('jpeg');

    await new Promise((resolve) => {
      table().put({ ...photo, clientId: 'p0', blob: new Blob(['old']) }).onsuccess = resolve;
    });
    expect((await photos.photos(7)).map((p) => p.clientId)).toEqual(['p0', 'p1']);
    expect((await photos.photo('p0'))!.blob).toBeDefined();
  });

  it('keeps a change made while the previous one is being sent', async () => {
    const api = fakeApi();
    await change(store, 'a', 'OK');
    api.saveItem = vi.fn(async () => {
      // The user changes the point again while the first change is on its way.
      await change(store, 'a', 'DEFECT');
    });
    await synchronise(store, api, 7);
    expect((await store.get(7))!.pending['a']).toBeDefined();
    api.saveItem = vi.fn(async () => undefined);
    await synchronise(store, api, 7);
    expect(api.saveItem).toHaveBeenCalledWith(
      7,
      'a',
      'phone',
      expect.objectContaining({ result: 'DEFECT' }),
    );
    expect((await store.get(7))!.pending).toEqual({});
  });

  it('stops after another device took over and keeps the entries', async () => {
    const api = fakeApi();
    api.saveItem = vi.fn(async () => {
      throw new HttpErrorResponse({
        status: 409,
        error: { code: 'SITE_INSPECTION_OTHER_DEVICE' },
      });
    });
    await change(store, 'b', 'OK');
    expect(await synchronise(store, api, 7)).toBe('takenOver');
    const state = (await store.get(7)) as LocalInspection;
    expect(state.takenOver).toBe(true);
    expect(state.pending['b']).toBeDefined();
    expect(await synchronise(store, api, 7)).toBe('takenOver');
    expect(api.saveItem).toHaveBeenCalledTimes(1);
  });

  it('sends deletions and waits with photos of an extra defect without text', async () => {
    const api = fakeApi();
    await store.update(7, (s) => {
      s.items.push({ clientId: 'x', position: 9, section: '', text: '', extra: true, photos: [] });
      s.items[2].photos.push({ clientId: 'p2', uploaded: false });
      s.deletedPhotos.push({ item: 'a', photo: 'old' });
    });
    await store.putPhoto({
      clientId: 'p2',
      inspectionId: 7,
      itemClientId: 'x',
      blob: new Blob(['x']),
    });
    expect(await synchronise(store, api, 7)).toBe('synced');
    expect(api.calls).toEqual(['delete photo a old']);
    expect(hasUnsent((await store.get(7))!)).toBe(true);
  });

  it('deletes the walk-through with its photos', async () => {
    await store.putPhoto({
      clientId: 'p1',
      inspectionId: 7,
      itemClientId: 'a',
      blob: new Blob(['x']),
    });
    await store.delete(7);
    expect(await store.get(7)).toBeUndefined();
    expect(await store.photos(7)).toEqual([]);
  });

  it('names the device and finds the walk-through of an address', () => {
    expect(
      deviceName(
        'Mozilla/5.0 (iPad; CPU OS 18_0 like Mac OS X) AppleWebKit/605 Version/18 Safari/604',
      ),
    ).toBe('iPad');
    expect(
      deviceName(
        'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537 Chrome/140 Mobile Safari/537',
      ),
    ).toBe('Android phone');
    expect(
      deviceName(
        'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537 Chrome/140 Safari/537',
      ),
    ).toBe('Chrome (Mac)');
    expect(siteInspectionOf('/site-inspections/12')).toBe(12);
    expect(siteInspectionOf('/properties/12')).toBeNull();
  });
});
