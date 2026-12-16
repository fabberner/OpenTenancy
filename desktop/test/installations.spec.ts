import { mkdtempSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

import { describe, expect, it } from 'vitest';

import { SettingsStore, normalizeUrl, startInstallation, startList } from '../src/installations';

describe('normalizeUrl', () => {
  it('keeps only the origin', () => {
    expect(normalizeUrl(' https://nas.local:8443/app/dashboard?x=1 ')).toBe(
      'https://nas.local:8443',
    );
  });

  it('adds https when the scheme is missing', () => {
    expect(normalizeUrl('192.168.1.20:8443')).toBe('https://192.168.1.20:8443');
  });

  it('accepts http', () => {
    expect(normalizeUrl('http://localhost:8000')).toBe('http://localhost:8000');
  });

  it.each([
    'file:///etc/passwd',
    'javascript://alert(1)',
    'https://user:secret@nas.local',
    'https://',
  ])('refuses %s', (input) => {
    expect(() => normalizeUrl(input)).toThrow();
  });
});

describe('SettingsStore', () => {
  const store = () =>
    new SettingsStore(join(mkdtempSync(join(tmpdir(), 'ot-desktop-')), 'sub', 'settings.json'));

  it('starts empty', () => {
    expect(store().read()).toEqual({ installations: [] });
  });

  it('adds an installation once per address, named after the host by default', () => {
    const settings = store();
    const first = settings.add('https://nas.local:8443/app');
    const again = settings.add('nas.local:8443', 'Other name');
    expect(again.id).toBe(first.id);
    expect(first.name).toBe('nas.local:8443');
    expect(settings.read().installations).toHaveLength(1);
  });

  it('updates, remembers the last one and removes', () => {
    const settings = store();
    const own = settings.add('https://own.example', 'Own houses');
    const client = settings.add('https://client.example', 'Client');
    settings.update(own.id, (i) => ({ ...i, authority: 'https://login.own.example' }));
    settings.setLast(own.id);
    expect(settings.read().installations[0].authority).toBe('https://login.own.example');
    expect(settings.read().lastId).toBe(own.id);

    settings.remove(own.id);
    expect(settings.read().installations.map((i) => i.id)).toEqual([client.id]);
    expect(settings.read().lastId).toBeUndefined();
  });

  it('adds an installation on this computer once per data folder (requirement 100)', () => {
    const settings = store();
    const first = settings.addLocal('/Users/anna/Documents/Hausverwaltung', 'Annas Häuser');
    const again = settings.addLocal('/Users/anna/Documents/Hausverwaltung', 'Other');
    expect(again.id).toBe(first.id);
    expect(first).toMatchObject({
      name: 'Annas Häuser',
      local: '/Users/anna/Documents/Hausverwaltung',
    });
  });

  it('keeps the window state', () => {
    const settings = store();
    settings.setWindow({ width: 1000, height: 700, x: 10, y: 20, maximized: false });
    expect(settings.read().window).toEqual({
      width: 1000,
      height: 700,
      x: 10,
      y: 20,
      maximized: false,
    });
  });

  it('writes the file readable for the user only', () => {
    const dir = mkdtempSync(join(tmpdir(), 'ot-desktop-'));
    const file = join(dir, 'settings.json');
    new SettingsStore(file).add('https://nas.local');
    if (process.platform !== 'win32') {
      expect(statSync(file).mode & 0o777).toBe(0o600);
    }
    expect(JSON.parse(readFileSync(file, 'utf8')).installations).toHaveLength(1);
  });

  it('starts empty with a damaged file', () => {
    const file = join(mkdtempSync(join(tmpdir(), 'ot-desktop-')), 'settings.json');
    writeFileSync(file, '{ not json');
    expect(new SettingsStore(file).read()).toEqual({ installations: [] });
    writeFileSync(file, '{"installations": "no"}');
    expect(new SettingsStore(file).read()).toEqual({ installations: [] });
  });
});

describe('start (requirement 116)', () => {
  const store = () =>
    new SettingsStore(join(mkdtempSync(join(tmpdir(), 'ot-start-')), 'settings.json'));

  it('shows the start page by default, with the last installation first', () => {
    const settings = store();
    const nas = settings.add('https://nas.local');
    const office = settings.add('https://office.example');
    settings.setLast(office.id);

    expect(startInstallation(settings.read())).toBeUndefined();
    expect(startList(settings.read()).map((i) => i.id)).toEqual([office.id, nas.id]);
  });

  it('opens the last installation directly when the user chose so', () => {
    const settings = store();
    const nas = settings.add('https://nas.local');
    settings.setLast(nas.id);
    settings.setOpenDirectly(true);

    expect(startInstallation(settings.read())?.id).toBe(nas.id);

    settings.setOpenDirectly(false);
    expect(startInstallation(settings.read())).toBeUndefined();
  });

  it('shows the start page when the last installation was removed', () => {
    const settings = store();
    const nas = settings.add('https://nas.local');
    settings.setLast(nas.id);
    settings.setOpenDirectly(true);
    settings.remove(nas.id);

    expect(startInstallation(settings.read())).toBeUndefined();
  });
});
