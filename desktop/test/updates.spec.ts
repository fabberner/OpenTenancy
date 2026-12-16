import { describe, expect, it } from 'vitest';

import { sourceUrl, updatesEnabled } from '../src/updates';

describe('updates (requirement 101)', () => {
  it('are only checked by signed release builds', () => {
    expect(updatesEnabled(true, { otUpdates: true }, {})).toBe(true);
    expect(updatesEnabled(false, { otUpdates: true }, {})).toBe(false);
    expect(updatesEnabled(true, { otUpdates: false }, {})).toBe(false);
    expect(updatesEnabled(true, {}, {})).toBe(false);
    expect(updatesEnabled(true, { otUpdates: true }, { OT_DESKTOP_NO_UPDATES: '1' })).toBe(false);
  });
});

describe('source address (AGPL-3.0 § 13)', () => {
  it('links a release to its tag and other builds to the repository', () => {
    const repository = {
      repository: { type: 'git', url: 'git+https://github.com/fabberner/OpenTenancy.git' },
    };
    expect(sourceUrl(repository, '2026.12.0-alpha.1')).toBe(
      'https://github.com/fabberner/OpenTenancy/tree/v2026.12.0-alpha.1',
    );
    expect(sourceUrl(repository, '0.0.0-dev')).toBe('https://github.com/fabberner/OpenTenancy');
    expect(sourceUrl({ repository: 'https://git.example.org/fork' }, '2027.1.0')).toBe(
      'https://git.example.org/fork/tree/v2027.1.0',
    );
    expect(sourceUrl({}, '0.0.0-dev')).toBe('https://github.com/fabberner/OpenTenancy');
  });
});
