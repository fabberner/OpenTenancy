import { describe, expect, it } from 'vitest';

import { sceneAt, sunTimes } from '../src/daytime';

/** A time of day on this computer; the scenes use the clock of the computer for "until 10:00". */
const at = (time: string) => new Date(time);

describe('the scene of the loading screen (requirement 212, decision 600)', () => {
  it('computes sunrise and sunset in the centre of Germany', () => {
    // 21 June and 21 December 2026 in Mühlhausen, by the almanac: 5:05–21:36 and 8:20–16:15.
    const summer = sunTimes(at('2026-06-21T10:00:00Z'));
    expect(Math.abs(summer.sunrise.getTime() - Date.UTC(2026, 5, 21, 3, 5))).toBeLessThan(
      5 * 60_000,
    );
    expect(Math.abs(summer.sunset.getTime() - Date.UTC(2026, 5, 21, 19, 36))).toBeLessThan(
      5 * 60_000,
    );
    const winter = sunTimes(at('2026-12-21T10:00:00Z'));
    expect(Math.abs(winter.sunrise.getTime() - Date.UTC(2026, 11, 21, 7, 20))).toBeLessThan(
      5 * 60_000,
    );
    expect(Math.abs(winter.sunset.getTime() - Date.UTC(2026, 11, 21, 15, 15))).toBeLessThan(
      5 * 60_000,
    );
  });

  it.each([
    ['2026-12-14T07:00:00+01:00', 'evening'],
    ['2026-12-14T07:30:00+01:00', 'morning'],
    ['2026-12-14T09:59:00+01:00', 'morning'],
    ['2026-12-14T10:00:00+01:00', 'day'],
    ['2026-12-14T16:00:00+01:00', 'day'],
    ['2026-12-14T16:30:00+01:00', 'evening'],
    ['2026-12-14T23:59:00+01:00', 'evening'],
    ['2026-06-21T00:30:00+02:00', 'evening'],
    ['2026-06-21T03:50:00+02:00', 'evening'],
    ['2026-06-21T04:30:00+02:00', 'morning'],
    ['2026-06-21T21:00:00+02:00', 'day'],
    ['2026-06-21T22:00:00+02:00', 'evening'],
  ])('%s: %s', (time, scene) => {
    expect(sceneAt(at(time), undefined)).toBe(scene);
  });

  it('takes the scene that is asked for, but no unknown one', () => {
    const noon = at('2026-06-21T12:00:00+02:00');
    expect(sceneAt(noon, 'evening')).toBe('evening');
    expect(sceneAt(noon, 'storm')).toBe('day');
  });
});
