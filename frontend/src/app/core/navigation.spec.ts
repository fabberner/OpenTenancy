import { AREAS, NAVIGATION, belongsTo } from './navigation';

describe('navigation (decision 541)', () => {
  const entry = (key: string) => NAVIGATION.find((item) => item.key === key)!;

  it('combines pages into one entry that opens the first and is active on all of them', () => {
    const communication = entry('communication');
    expect(communication.path).toBe('inbox');
    for (const url of ['/inbox', '/correspondence', '/dispatches?q=x', '/inbox/12']) {
      expect(belongsTo(communication, url)).toBe(true);
    }
    expect(belongsTo(communication, '/documents')).toBe(false);
    expect(belongsTo(entry('concerns'), '/requests/5')).toBe(true);
    expect(belongsTo(entry('tasks'), '/processes/3')).toBe(true);
    expect(belongsTo(entry('maintenance'), '/service-contracts/1')).toBe(true);
    expect(belongsTo(entry('leases'), '/listings/7')).toBe(true);
    // "/leases" must not mark "/leasesX" and vice versa.
    expect(belongsTo(entry('leases'), '/leasesx')).toBe(false);
  });

  it('lists every page of an area once in the navigation', () => {
    const paths = NAVIGATION.flatMap((item) => [item.path, ...(item.also ?? [])]);
    for (const tabs of Object.values(AREAS)) {
      for (const tab of tabs) {
        expect(paths.filter((p) => p === tab.path)).toHaveLength(1);
      }
    }
  });
});
