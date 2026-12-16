import { describe, expect, it } from 'vitest';

import {
  EMPTY,
  addInstallation,
  allowedOrigins,
  installationFromCode,
  normalizeUrl,
  parseSettings,
  removeInstallation,
  startList,
} from '../src/installations';

describe('installations (requirement 120)', () => {
  it('keeps only the origin of an address and adds https when missing', () => {
    expect(normalizeUrl(' verwaltung.example.com/dashboard?x=1 ')).toBe(
      'https://verwaltung.example.com',
    );
    expect(normalizeUrl('http://192.168.1.20:8443/')).toBe('http://192.168.1.20:8443');
    expect(() => normalizeUrl('ftp://nas.local')).toThrow();
    expect(() => normalizeUrl('https://user:secret@nas.local')).toThrow();
  });

  it('reads the installation from the QR code of the device-setup page', () => {
    expect(installationFromCode('https://192.168.1.20:8443/device-setup')).toBe(
      'https://192.168.1.20:8443',
    );
    expect(installationFromCode('WIFI:S:Haus;T:WPA;P:geheim;;')).toBeNull();
    expect(installationFromCode('javascript:alert(1)')).toBeNull();
  });

  it('adds, keeps one entry per address, lists the last one first and removes', () => {
    let id = 0;
    const next = () => `id-${++id}`;
    const first = addInstallation(EMPTY, 'https://a.example', undefined, undefined, next);
    expect(first.installation).toEqual({ id: 'id-1', url: 'https://a.example', name: 'a.example' });
    const second = addInstallation(
      first.settings,
      'b.example/x',
      ' Büro ',
      'https://login.example',
      next,
    );
    expect(second.installation.name).toBe('Büro');
    const again = addInstallation(second.settings, 'https://a.example/', 'other', undefined, next);
    expect(again.installation.id).toBe('id-1');
    expect(again.settings.installations).toHaveLength(2);

    const settings = { ...again.settings, lastId: 'id-2' };
    expect(startList(settings).map((i) => i.id)).toEqual(['id-2', 'id-1']);
    expect(allowedOrigins(settings)).toEqual([
      'https://a.example',
      'https://b.example',
      'https://login.example',
    ]);
    const removed = removeInstallation(settings, 'id-2');
    expect(removed).toEqual({ installations: [settings.installations[0]] });
  });

  it('starts empty from damaged storage', () => {
    expect(parseSettings(null)).toEqual(EMPTY);
    expect(parseSettings('{oops')).toEqual(EMPTY);
    expect(parseSettings('{"installations":"x"}')).toEqual(EMPTY);
    expect(
      parseSettings(
        '{"installations":[{"id":"1","url":"https://a","name":"A"},{"url":3}],"lastId":"1"}',
      ),
    ).toEqual({ installations: [{ id: '1', url: 'https://a', name: 'A' }], lastId: '1' });
  });
});
