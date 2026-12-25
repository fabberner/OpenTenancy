import { execFile } from 'node:child_process';
import { existsSync, readFileSync, realpathSync } from 'node:fs';
import { posix, win32 } from 'node:path';
import { promisify } from 'node:util';

const run = promisify(execFile);

/** How long the system may take to tell where a folder lies; afterwards it counts as local. */
const PROBE_TIMEOUT_MS = 5_000;

/** A mounted file system: where it is mounted and its type (`apfs`, `smbfs`, `nfs4` …). */
export interface Mount {
  readonly point: string;
  readonly type: string;
}

/** What the check asks the system; replaced by a fake in tests. */
export interface FolderProbe {
  readonly platform: NodeJS.Platform;
  exists(path: string): boolean;
  realpath(path: string): string;
  /** Windows: the type of a drive letter as .NET names it (`Fixed`, `Removable`, `Network` …). */
  driveType(letter: string): Promise<string>;
  /** macOS and Linux: the mounted file systems. */
  mounts(): Promise<Mount[]>;
}

const NETWORK_TYPES = new Set([
  // macOS (mount)
  'smbfs',
  'afpfs',
  'nfs',
  'webdav',
  'ftp',
  // Linux (/proc/self/mounts)
  'nfs4',
  'cifs',
  'smb3',
  'ncpfs',
  'afs',
  'ceph',
  'glusterfs',
  'fuse.sshfs',
  'fuse.rclone',
  'fuse.glusterfs',
  'davfs',
]);

/** Whether a file system type is a network file system. */
export function isNetworkType(type: string): boolean {
  return NETWORK_TYPES.has(type.toLowerCase());
}

/**
 * A UNC path (`\\nas\share`, `//nas/share`, `\\?\UNC\nas\share`). A long local path (`\\?\C:\…`) is not one.
 */
export function isUnc(path: string): boolean {
  if (/^\\\\\?\\UNC\\/i.test(path)) {
    return true;
  }
  if (/^\\\\\?\\[A-Za-z]:/.test(path)) {
    return false;
  }
  return /^\\\\|^\/\//.test(path);
}

/** The mount that holds `path`: the one with the longest mount point that contains it. */
export function mountOf(path: string, mounts: readonly Mount[]): Mount | undefined {
  const contains = (point: string) => {
    const base = point.length > 1 ? point.replace(/(?<!\/)\/+$/, '') : point;
    return base === '/' || path === base || path.startsWith(`${base}/`);
  };
  return mounts
    .filter((mount) => contains(mount.point))
    .reduce<Mount | undefined>(
      (best, mount) => (!best || mount.point.length > best.point.length ? mount : best),
      undefined,
    );
}

/** The output of macOS `mount`: `//anna@nas/share on /Volumes/share (smbfs, nodev, nosuid, mounted by anna)`. */
export function parseMacMounts(output: string): Mount[] {
  return output.split('\n').flatMap((line) => {
    const match = /^.+? on (.+) \(([^,()]+)(?:,[^()]*)?\)\s*$/.exec(line);
    return match ? [{ point: match[1], type: match[2].trim() }] : [];
  });
}

/** `/proc/self/mounts`: device, mount point, type … separated by spaces; `\040` is a space in a path. */
export function parseLinuxMounts(content: string): Mount[] {
  const unescape = (field: string) =>
    field.replace(/\\([0-7]{3})/g, (_, octal: string) =>
      String.fromCharCode(Number.parseInt(octal, 8)),
    );
  return content.split('\n').flatMap((line) => {
    const fields = line.trim().split(/\s+/);
    return fields.length >= 3 ? [{ point: unescape(fields[1]), type: fields[2] }] : [];
  });
}

/** The system as it is: PowerShell on Windows, `mount` on macOS, `/proc/self/mounts` on Linux. */
export function systemProbe(): FolderProbe {
  return {
    platform: process.platform,
    exists: existsSync,
    realpath: (path) => realpathSync.native(path),
    driveType: async (letter) => {
      if (!/^[A-Za-z]$/.test(letter)) {
        return 'Unknown';
      }
      const { stdout } = await run(
        'powershell.exe',
        [
          '-NoProfile',
          '-NonInteractive',
          '-Command',
          `[System.IO.DriveInfo]::new('${letter}').DriveType`,
        ],
        { timeout: PROBE_TIMEOUT_MS, windowsHide: true },
      );
      return stdout.trim();
    },
    mounts: async () => {
      if (process.platform === 'darwin') {
        const { stdout } = await run('/sbin/mount', [], { timeout: PROBE_TIMEOUT_MS });
        return parseMacMounts(stdout);
      }
      return parseLinuxMounts(readFileSync('/proc/self/mounts', 'utf8'));
    },
  };
}

/** The folder itself or, as it is often created later, its nearest parent that exists. */
function nearestExisting(dir: string, probe: FolderProbe): string {
  const { dirname } = probe.platform === 'win32' ? win32 : posix;
  let path = dir;
  while (!probe.exists(path)) {
    const parent = dirname(path);
    if (parent === path) {
      return path;
    }
    path = parent;
  }
  return path;
}

async function onNetwork(dir: string, probe: FolderProbe): Promise<boolean> {
  const existing = nearestExisting(dir, probe);
  const resolved = probe.realpath(existing);
  if (isUnc(resolved)) {
    return true;
  }
  if (probe.platform === 'win32') {
    const drive = /^(?:\\\\\?\\)?([A-Za-z]):/.exec(resolved);
    return !!drive && (await probe.driveType(drive[1].toUpperCase())) === 'Network';
  }
  const mount = mountOf(resolved, await probe.mounts());
  return !!mount && isNetworkType(mount.type);
}

/**
 * Refuses data folders on a network drive (requirement 100, requirement 223): PostgreSQL needs a local file system.
 * A mapped Windows drive, an SMB, AFP or NFS share under /Volumes and NFS/CIFS/SSHFS mounts on Linux are network
 * drives; a USB disk is local. If the system cannot tell within 5 seconds, the folder counts as local – a failing
 * probe must never lock a user out of a local disk.
 */
export async function checkDataFolder(
  dir: string,
  probe: FolderProbe = systemProbe(),
  timeoutMs = PROBE_TIMEOUT_MS,
): Promise<'ok' | 'network'> {
  if (isUnc(dir)) {
    return 'network';
  }
  let timer: NodeJS.Timeout | undefined;
  const timeout = new Promise<'timeout'>((resolve) => {
    timer = setTimeout(() => resolve('timeout'), timeoutMs);
  });
  try {
    const result = await Promise.race([onNetwork(dir, probe), timeout]);
    if (result === 'timeout') {
      console.warn('Could not tell whether the data folder is on a network drive: no answer');
      return 'ok';
    }
    return result ? 'network' : 'ok';
  } catch (error) {
    console.warn('Could not tell whether the data folder is on a network drive', error);
    return 'ok';
  } finally {
    clearTimeout(timer);
  }
}
