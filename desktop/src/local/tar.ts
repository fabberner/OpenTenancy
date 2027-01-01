import { win32 } from 'node:path';

/**
 * The tar of the system. On Windows always the one of Windows itself (Windows 10 and later): with Git installed, a GNU
 * tar can come first in the PATH, which takes the "C:" of a path for the name of another computer.
 */
export function tarCommand(
  platform: NodeJS.Platform = process.platform,
  systemRoot = process.env['SystemRoot'],
): string {
  return platform === 'win32'
    ? win32.join(systemRoot || String.raw`C:\Windows`, 'System32', 'tar.exe')
    : 'tar';
}
