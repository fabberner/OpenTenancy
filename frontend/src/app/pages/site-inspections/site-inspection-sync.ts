import { HttpErrorResponse } from '@angular/common/http';

import { problemOf } from '../../core/forms/problem';
import { LocalInspection, LocalItem, OfflineStore } from './offline-store';

/** The body of an item change as the server takes it. */
export interface ItemChange {
  readonly position?: number;
  readonly section?: string;
  readonly text?: string;
  readonly result?: 'OK' | 'DEFECT' | 'NOT_CHECKED';
  readonly note?: string;
  readonly place?: string;
  readonly buildingId?: number;
  readonly unitId?: number;
  readonly priority?: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT';
}

/** The calls the synchronisation needs; the page passes the generated API client in. */
export interface SyncApi {
  saveItem(id: number, clientId: string, deviceId: string, body: ItemChange): Promise<unknown>;
  deleteItem(id: number, clientId: string, deviceId: string): Promise<unknown>;
  uploadPhoto(
    id: number,
    itemClientId: string,
    photoClientId: string,
    deviceId: string,
    file: Blob,
  ): Promise<number>;
  deletePhoto(
    id: number,
    itemClientId: string,
    photoClientId: string,
    deviceId: string,
  ): Promise<unknown>;
}

/**
 * The outcome of a run: everything sent; no network; another device took over (decision 495); refused by the
 * server for good (e.g. property deleted) – the data stays on the device for download.
 */
export type SyncOutcome = 'synced' | 'offline' | 'takenOver' | 'failed';

export function itemChange(item: LocalItem): ItemChange {
  return {
    position: item.position,
    section: item.section,
    text: item.text,
    result: item.result,
    note: item.note,
    place: item.place,
    buildingId: item.buildingId,
    unitId: item.unitId,
    priority: item.priority,
  };
}

/** Whether an error means "no connection" (no response, or a gateway in front of the installation). */
export function isOffline(error: unknown): boolean {
  if (!(error instanceof HttpErrorResponse)) {
    return true;
  }
  return error.status === 0 || error.status === 502 || error.status === 503 || error.status === 504;
}

/**
 * Sends what the server does not have yet (ADR-053): item changes one by one, then photos one by one, then
 * deletions. Every call is idempotent by its client ID, so a call repeated after a lost answer is harmless.
 */
export async function synchronise(
  store: OfflineStore,
  api: SyncApi,
  id: number,
): Promise<SyncOutcome> {
  let state = await store.get(id);
  if (!state) {
    return 'synced';
  }
  if (state.takenOver) {
    return 'takenOver';
  }
  if (state.failed) {
    return 'failed';
  }
  try {
    for (const [clientId, revision] of Object.entries(state.pending)) {
      const item = state.items.find((i) => i.clientId === clientId);
      if (item && !(item.extra && !item.text.trim())) {
        await api.saveItem(id, clientId, state.deviceId, itemChange(item));
      }
      state = await sent(store, id, (s) => {
        if (s.pending[clientId] === revision) {
          delete s.pending[clientId];
        }
      });
    }
    for (const item of state.items) {
      // An extra defect without text is not on the server yet; its photos wait for it.
      if (item.extra && !item.text.trim()) {
        continue;
      }
      for (const photo of item.photos.filter((p) => !p.uploaded)) {
        const stored = await store.photo(photo.clientId);
        if (!stored) {
          continue;
        }
        const documentId = await api.uploadPhoto(
          id,
          item.clientId,
          photo.clientId,
          state.deviceId,
          stored.blob,
        );
        state = await sent(store, id, (s) => markUploaded(s, photo.clientId, documentId));
      }
    }
    for (const removed of state.deletedPhotos) {
      await api.deletePhoto(id, removed.item, removed.photo, state.deviceId);
      state = await sent(store, id, (s) => {
        s.deletedPhotos = s.deletedPhotos.filter((d) => d.photo !== removed.photo);
      });
    }
    for (const clientId of state.deletedItems) {
      await api.deleteItem(id, clientId, state.deviceId);
      state = await sent(store, id, (s) => {
        s.deletedItems = s.deletedItems.filter((d) => d !== clientId);
      });
    }
    return 'synced';
  } catch (error) {
    if (isOffline(error)) {
      return 'offline';
    }
    const code = problemOf(error)?.code;
    if (code === 'SITE_INSPECTION_OTHER_DEVICE') {
      await store.update(id, (s) => (s.takenOver = true));
      return 'takenOver';
    }
    await store.update(id, (s) => (s.failed = code ?? String((error as HttpErrorResponse).status)));
    return 'failed';
  }
}

async function sent(
  store: OfflineStore,
  id: number,
  change: (s: LocalInspection) => void,
): Promise<LocalInspection> {
  const updated = await store.update(id, change);
  if (!updated) {
    throw new Error('The walk-through was removed from the device');
  }
  return updated;
}

function markUploaded(state: LocalInspection, photoClientId: string, documentId: number): void {
  for (const item of state.items) {
    item.photos = item.photos.map((p) =>
      p.clientId === photoClientId ? { ...p, uploaded: true, documentId } : p,
    );
  }
}
