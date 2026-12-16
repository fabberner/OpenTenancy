import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

import { describe, expect, it } from 'vitest';

import type { Installation } from '../src/installations';
import { classify, isOwnPage } from '../src/navigation';

const nas: Installation = {
  id: '1',
  url: 'https://nas.local:8443',
  name: 'NAS',
  authority: 'https://nas.local:8444/realms/opentenancy',
};

describe('classify', () => {
  it('keeps the installation and its login in the app', () => {
    expect(classify('https://nas.local:8443/app/units', nas)).toBe('app');
    expect(
      classify('https://nas.local:8444/realms/opentenancy/protocol/openid-connect/auth', nas),
    ).toBe('app');
  });

  it('opens blob URLs of the installation in a window', () => {
    expect(classify('blob:https://nas.local:8443/0b1c2d3e', nas)).toBe('window');
    expect(classify('blob:https://evil.example/0b1c2d3e', nas)).toBe('blocked');
  });

  it('sends other web addresses and mail links to the system', () => {
    expect(classify('https://www.gesetze-im-internet.de/bgb/', nas)).toBe('external');
    expect(classify('https://nas.local:9999/', nas)).toBe('external');
    expect(classify('mailto:tenant@example.com', nas)).toBe('external');
  });

  it('blocks other schemes and broken addresses', () => {
    expect(classify('file:///etc/passwd', nas)).toBe('blocked');
    expect(classify('javascript:alert(1)', nas)).toBe('blocked');
    expect(classify('not a url', nas)).toBe('blocked');
  });

  it('keeps nothing in the app without an installation', () => {
    expect(classify('https://nas.local:8443/', undefined)).toBe('external');
    expect(classify('blob:https://nas.local:8443/x', undefined)).toBe('blocked');
  });
});

describe('isOwnPage', () => {
  const dir = join('/Applications', 'OpenTenancy app', 'resources', 'static');
  const page = (name: string) => pathToFileURL(join(dir, name)).href;

  it('accepts the pages of the app, also with query and fragment', () => {
    expect(isOwnPage(`${page('start.html')}?lang=de`, dir)).toBe(true);
    expect(isOwnPage(page('starting.html'), dir)).toBe(true);
    expect(isOwnPage(`${page('backup.html')}#list`, dir)).toBe(true);
    expect(isOwnPage(page('mail.html'), dir)).toBe(true);
  });

  it('refuses other local files and other schemes (finding 5.5)', () => {
    expect(isOwnPage(page('other.html'), dir)).toBe(false);
    expect(isOwnPage(pathToFileURL(join('/tmp', 'start.html')).href, dir)).toBe(false);
    expect(isOwnPage('https://nas.local:8443/start.html', dir)).toBe(false);
    expect(isOwnPage(undefined, dir)).toBe(false);
    expect(isOwnPage('not a url', dir)).toBe(false);
  });
});
