/*
 * Day or night on the login page (requirement 149, decision 394): light by day, dark at night, by sunrise and sunset
 * of today in the centre of Germany (51.16° N, 10.45° E). Computed here from the date (NOAA approximation, about a
 * minute exact) – no location query, no network. Sets the dark class of keycloak.v2 at night and data-daytime on
 * <html> for the picture. Without JavaScript the page stays light.
 */
(function () {
  'use strict';
  var LATITUDE = 51.16;
  var LONGITUDE = 10.45;
  var RAD = Math.PI / 180;

  /** Sunrise and sunset of the given day as UTC minutes after midnight; null at polar day or night. */
  function sunTimes(date) {
    var start = Date.UTC(date.getUTCFullYear(), 0, 0);
    var day = Math.floor((Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate()) - start) / 86400000);
    var gamma = (2 * Math.PI / 365) * (day - 1);
    var equation = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma) - 0.032077 * Math.sin(gamma)
      - 0.014615 * Math.cos(2 * gamma) - 0.040849 * Math.sin(2 * gamma));
    var declination = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma)
      - 0.006758 * Math.cos(2 * gamma) + 0.000907 * Math.sin(2 * gamma)
      - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);
    var cosHour = Math.cos(90.833 * RAD) / (Math.cos(LATITUDE * RAD) * Math.cos(declination))
      - Math.tan(LATITUDE * RAD) * Math.tan(declination);
    if (cosHour > 1 || cosHour < -1) {
      return null;
    }
    var hour = Math.acos(cosHour) / RAD;
    var noon = 720 - 4 * LONGITUDE - equation;
    return { sunrise: noon - 4 * hour, sunset: noon + 4 * hour };
  }

  function isNight(now) {
    var times = sunTimes(now);
    if (!times) {
      return false;
    }
    var minutes = now.getUTCHours() * 60 + now.getUTCMinutes();
    return minutes < times.sunrise || minutes >= times.sunset;
  }

  function apply() {
    var night = isNight(new Date());
    var root = document.documentElement;
    root.setAttribute('data-daytime', night ? 'night' : 'day');
    root.classList.toggle('pf-v5-theme-dark', night);
    var scheme = document.querySelector('meta[name="color-scheme"]');
    if (scheme) {
      scheme.setAttribute('content', night ? 'dark' : 'light');
    }
  }

  apply();
  // A login page left open across sunset changes with it.
  setInterval(apply, 60000);
})();
