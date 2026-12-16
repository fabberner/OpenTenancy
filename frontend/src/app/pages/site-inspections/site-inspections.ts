import { InjectionToken } from '@angular/core';

import {
  Api,
  SiteInspectionResponse,
  deleteSiteInspectionItem,
  deleteSiteInspectionPhoto,
  getProperty,
  listUnits,
  saveSiteInspectionItem,
  uploadSiteInspectionPhoto,
} from '../../api';
import { deviceId } from './device';
import { LocalInspection, OfflineStore, Place, fromServer } from './offline-store';
import { SyncApi } from './site-inspection-sync';

/** The walk-throughs on this device; tests provide their own store with a fake IndexedDB. */
export const SITE_INSPECTION_STORE = new InjectionToken<OfflineStore>('ot.siteInspectionStore', {
  providedIn: 'root',
  factory: () => new OfflineStore(),
});

/** The section name of defects added on site (shown as "Further defects"). */
export const EXTRA_SECTION = '';

/** The generated API client in the shape the synchronisation needs. */
export function syncApi(api: Api): SyncApi {
  return {
    saveItem: (id, clientId, device, body) =>
      api.invoke(saveSiteInspectionItem, { id, clientId, deviceId: device, body }),
    deleteItem: (id, clientId, device) =>
      api.invoke(deleteSiteInspectionItem, { id, clientId, deviceId: device }),
    uploadPhoto: async (id, clientId, photoClientId, device, file) =>
      (
        await api.invoke(uploadSiteInspectionPhoto, {
          id,
          clientId,
          photoClientId,
          deviceId: device,
          body: { file: namedPhoto(file, photoClientId) },
        })
      ).documentId,
    deletePhoto: (id, clientId, photoClientId, device) =>
      api.invoke(deleteSiteInspectionPhoto, { id, clientId, photoClientId, deviceId: device }),
  };
}

/** The photo as file with a name the server accepts (a stored blob has none). */
export function namedPhoto(blob: Blob, clientId: string): File {
  const extension = blob.type === 'image/png' ? 'png' : blob.type === 'image/webp' ? 'webp' : 'jpg';
  return new File([blob], `${clientId}.${extension}`, { type: blob.type || 'image/jpeg' });
}

/** Loads the walk-through onto this device with the buildings and units of its property (decision 495). */
export async function loadOntoDevice(
  api: Api,
  store: OfflineStore,
  response: SiteInspectionResponse,
): Promise<LocalInspection> {
  const [property, units] = await Promise.all([
    api.invoke(getProperty, { id: response.propertyId }),
    api.invoke(listUnits, { propertyId: response.propertyId }),
  ]);
  const buildings: Place[] = (property.buildings ?? []).map((b) => ({ id: b.id, name: b.name }));
  const local = fromServer(
    response,
    deviceId(),
    buildings,
    units.map((u) => ({ id: u.id, name: u.name, buildingId: u.buildingId })),
  );
  await store.put(local);
  return local;
}
