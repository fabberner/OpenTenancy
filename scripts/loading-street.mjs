#!/usr/bin/env node
// The pictures of the loading screen and of the login page of the desktop app (requirement 212), drawn from the street
// of the login page (scripts/login-street.mjs):
//   node scripts/loading-street.mjs
// The output is checked in; desktop/test/street.spec.ts checks that it is up to date.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { DAY, NIGHT, sky, street } from './login-street.mjs';

const root = fileURLToPath(new URL('..', import.meta.url));
const WIDTH = 1600;
const HEIGHT = 300;
const GROUND = 286;

const FAR = {
  day: '#c6d1f8',
  night: '#1d2542',
  dawn: '#8f7f9f',
  sunrise: '#f0cdbf',
};
const DAWN = {
  wall: ['#8c93c4', '#7d86ba', '#9da3cf'],
  roof: ['#5d699f', '#4f5c96'],
  chimney: '#4f5c96',
  window: '#565f92',
  lit: '#ffd36b',
  door: '#4f598c',
  ground: '#6d7195',
  tree: '#5f7c78',
  trunk: '#54495a',
  litShare: 0.3,
};
const SUNRISE = {
  ...DAY,
  wall: ['#f0dfe6', '#dfd6ec', '#f7e8e6'],
  window: '#fff6ea',
  lit: '#ffe08a',
};

// Width and top of the walls of the second row of houses; the widths add up to the width of the picture.
const FAR_HOUSES = [
  [117, 84],
  [125, 59],
  [150, 104],
  [150, 50],
  [110, 92],
  [133, 71],
  [133, 42],
  [133, 75],
  [150, 55],
  [120, 95],
  [139, 48],
  [140, 80],
];
const LANTERNS = [293, 624, 938, 1258, 1567];
/** The house people move into: the one in the middle of the picture. */
const HOME = { from: 780, to: 930 };

const round = (value) => Math.round(value * 10) / 10;
const svg = (x, y, width, height, content) =>
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${x} ${y} ${width} ${height}" width="${width}" height="${height}">${content}</svg>\n`;
const inner = (picture) => picture.replace(/^<svg[^>]*>/, '').replace(/<\/svg>$/, '');

function farHouses(color) {
  let path = `M0 ${GROUND}`;
  let x = 0;
  for (const [width, top] of FAR_HOUSES) {
    path += `V${top}L${round(x + width / 2)} ${round(top - width * 0.32)}L${x + width} ${top}`;
    x += width;
  }
  return `<path d="${path}V${GROUND}Z" fill="${color}"/>`;
}

const lanterns = (colors, lamp) =>
  LANTERNS.map(
    (x) =>
      `<path d="M${x} ${GROUND}V214" stroke="${colors.trunk}" stroke-width="4"/><circle cx="${x}" cy="206" r="8" fill="${lamp}"/>`,
  ).join('');

const WINDOW =
  /<rect x="([\d.]+)" y="([\d.]+)" width="(20|18)" height="(26|20)" rx="2" fill="[^"]*"\/>/g;
const TREE = /<rect x="[\d.]+" y="252" width="6" height="34"[^>]*\/>(<circle[^>]*\/>){3}/g;
const DOOR = /<rect x="([\d.]+)" y="(246)" width="(28)" height="(40)" rx="3" fill="[^"]*"\/>/g;
const boxes = (pattern) =>
  [...street(DAY).matchAll(pattern)].map((match) => match.slice(1, 5).map(Number));
const windows = boxes(WINDOW);
const doors = boxes(DOOR);
const homeWindows = windows.filter(([x]) => x > HOME.from && x < HOME.to);

function houses(colors, far, { empty = false } = {}) {
  let picture = inner(street(colors));
  if (empty) {
    picture = picture.replace(WINDOW, (rect, x) =>
      x > HOME.from && x < HOME.to ? rect.replace(/fill="[^"]*"/, `fill="${colors.window}"`) : rect,
    );
  }
  // The trees stand in front of all houses.
  const trees = picture.match(TREE).join('');
  return farHouses(far) + picture.replace(TREE, '') + trees + lanterns(colors, colors.window);
}

/** A window somebody lives behind: light, curtains and, below every second one, a box of flowers. */
function curtain(index) {
  const color = index % 3 === 1 ? '#f3b9a6' : '#ffffff';
  const flowers =
    index % 2 === 0
      ? '<rect x="1" y="25" width="24" height="6" rx="1.5" fill="#b9705a"/>' +
        '<circle cx="6" cy="23" r="3.6" fill="#7fae7a"/><circle cx="13" cy="22" r="4" fill="#7fae7a"/><circle cx="20" cy="23" r="3.6" fill="#7fae7a"/>'
      : '';
  return (
    '<rect x="3" width="20" height="26" rx="2" fill="#ffd35c"/>' +
    `<path d="M3 0H13Q11 16 3 22ZM23 0H13Q15 16 23 22Z" fill="${color}"/>${flowers}`
  );
}
const curtains = homeWindows
  .map(([x, y], index) => `<g transform="translate(${round(x - 3)} ${y})">${curtain(index)}</g>`)
  .join('');

/** All windows and doors lit and the lanterns on: the end of "The lights go on". */
const evening = houses({ ...NIGHT, window: NIGHT.lit, door: NIGHT.lit }, FAR.night);

const person = (shirt, hair) =>
  '<path d="M7 27V39M13 27V39" stroke="#3b4260" stroke-width="4" stroke-linecap="round"/>' +
  `<rect x="4" y="12" width="12" height="17" rx="5" fill="${shirt}"/><circle cx="10" cy="6.500" r="5.400" fill="#e8b793"/>` +
  `<path d="M4.400 6.500a5.600 5.600 0 0 1 11.200 0q-5.600 -4 -11.200 0Z" fill="${hair}"/>`;

const MOON = '<path d="M36 4a34 34 0 1 0 36 46a30 30 0 0 1-36-46Z" fill="#f3f0dc"/>';
const CLOUD =
  '<g fill="#ffffff"><ellipse cx="72" cy="39" rx="70" ry="20"/><ellipse cx="110" cy="25" rx="42" ry="19"/><ellipse cx="50" cy="27" rx="28" ry="14"/></g>';
/** The stars of the login page without its moon, and none where the moon of a scene passes (morning, evening). */
const stars = inner(sky(true))
  .match(/<circle [^>]*fill="#e8ecff"[^>]*\/>/g)
  .filter((star) => {
    const [x, y] = [...star.matchAll(/c[xy]="([\d.]+)"/g)].map((match) => Number(match[1]));
    return (
      !(x > 1270 && x < 1366 && y > 40 && y < 210) && !(x > 430 && x < 526 && y > 80 && y < 250)
    );
  })
  .join('');

const picture = (content) => svg(0, 0, WIDTH, HEIGHT, content);
const day = picture(houses(DAY, FAR.day, { empty: true }) + curtains);
const night = picture(houses({ ...NIGHT, litShare: 0, lit: NIGHT.window }, FAR.night));
const lit = picture(evening);

const DESKTOP = 'desktop/static/street';
const LOGIN = 'backend/src/main/resources/desktop-login';

/** Every generated file with its content. */
export function files() {
  return {
    [`${DESKTOP}/day.svg`]: day,
    [`${DESKTOP}/day-empty.svg`]: picture(houses(DAY, FAR.day, { empty: true })),
    [`${DESKTOP}/night.svg`]: night,
    [`${DESKTOP}/evening.svg`]: lit,
    [`${DESKTOP}/dawn.svg`]: picture(houses(DAWN, FAR.dawn)),
    [`${DESKTOP}/sunrise.svg`]: picture(houses(SUNRISE, FAR.sunrise)),
    [`${DESKTOP}/stars.svg`]: svg(0, 0, WIDTH, 360, stars),
    [`${DESKTOP}/moon.svg`]: svg(0, 0, 76, 76, MOON),
    [`${DESKTOP}/cloud.svg`]: svg(0, 0, 160, 60, CLOUD),
    [`${DESKTOP}/logo.svg`]: readFileSync(join(root, 'docs/brand/icon.svg'), 'utf8').trim() + '\n',
    [`${DESKTOP}/van.svg`]: svg(
      0,
      0,
      140,
      80,
      '<ellipse cx="72" cy="76" rx="68" ry="3.500" fill="#5a6079" fill-opacity="0.35"/><rect x="2" y="2" width="94" height="66" rx="5" fill="#2f4db3"/>' +
        '<path d="M2 54H96V63a5 5 0 0 1-5 5H7a5 5 0 0 1-5-5Z" fill="#253f99"/><path d="M96 20H117q5 0 7 5L134 42q2 3 2 6V63a5 5 0 0 1-5 5H96Z" fill="#4460cc"/>' +
        '<path d="M102 26H115q3 0 4 3L125 42H102Z" fill="#e3ecff"/><rect x="130" y="50" width="6" height="7" rx="2" fill="#ffd66b"/>' +
        '<g transform="translate(24 12) scale(0.8)" fill="none" stroke="#fff" stroke-linecap="round"><circle cx="16" cy="22" r="11" stroke-width="5.500"/><path d="M27.500 22H50" stroke-width="5.500"/><path d="M39 22v8M46 22v6" stroke-width="4.500"/></g>',
    ),
    [`${DESKTOP}/wheel.svg`]: svg(
      0,
      0,
      20,
      20,
      '<circle cx="10" cy="10" r="10" fill="#2b3150"/><circle cx="10" cy="10" r="4.500" fill="#c4c6d0"/><path d="M10 2v16M2 10h16" stroke="#8d94ad" stroke-width="1.600"/>',
    ),
    [`${DESKTOP}/sofa.svg`]: svg(
      0,
      0,
      44,
      24,
      '<rect x="4" width="36" height="14" rx="4" fill="#3f8f8a"/><rect y="7" width="44" height="12" rx="4" fill="#54a8a2"/><path d="M5 19v4M39 19v4" stroke="#3b4260" stroke-width="2.500"/>',
    ),
    [`${DESKTOP}/box.svg`]: svg(
      0,
      0,
      18,
      16,
      '<rect width="18" height="16" rx="1" fill="#c99a62"/><path d="M9 0v16" stroke="#e7c795" stroke-width="3"/>',
    ),
    [`${DESKTOP}/plant.svg`]: svg(
      0,
      0,
      16,
      28,
      '<path d="M7 16L4 28H13L10 16Z" fill="#b9705a"/><path d="M8.500 18Q0 10 3 1Q9 6 8.500 18Q9 4 16 2Q17 12 8.500 18Z" fill="#6ea069"/>',
    ),
    [`${DESKTOP}/mover.svg`]: svg(
      0,
      0,
      20,
      34,
      '<rect x="4" y="13" width="12" height="18" rx="5" fill="#e0753f"/><circle cx="10" cy="7" r="5.400" fill="#e8b793"/><path d="M1 6a6 6 0 0 1 14.600 0Z" fill="#2f4db3"/><path d="M12 18L2 23" stroke="#c9602d" stroke-width="3.600" stroke-linecap="round"/>',
    ),
    [`${DESKTOP}/resident-1.svg`]: svg(0, 0, 20, 41, person('#d0607a', '#5b3a29')),
    [`${DESKTOP}/resident-2.svg`]: svg(0, 0, 20, 41, person('#3f8f8a', '#2b2622')),
    [`${DESKTOP}/arm.svg`]: svg(
      0,
      0,
      14,
      16,
      '<path d="M2 14L10 3" stroke="#d0607a" stroke-width="3.600" stroke-linecap="round"/><circle cx="10.600" cy="2.400" r="2.400" fill="#e8b793"/>',
    ),
    [`${DESKTOP}/dog.svg`]: svg(
      0,
      0,
      22,
      18,
      '<path d="M5 17v-6M14 17v-6" stroke="#a8743f" stroke-width="2.600"/><rect x="2" y="5" width="14" height="7" rx="3.500" fill="#b9824b"/><circle cx="17" cy="4.500" r="4" fill="#b9824b"/>',
    ),
    [`${DESKTOP}/door.svg`]: svg(
      0,
      0,
      28,
      40,
      '<rect width="28" height="40" rx="3" fill="#ffe08a"/><path d="M0 3a3 3 0 0 1 3-3L9 4V36L0 40Z" fill="#6f86d9"/>',
    ),
    ...Object.fromEntries(
      homeWindows.map((_, index) => [
        `${DESKTOP}/curtain-${index}.svg`,
        svg(0, 0, 26, 32, curtain(index)),
      ]),
    ),
    // Where the lights are, for starting.js: [x, y, width, height].
    [`${DESKTOP}/places.js`]: `'use strict';\n/* Generated by scripts/loading-street.mjs (requirement 212). */\nwindow.streetPlaces = ${JSON.stringify({ windows, doors, lanterns: LANTERNS, home: homeWindows })};\n`,
    [`${LOGIN}/street-day.svg`]: day,
    [`${LOGIN}/street-night.svg`]: lit,
    // Sun, moon and clouds stand where starting.js puts them.
    [`${LOGIN}/sky-day.svg`]: svg(
      0,
      0,
      WIDTH,
      360,
      `<circle cx="1320" cy="96" r="40" fill="#ffd66b"/><g transform="translate(228 71)">${CLOUD}</g><g transform="translate(1010 176) scale(0.83)">${CLOUD}</g>`,
    ),
    [`${LOGIN}/sky-night.svg`]: svg(
      0,
      0,
      WIDTH,
      360,
      `${stars}<g transform="translate(1280 52)">${MOON}</g>`,
    ),
    [`${LOGIN}/daytime.js`]: readFileSync(
      join(root, 'infra/self-hosting/keycloak-themes/opentenancy/login/resources/js/daytime.js'),
      'utf8',
    ),
  };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  for (const [file, content] of Object.entries(files())) {
    mkdirSync(dirname(join(root, file)), { recursive: true });
    writeFileSync(join(root, file), content);
    console.log(file);
  }
}
