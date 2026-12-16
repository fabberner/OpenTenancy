/**
 * Files in the apps for iPhone, iPad and Android (requirement 120, decision 353). Their web view cannot download a
 * `blob:` address, so the page hands the file to the app through the message channel `opentenancyFiles`, which the
 * app offers only to the pages of its saved installations. The app shows PDFs and pictures in the system's preview
 * and other files in the share menu. In a browser there is no channel and nothing changes.
 */

/** Larger files are not sent through the channel; the app says so instead. */
export const APP_FILE_LIMIT_BYTES = 50 * 1024 * 1024;

/** The channel: `window.opentenancyFiles` on Android, a WebKit message handler on iOS. */
export interface AppFileChannel {
  postMessage(message: string): void;
}

interface AppWindow {
  opentenancyFiles?: Partial<AppFileChannel>;
  webkit?: { messageHandlers?: { opentenancyFiles?: Partial<AppFileChannel> } };
}

/** The app's channel, or null in a browser. */
export function appFileChannel(win: unknown = globalThis): AppFileChannel | null {
  const app = win as AppWindow | undefined;
  for (const channel of [app?.opentenancyFiles, app?.webkit?.messageHandlers?.opentenancyFiles]) {
    if (typeof channel?.postMessage === 'function') {
      return channel as AppFileChannel;
    }
  }
  return null;
}

/** Sends the file to the app: `{name, type, data}` with the content in Base64, or `{name, tooLarge}`. */
export async function handToApp(
  channel: AppFileChannel,
  blob: Blob,
  fileName: string,
): Promise<void> {
  if (blob.size > APP_FILE_LIMIT_BYTES) {
    channel.postMessage(JSON.stringify({ name: fileName, tooLarge: true }));
    return;
  }
  const data = await toBase64(blob);
  channel.postMessage(JSON.stringify({ name: fileName, type: blob.type, data }));
}

async function toBase64(blob: Blob): Promise<string> {
  const bytes = new Uint8Array(await blob.arrayBuffer());
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}
