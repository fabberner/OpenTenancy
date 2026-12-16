import { appFileChannel, handToApp } from './app-files';

/** How long a download or preview link stays valid in the browser. */
const OBJECT_URL_LIFETIME_MS = 60_000;

/** Offers a downloaded file to the user under the given name; in the apps, the system's preview or share menu. */
export function saveFile(blob: Blob, fileName: string): void {
  const app = appFileChannel();
  if (app) {
    void handToApp(app, blob, fileName);
    return;
  }
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), OBJECT_URL_LIFETIME_MS);
}

/** Shows a PDF or picture: a new tab in the browser, the system's preview in the apps. */
export function openFile(blob: Blob, fileName: string): void {
  const app = appFileChannel();
  if (app) {
    void handToApp(app, blob, fileName);
    return;
  }
  const url = URL.createObjectURL(blob);
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), OBJECT_URL_LIFETIME_MS);
}
