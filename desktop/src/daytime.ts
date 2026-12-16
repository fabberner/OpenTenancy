/** The scenes of the loading screen (requirement 212, decision 600). */
export const SCENES = ['morning', 'day', 'evening'] as const;
export type Scene = (typeof SCENES)[number];

/** The centre of Germany, as on the login page (decision 394). */
const LATITUDE = 51.16;
const LONGITUDE = 10.45;
const RAD = Math.PI / 180;
const MINUTE = 60_000;
/** The morning lasts from an hour before sunrise until 10:00. */
const BEFORE_SUNRISE = 60;
const MORNING_ENDS = 10;

/**
 * Sunrise and sunset of the UTC day of `date` (NOAA approximation, about a minute exact) – no location, no network. The
 * same formula as in js/daytime.js of the login page.
 */
export function sunTimes(date: Date): { sunrise: Date; sunset: Date } {
  const midnight = Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate());
  const day = (midnight - Date.UTC(date.getUTCFullYear(), 0, 0)) / 86_400_000;
  const gamma = ((2 * Math.PI) / 365) * (day - 1);
  const equation =
    229.18 *
    (0.000075 +
      0.001868 * Math.cos(gamma) -
      0.032077 * Math.sin(gamma) -
      0.014615 * Math.cos(2 * gamma) -
      0.040849 * Math.sin(2 * gamma));
  const declination =
    0.006918 -
    0.399912 * Math.cos(gamma) +
    0.070257 * Math.sin(gamma) -
    0.006758 * Math.cos(2 * gamma) +
    0.000907 * Math.sin(2 * gamma) -
    0.002697 * Math.cos(3 * gamma) +
    0.00148 * Math.sin(3 * gamma);
  // At this latitude the sun rises and sets on every day of the year.
  const hour =
    Math.acos(
      Math.cos(90.833 * RAD) / (Math.cos(LATITUDE * RAD) * Math.cos(declination)) -
        Math.tan(LATITUDE * RAD) * Math.tan(declination),
    ) / RAD;
  const noon = 720 - 4 * LONGITUDE - equation;
  return {
    sunrise: new Date(midnight + (noon - 4 * hour) * MINUTE),
    sunset: new Date(midnight + (noon + 4 * hour) * MINUTE),
  };
}

/** Which scene fits now; OT_DESKTOP_SCENE sets it for tests and pictures. */
export function sceneAt(now: Date, wanted = process.env.OT_DESKTOP_SCENE): Scene {
  const set = SCENES.find((scene) => scene === wanted);
  if (set) {
    return set;
  }
  const { sunrise, sunset } = sunTimes(now);
  if (now >= sunset || now.getTime() < sunrise.getTime() - BEFORE_SUNRISE * MINUTE) {
    return 'evening';
  }
  return now.getHours() < MORNING_ENDS ? 'morning' : 'day';
}
