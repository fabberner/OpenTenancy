import { mkdirSync } from 'node:fs';
import { resolve } from 'node:path';

const FOLDER = resolve(__dirname, '..', 'runtime', 'export');

/**
 * The folder of the automatic export for the help screenshots (requirement 206), in frontend/e2e/runtime (not
 * committed). The pages show the path of an example installation instead of the one of this computer.
 */
export function exportFolderEnv(): Record<string, string> {
  mkdirSync(FOLDER, { recursive: true });
  return { APP_EXPORT_DIRECTORY: FOLDER, APP_EXPORT_LABEL: '/mnt/cloud/opentenancy' };
}
