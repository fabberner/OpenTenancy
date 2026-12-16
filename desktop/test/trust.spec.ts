import { describe, expect, it } from 'vitest';

import type { Installation } from '../src/installations';
import { decide, formatFingerprint, hostOf } from '../src/trust';

const nas: Installation = {
  id: '1',
  url: 'https://192.168.1.20:8443',
  name: 'NAS',
  authority: 'https://192.168.1.20:8444',
  trusted: { '192.168.1.20:8443': 'sha256/AAA' },
};

describe('decide', () => {
  it('trusts the pinned fingerprint', () => {
    expect(decide('192.168.1.20:8443', 'sha256/AAA', [nas])).toBe('trusted');
  });

  it('refuses a changed certificate of a pinned host', () => {
    expect(decide('192.168.1.20:8443', 'sha256/BBB', [nas])).toBe('changed');
  });

  it('asks for a host of the installation without a pin, including its login', () => {
    expect(decide('192.168.1.20:8444', 'sha256/CCC', [nas])).toBe('ask');
  });

  it('refuses hosts that belong to no installation', () => {
    expect(decide('evil.example', 'sha256/AAA', [nas])).toBe('refused');
    expect(decide('192.168.1.20:9000', 'sha256/AAA', [nas])).toBe('refused');
  });
});

describe('hostOf', () => {
  it('returns host and port', () => {
    expect(hostOf('https://nas.local:8443')).toBe('nas.local:8443');
    expect(hostOf('https://nas.local')).toBe('nas.local');
    expect(hostOf(undefined)).toBeUndefined();
    expect(hostOf('no url')).toBeUndefined();
  });
});

describe('formatFingerprint', () => {
  it('shows the base64 hash of Electron as hex groups', () => {
    // SHA-256 of "abc", base64 and hex.
    expect(formatFingerprint('sha256/ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=')).toBe(
      'BA:78:16:BF:8F:01:CF:EA:41:41:40:DE:5D:AE:22:23:B0:03:61:A3:96:17:7A:9C:B4:10:FF:61:F2:00:15:AD',
    );
  });

  it('keeps other values as they are', () => {
    expect(formatFingerprint('sha1/xyz?')).toBe('sha1/xyz?');
  });
});
