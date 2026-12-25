import { describe, expect, it, vi } from 'vitest';

import {
  type FolderProbe,
  type Mount,
  checkDataFolder,
  isNetworkType,
  isUnc,
  mountOf,
  parseLinuxMounts,
  parseMacMounts,
} from '../src/local/folders';

/** A system that answers from fixed data; folders in `existing` exist, all others not. */
function fakeProbe(change: Partial<FolderProbe> & { existing?: string[] } = {}): FolderProbe {
  const existing = change.existing;
  return {
    platform: 'darwin',
    exists: (path) => !existing || existing.includes(path),
    realpath: (path) => path,
    driveType: async () => 'Fixed',
    mounts: async () => [],
    ...change,
  };
}

const MAC_MOUNT = [
  '/dev/disk3s1s1 on / (apfs, sealed, local, read-only, journaled)',
  'devfs on /dev (devfs, local, nobrowse)',
  '/dev/disk3s5 on /System/Volumes/Data (apfs, local, journaled, nobrowse, protect)',
  'map auto_home on /System/Volumes/Data/home (autofs, automounted, nobrowse)',
  '//anna@nas.local/share on /Volumes/share (smbfs, nodev, nosuid, mounted by anna)',
  'nas.local:/volume1/data on /Volumes/nfs data (nfs, nodev, nosuid, mounted by anna)',
  '/dev/disk5s1 on /Volumes/USB STICK (msdos, local, nodev, nosuid, noowners)',
  '/dev/disk6s2 on /Volumes/Backup (exfat, local, nodev, nosuid, noowners)',
].join('\n');

const LINUX_MOUNTS = [
  '/dev/nvme0n1p2 / ext4 rw,relatime 0 0',
  'proc /proc proc rw,nosuid,nodev,noexec,relatime 0 0',
  'nas:/export/home /mnt/nas nfs4 rw,relatime,vers=4.2 0 0',
  '//nas/share /mnt/share cifs rw,relatime,vers=3.1.1 0 0',
  'anna@server:/data /home/anna/remote fuse.sshfs rw,nosuid,nodev 0 0',
  '/dev/sdb1 /media/anna/My\\040Disk ext4 rw,nosuid,nodev 0 0',
  '//nas/other /media/anna/My\\040Disk/inner cifs rw 0 0',
].join('\n');

describe('data folder on a network drive (requirement 223, L13)', () => {
  it('knows UNC paths, also the long form Windows returns for some mapped drives', () => {
    expect(isUnc('\\\\nas\\share\\ot')).toBe(true);
    expect(isUnc('//nas/share/ot')).toBe(true);
    expect(isUnc('\\\\?\\UNC\\nas\\share\\ot')).toBe(true);
    expect(isUnc('\\\\?\\C:\\Users\\anna\\OpenTenancy')).toBe(false);
    expect(isUnc('C:\\Users\\anna\\OpenTenancy')).toBe(false);
    expect(isUnc('/Users/anna/OpenTenancy')).toBe(false);
  });

  it('refuses UNC paths before asking the system', async () => {
    const probe = fakeProbe({ mounts: vi.fn(async () => []) });
    await expect(checkDataFolder('\\\\nas\\share\\ot', probe)).resolves.toBe('network');
    await expect(checkDataFolder('//nas/share/ot', probe)).resolves.toBe('network');
    expect(probe.mounts).not.toHaveBeenCalled();
  });

  it('refuses a folder whose real path is a UNC path', async () => {
    const probe = fakeProbe({
      platform: 'win32',
      realpath: () => '\\\\?\\UNC\\nas\\share\\OpenTenancy',
    });
    await expect(checkDataFolder('Z:\\OpenTenancy', probe)).resolves.toBe('network');
  });

  it('asks Windows for the type of the drive: network refused, fixed and removable allowed', async () => {
    const types: Record<string, string> = { C: 'Fixed', E: 'Removable', Z: 'Network' };
    const driveType = vi.fn(async (letter: string) => types[letter] ?? 'NoRootDirectory');
    const probe = fakeProbe({ platform: 'win32', driveType });
    await expect(checkDataFolder('Z:\\OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('z:\\OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('C:\\Users\\anna\\OpenTenancy', probe)).resolves.toBe('ok');
    await expect(checkDataFolder('E:\\OpenTenancy', probe)).resolves.toBe('ok');
    expect(driveType).toHaveBeenCalledWith('Z');
  });

  it('reads the mounts of macOS: a folder in a share is refused, one on a USB disk is not', async () => {
    const mounts = parseMacMounts(MAC_MOUNT);
    expect(mounts).toContainEqual({ point: '/Volumes/share', type: 'smbfs' });
    expect(mounts).toContainEqual({ point: '/Volumes/nfs data', type: 'nfs' });
    expect(mounts).toContainEqual({ point: '/Volumes/USB STICK', type: 'msdos' });
    const probe = fakeProbe({ mounts: async () => mounts });
    await expect(checkDataFolder('/Volumes/share/OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('/Volumes/nfs data/OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('/Volumes/USB STICK/OpenTenancy', probe)).resolves.toBe('ok');
    await expect(checkDataFolder('/Volumes/Backup/OpenTenancy', probe)).resolves.toBe('ok');
    await expect(checkDataFolder('/Users/anna/Documents/OpenTenancy', probe)).resolves.toBe('ok');
    // A folder next to the share whose name starts the same is not in it.
    await expect(checkDataFolder('/Volumes/shared/OpenTenancy', probe)).resolves.toBe('ok');
  });

  it('reads /proc/self/mounts of Linux with escaped spaces', async () => {
    const mounts = parseLinuxMounts(LINUX_MOUNTS);
    expect(mounts).toContainEqual({ point: '/media/anna/My Disk', type: 'ext4' });
    const probe = fakeProbe({ platform: 'linux', mounts: async () => mounts });
    await expect(checkDataFolder('/mnt/nas/OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('/mnt/share/OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('/home/anna/remote/OpenTenancy', probe)).resolves.toBe('network');
    await expect(checkDataFolder('/home/anna/OpenTenancy', probe)).resolves.toBe('ok');
    await expect(checkDataFolder('/media/anna/My Disk/OpenTenancy', probe)).resolves.toBe('ok');
  });

  it('takes the mount with the longest mount point', () => {
    const mounts: Mount[] = parseLinuxMounts(LINUX_MOUNTS);
    expect(mountOf('/media/anna/My Disk/inner/ot', mounts)?.type).toBe('cifs');
    expect(mountOf('/media/anna/My Disk/ot', mounts)?.type).toBe('ext4');
    expect(mountOf('/srv/ot', mounts)?.point).toBe('/');
    expect(mountOf('/mnt/share', mounts)?.type).toBe('cifs');
    const slashes = [{ point: '/mnt//nas//', type: 'nfs' }];
    expect(mountOf('/mnt//nas/ot', slashes)?.type).toBe('nfs');
    expect(mountOf('/mnt//nasty', slashes)).toBeUndefined();
  });

  it('names the network file systems', () => {
    for (const type of ['smbfs', 'afpfs', 'nfs', 'webdav', 'ftp', 'nfs4', 'cifs', 'smb3']) {
      expect(isNetworkType(type)).toBe(true);
    }
    for (const type of ['ncpfs', 'afs', 'ceph', 'glusterfs', 'fuse.sshfs', 'fuse.rclone']) {
      expect(isNetworkType(type)).toBe(true);
    }
    expect(isNetworkType('fuse.glusterfs')).toBe(true);
    expect(isNetworkType('davfs')).toBe(true);
    for (const type of [
      'apfs',
      'hfs',
      'msdos',
      'exfat',
      'ext4',
      'btrfs',
      'xfs',
      'ntfs3',
      'autofs',
    ]) {
      expect(isNetworkType(type)).toBe(false);
    }
  });

  it('looks at the nearest folder that exists when the chosen one is created later', async () => {
    const realpath = vi.fn((path: string) => path);
    const probe = fakeProbe({
      existing: ['/', '/Volumes', '/Volumes/share'],
      realpath,
      mounts: async () => parseMacMounts(MAC_MOUNT),
    });
    await expect(checkDataFolder('/Volumes/share/new/OpenTenancy', probe)).resolves.toBe('network');
    expect(realpath).toHaveBeenCalledWith('/Volumes/share');
    const windows = fakeProbe({
      platform: 'win32',
      existing: ['Z:\\'],
      driveType: async () => 'Network',
    });
    await expect(checkDataFolder('Z:\\new\\OpenTenancy', windows)).resolves.toBe('network');
  });

  it('counts a folder as local when the system cannot tell, or not within the time', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const failing = fakeProbe({
      mounts: async () => {
        throw new Error('mount: not found');
      },
    });
    await expect(checkDataFolder('/Volumes/share/OpenTenancy', failing)).resolves.toBe('ok');
    const slow = fakeProbe({
      platform: 'win32',
      driveType: () => new Promise<string>(() => undefined),
    });
    await expect(checkDataFolder('Z:\\OpenTenancy', slow, 20)).resolves.toBe('ok');
    expect(warn).toHaveBeenCalledTimes(2);
    warn.mockRestore();
  });
});
