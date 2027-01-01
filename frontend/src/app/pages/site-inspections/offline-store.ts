import type { SiteInspectionItemDto, SiteInspectionResponse } from '../../api';

/** A photo of an item; {@code uploaded}: the server has it (its blob may still be on the device for thumbnails). */
export interface LocalPhoto {
  readonly clientId: string;
  readonly documentId?: number;
  readonly uploaded: boolean;
}

export type LocalItem = Omit<SiteInspectionItemDto, 'photos'> & { photos: LocalPhoto[] };

/**
 * A walk-through as kept on the device (requirement 179, ADR-053): the server state plus every change that has not
 * been sent yet. {@code pending} maps the client ID of a changed item to a revision, so a change made while it is
 * being sent is not lost.
 */
export interface LocalInspection {
  readonly id: number;
  readonly propertyId: number;
  readonly propertyName: string;
  readonly templateName: string;
  /** When the walk-through was started; missing in copies kept before requirement 223. */
  readonly createdAt?: string;
  readonly buildingIds: number[];
  readonly deviceId: string;
  /** Buildings and units of the property for the place of a defect, kept for use without network. */
  buildings: Place[];
  units: Place[];
  items: LocalItem[];
  pending: Record<string, number>;
  deletedItems: string[];
  deletedPhotos: { item: string; photo: string }[];
  /** Another device took the walk-through over (decision 495); nothing is sent any more. */
  takenOver: boolean;
  /** The server refused the changes for good, e.g. the property was deleted. */
  failed?: string;
  revision: number;
}

export interface Place {
  readonly id: number;
  readonly name: string;
  readonly buildingId?: number;
}

/** The blob of a photo taken on the device. */
export interface StoredPhoto {
  readonly clientId: string;
  readonly inspectionId: number;
  readonly itemClientId: string;
  readonly blob: Blob;
}

/**
 * The photo as kept in IndexedDB: its bytes, because Safari refuses blobs there in private windows. Photos stored by
 * an earlier version still have the blob.
 */
type PhotoRecord = Omit<StoredPhoto, 'blob'> &
  ({ readonly bytes: ArrayBuffer; readonly type: string } | { readonly blob: Blob });

function toStoredPhoto(record: PhotoRecord): StoredPhoto {
  if ('blob' in record) {
    return record;
  }
  const { bytes, type, ...photo } = record;
  return { ...photo, blob: new Blob([bytes], { type }) };
}

const DB_NAME = 'ot-site-inspections';
const INSPECTIONS = 'inspections';
const PHOTOS = 'photos';

/** The device copy of a walk-through started from the server response. */
export function fromServer(
  response: SiteInspectionResponse,
  deviceId: string,
  buildings: Place[] = [],
  units: Place[] = [],
): LocalInspection {
  return {
    id: response.id,
    propertyId: response.propertyId,
    propertyName: response.propertyName,
    templateName: response.templateName,
    createdAt: response.createdAt,
    buildingIds: response.buildingIds,
    deviceId,
    buildings,
    units,
    items: (response.items ?? []).map((item) => ({
      ...item,
      photos: item.photos.map((p) => ({
        clientId: p.clientId,
        documentId: p.documentId,
        uploaded: true,
      })),
    })),
    pending: {},
    deletedItems: [],
    deletedPhotos: [],
    takenOver: false,
    revision: 0,
  };
}

/** The photos taken on the device that the server does not have yet. */
export function waitingPhotos(inspection: LocalInspection): number {
  return inspection.items.reduce(
    (count, item) => count + item.photos.filter((photo) => !photo.uploaded).length,
    0,
  );
}

/** Whether there is anything the server does not have yet. */
export function hasUnsent(inspection: LocalInspection): boolean {
  return (
    Object.keys(inspection.pending).length > 0 ||
    inspection.deletedItems.length > 0 ||
    inspection.deletedPhotos.length > 0 ||
    inspection.items.some((item) => item.photos.some((p) => !p.uploaded))
  );
}

/**
 * The walk-throughs on this device in IndexedDB (ADR-053: a small wrapper, no library). Every change is written at
 * once, so closing the app loses nothing.
 */
export class OfflineStore {
  private db?: Promise<IDBDatabase>;

  constructor(private readonly factory: IDBFactory | undefined = globalThis.indexedDB) {}

  /** Whether the browser keeps data on the device at all (not in some private windows). */
  get available(): boolean {
    return this.factory !== undefined;
  }

  async get(id: number): Promise<LocalInspection | undefined> {
    return this.request<LocalInspection | undefined>(INSPECTIONS, 'readonly', (s) => s.get(id));
  }

  async all(): Promise<LocalInspection[]> {
    return this.request<LocalInspection[]>(INSPECTIONS, 'readonly', (s) => s.getAll());
  }

  async put(inspection: LocalInspection): Promise<void> {
    await this.request(INSPECTIONS, 'readwrite', (s) => s.put(inspection));
  }

  /** Changes the stored walk-through in one transaction and returns the result. */
  async update(
    id: number,
    change: (inspection: LocalInspection) => void,
  ): Promise<LocalInspection | undefined> {
    const db = await this.open();
    return new Promise((resolve, reject) => {
      const tx = db.transaction(INSPECTIONS, 'readwrite');
      const store = tx.objectStore(INSPECTIONS);
      let result: LocalInspection | undefined;
      const read = store.get(id);
      read.onsuccess = () => {
        result = read.result as LocalInspection | undefined;
        if (result) {
          change(result);
          store.put(result);
        }
      };
      tx.oncomplete = () => resolve(result);
      tx.onerror = () => reject(tx.error ?? new Error('IndexedDB'));
      tx.onabort = () => reject(tx.error ?? new Error('IndexedDB'));
    });
  }

  /** Removes the walk-through and its photos (after completion or cancellation, ADR-053). */
  async delete(id: number): Promise<void> {
    const photos = await this.photos(id);
    await this.request(INSPECTIONS, 'readwrite', (s) => s.delete(id));
    for (const photo of photos) {
      await this.deletePhoto(photo.clientId);
    }
  }

  async putPhoto(photo: StoredPhoto): Promise<void> {
    const { blob, ...rest } = photo;
    const record: PhotoRecord = { ...rest, bytes: await blob.arrayBuffer(), type: blob.type };
    await this.request(PHOTOS, 'readwrite', (s) => s.put(record));
  }

  async photo(clientId: string): Promise<StoredPhoto | undefined> {
    const record = await this.request<PhotoRecord | undefined>(PHOTOS, 'readonly', (s) =>
      s.get(clientId),
    );
    return record && toStoredPhoto(record);
  }

  async photos(inspectionId: number): Promise<StoredPhoto[]> {
    const records = await this.request<PhotoRecord[]>(PHOTOS, 'readonly', (s) =>
      s.index('inspectionId').getAll(inspectionId),
    );
    return records.map(toStoredPhoto);
  }

  async deletePhoto(clientId: string): Promise<void> {
    await this.request(PHOTOS, 'readwrite', (s) => s.delete(clientId));
  }

  private open(): Promise<IDBDatabase> {
    if (!this.factory) {
      return Promise.reject(new Error('IndexedDB is not available'));
    }
    this.db ??= new Promise((resolve, reject) => {
      const request = this.factory!.open(DB_NAME, 1);
      request.onupgradeneeded = () => {
        const db = request.result;
        db.createObjectStore(INSPECTIONS, { keyPath: 'id' });
        db.createObjectStore(PHOTOS, { keyPath: 'clientId' }).createIndex(
          'inspectionId',
          'inspectionId',
        );
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () => reject(request.error ?? new Error('IndexedDB'));
    });
    return this.db;
  }

  private async request<T>(
    storeName: string,
    mode: IDBTransactionMode,
    action: (store: IDBObjectStore) => IDBRequest,
  ): Promise<T> {
    const db = await this.open();
    return new Promise<T>((resolve, reject) => {
      const tx = db.transaction(storeName, mode);
      const request = action(tx.objectStore(storeName));
      tx.oncomplete = () => resolve(request.result as T);
      tx.onerror = () => reject(tx.error ?? new Error('IndexedDB'));
      tx.onabort = () => reject(tx.error ?? new Error('IndexedDB'));
    });
  }
}
