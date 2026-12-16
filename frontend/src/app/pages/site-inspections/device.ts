const DEVICE_KEY = 'ot.deviceId';

/**
 * The ID of this browser or app (decision 495): random, kept on the device. Without storage (private window) a new
 * one per page load – the walk-through then still works while the page stays open.
 */
export function deviceId(storage: Storage | undefined = globalThis.localStorage): string {
  try {
    const known = storage?.getItem(DEVICE_KEY);
    if (known) {
      return known;
    }
    const created = globalThis.crypto.randomUUID();
    storage?.setItem(DEVICE_KEY, created);
    return created;
  } catch {
    return globalThis.crypto.randomUUID();
  }
}

/** A readable name of the device for "In progress on another device (iPad …)". */
export function deviceName(userAgent: string = globalThis.navigator?.userAgent ?? ''): string {
  const device = /iPad/.test(userAgent)
    ? 'iPad'
    : /iPhone/.test(userAgent)
      ? 'iPhone'
      : /Android/.test(userAgent)
        ? /Mobile/.test(userAgent)
          ? 'Android phone'
          : 'Android tablet'
        : /Windows/.test(userAgent)
          ? 'Windows'
          : /Macintosh|Mac OS X/.test(userAgent)
            ? 'Mac'
            : /Linux/.test(userAgent)
              ? 'Linux'
              : 'Browser';
  const browser = /Edg\//.test(userAgent)
    ? 'Edge'
    : /Firefox\//.test(userAgent)
      ? 'Firefox'
      : /Chrome\//.test(userAgent)
        ? 'Chrome'
        : /Safari\//.test(userAgent)
          ? 'Safari'
          : '';
  return browser && !/iPad|iPhone|Android/.test(device) ? `${browser} (${device})` : device;
}

/** The longest side of a photo after resizing (requirement 179). */
export const PHOTO_SIZE = 1600;

/** A photo scaled to at most 1600 px on its longest side, as JPEG; the original if it cannot be decoded. */
export async function resizePhoto(file: Blob, size = PHOTO_SIZE): Promise<Blob> {
  if (typeof createImageBitmap !== 'function' || typeof document === 'undefined') {
    return file;
  }
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file);
  } catch {
    return file;
  }
  const scale = Math.min(1, size / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement('canvas');
  canvas.width = Math.round(bitmap.width * scale);
  canvas.height = Math.round(bitmap.height * scale);
  const context = canvas.getContext('2d');
  if (!context) {
    return file;
  }
  context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  return new Promise((resolve) =>
    canvas.toBlob((blob) => resolve(blob ?? file), 'image/jpeg', 0.85),
  );
}
