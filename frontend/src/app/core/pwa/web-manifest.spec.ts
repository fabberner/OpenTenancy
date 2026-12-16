import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

import { manifestFile, useManifest } from './web-manifest';

interface Manifest {
  id: string;
  lang: string;
  display: string;
  start_url: string;
  shortcuts: { name: string; url: string; icons: { src: string }[] }[];
  icons: { src: string }[];
}

function read(file: string): Manifest {
  return JSON.parse(readFileSync(join('public', file), 'utf8')) as Manifest;
}

describe('web manifests (requirement 117)', () => {
  it('names one file per area and language', () => {
    expect(manifestFile('staff', 'en')).toBe('manifest.webmanifest');
    expect(manifestFile('staff', 'de')).toBe('manifest.de.webmanifest');
    expect(manifestFile('portal', 'en')).toBe('manifest.portal.webmanifest');
    expect(manifestFile('portal', 'de')).toBe('manifest.portal.de.webmanifest');
  });

  it('installs as one standalone app with the shortcuts of the area', () => {
    for (const kind of ['staff', 'portal'] as const) {
      for (const language of ['en', 'de'] as const) {
        const manifest = read(manifestFile(kind, language));
        expect(manifest.id).toBe('/');
        expect(manifest.display).toBe('standalone');
        expect(manifest.lang).toBe(language);
        expect(manifest.start_url).toBe(kind === 'portal' ? 'portal' : '.');
        expect(manifest.shortcuts.map((shortcut) => shortcut.url)).toEqual(
          kind === 'portal' ? ['portal/requests', 'portal/tickets/new'] : ['tasks', 'tickets'],
        );
        for (const icon of [...manifest.icons, ...manifest.shortcuts.flatMap((s) => s.icons)]) {
          expect(existsSync(join('public', icon.src)), icon.src).toBe(true);
        }
      }
    }
    expect(read('manifest.de.webmanifest').shortcuts[0].name).toBe('Aufgaben');
    expect(read('manifest.portal.webmanifest').shortcuts[1].name).toBe('Report damage');
  });

  it('points the manifest link at the file of the reader', () => {
    const doc = document.implementation.createHTMLDocument();
    const link = doc.createElement('link');
    link.rel = 'manifest';
    link.setAttribute('href', 'manifest.webmanifest');
    doc.head.append(link);

    useManifest('manifest.portal.de.webmanifest', doc);

    expect(link.getAttribute('href')).toBe('manifest.portal.de.webmanifest');
  });
});

describe('service worker configuration (requirement 117, decision 345)', () => {
  const config = JSON.parse(readFileSync('ngsw-config.json', 'utf8')) as {
    assetGroups: { resources: { files: string[] } }[];
    dataGroups?: unknown[];
    navigationUrls: string[];
  };
  const files = config.assetGroups.flatMap((group) => group.resources.files);

  it('keeps program files only, never data', () => {
    expect(config.dataGroups ?? []).toEqual([]);
    for (const pattern of files) {
      expect(pattern).not.toMatch(/^\/(api|auth|help-content)\b|config\.json|^\/\*\*$/);
    }
    expect(files).not.toContain('/*.json');
  });

  it('lets the server answer the API, the login, the help and the device setup (requirement 119)', () => {
    expect(config.navigationUrls).toEqual(
      expect.arrayContaining([
        '!/api/**',
        '!/auth/**',
        '!/help-content/**',
        '!/device-setup',
        '!/device-setup/**',
      ]),
    );
  });
});
