import { describe, expect, it } from 'vitest';

import { tarCommand } from '../src/local/tar';

describe('tar of the system', () => {
  it('is the one of Windows, whatever comes first in the PATH', () => {
    expect(tarCommand('win32', String.raw`D:\Windows`)).toBe(
      String.raw`D:\Windows\System32\tar.exe`,
    );
    expect(tarCommand('win32', '')).toBe(String.raw`C:\Windows\System32\tar.exe`);
  });

  it('comes from the PATH on macOS and Linux', () => {
    expect(tarCommand('darwin')).toBe('tar');
    expect(tarCommand('linux')).toBe('tar');
  });
});
