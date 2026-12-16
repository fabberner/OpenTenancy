import { RuntimeConfig } from '../runtime-config';

/**
 * Whether the installable web app registers its service worker (requirement 117): only in production builds and
 * in browsers. The desktop app (requirement 099, 100) loads its own files, so neither its local mode nor its window
 * on a server installation (Electron's user agent) gets one.
 */
export function serviceWorkerEnabled(
  config: Pick<RuntimeConfig, 'mode'>,
  userAgent: string,
  devMode: boolean,
): boolean {
  return !devMode && config.mode !== 'desktop' && !/\bElectron\//.test(userAgent);
}
