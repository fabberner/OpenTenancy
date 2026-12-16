'use strict';
/*
 * The loading screen while the local app starts its database and backend (requirement 212): one film per scene. All
 * movements are animations of the browser on one common time (`FILM`); `direct` only changes their speed, so that the
 * film follows the steps of the start without a jump.
 */
const FILM = 14_000;
/** The part of the film that belongs to each step of the start. */
const PARTS = { unpack: [0, 3000], database: [3000, 7500], backend: [7500, FILM] };
/**
 * Speed while the film is behind the start, speed of the last part – so that the film is almost through when a usual
 * start (9 to 10 seconds) is – and how often the speed is looked at.
 */
const CATCH_UP = 2;
const LAST_PART = 1.2;
const LOOK = 250;

const places = window.streetPlaces;
const sky = document.getElementById('sky');
const stage = document.getElementById('stage');
const query = new URLSearchParams(location.search);
const scene = ['morning', 'day', 'evening'].find((s) => s === query.get('scene')) ?? 'day';
const film = [];

// ---- building blocks ------------------------------------------------------------------------------------------

/** Adds an element with classes; `box` is [x, y, width, height] in pixels. */
function add(parent, classes, box) {
  const element = document.createElement('div');
  element.className = classes;
  if (box) {
    ['left', 'top', 'width', 'height'].forEach((side, i) => {
      if (box[i] !== undefined) {
        element.style[side] = `${box[i]}px`;
      }
    });
  }
  parent.append(element);
  return element;
}

/** Adds a picture from static/street. */
function draw(parent, name, box, classes = '') {
  const element = add(parent, `thing ${classes}`, box);
  const image = document.createElement('img');
  image.src = `street/${name}.svg`;
  image.alt = '';
  element.append(image);
  return element;
}

/**
 * A movement in the film: `keys` are [time, value, easing to the next key]. Before the first and after the last key
 * the value stays.
 */
function move(element, property, keys) {
  const frames = keys.map(([time, value, easing = 'ease-in-out']) => ({
    offset: time / FILM,
    [property]: value,
    easing,
  }));
  if (frames[0].offset > 0) {
    frames.unshift({ ...frames[0], offset: 0 });
  }
  if (frames[frames.length - 1].offset < 1) {
    frames.push({ ...frames[frames.length - 1], offset: 1 });
  }
  film.push(element.animate(frames, { duration: FILM, fill: 'both' }));
}

const show = (element, from, duration = 600) =>
  move(element, 'opacity', [
    [from, 0],
    [from + duration, 1],
  ]);
const hide = (element, from, duration = 600) =>
  move(element, 'opacity', [
    [from, 1],
    [from + duration, 0],
  ]);
const x = (value) => `translateX(${value}px)`;
/** A walk as keys for `move`. */
const path = ([from, start, to, end]) => [
  [from, x(start), 'linear'],
  [to, x(end), 'linear'],
];

/** The part of the sky that stands where it does on the login page. */
function heaven() {
  const element = add(sky, '');
  element.id = 'heaven';
  return element;
}

function clouds(parent) {
  const group = add(parent, 'layer');
  draw(group, 'cloud', [228, 71, 160, 60], 'drift');
  const far = add(group, 'thing', [1010, 176]);
  far.style.transform = 'scale(0.83)';
  far.style.transformOrigin = '0 0';
  draw(far, 'cloud', [0, 0, 160, 60], 'drift slow');
  return group;
}

// ---- the scenes -----------------------------------------------------------------------------------------------

/** "The morning breaks": night, dawn, sunrise and day flow into each other while the sun comes up. */
function morning() {
  add(sky, 'air night');
  const dawn = add(sky, 'air dawn');
  const sunrise = add(sky, 'air sunrise');
  const day = add(sky, 'air day');
  const above = heaven();
  hide(draw(above, 'stars', [0, 0, 1600, 360]), 0, 6000);
  const moon = draw(above, 'moon', [440, 90, 76, 76]);
  hide(moon, 2000, 5000);
  move(moon, 'transform', [
    [0, 'translateY(0)', 'linear'],
    [7000, 'translateY(150px)'],
  ]);
  const sun = add(above, 'thing sun', [1280, 56, 80, 80]);
  move(sun, 'transform', [
    [1500, 'translateY(72vh)', 'cubic-bezier(0.3, 0.2, 0.4, 1)'],
    [FILM, 'translateY(0)'],
  ]);
  show(clouds(above), 8500, 5000);

  add(stage, 'street night');
  const streets = ['dawn', 'sunrise', 'day'].map((name) => add(stage, `street layer ${name}`));
  const times = [
    [0, 5500],
    [4500, 5000],
    [8500, 5000],
  ];
  [dawn, sunrise, day].forEach((air, i) => show(air, ...times[i]));
  streets.forEach((street, i) => show(street, ...times[i]));
  move(document.querySelector('main'), 'color', [
    [6000, '#f1f3ff'],
    [6500, '#191c20'],
  ]);
}

/** "Moving in": a van arrives, the furniture goes into the empty house, and somebody lives there. */
function day(texts) {
  add(sky, 'air day');
  const above = heaven();
  add(above, 'thing sun', [1280, 56, 80, 80]);
  clouds(above);
  add(stage, 'street day-empty');

  places.home.forEach(([left, top], i) => {
    const curtain = draw(stage, `curtain-${i}`, [left - 3, top, 26, 32]);
    show(curtain, 7800 + i * 430, 700);
    move(curtain, 'transform', [
      [7800 + i * 430, 'translateY(6px)', 'ease-out'],
      [8500 + i * 430, 'none'],
    ]);
  });
  show(draw(stage, 'door', [841, 246, 28, 40]), 2900, 500);

  const toLet = add(stage, 'thing sign', [812, 219, 86, 19]);
  toLet.textContent = texts.signToLet;
  hide(toLet, 11_650, 300);
  const let_ = add(stage, 'thing sign let', [812, 219, 86, 19]);
  let_.textContent = texts.signLet;
  show(let_, 11_650, 300);

  // The furniture: unloaded one by one, then carried through the door (its middle is at 855). `down` is the time when
  // a piece stands on the pavement, `up` when it is picked up again.
  const things = [
    { name: 'sofa', box: [790, 268, 44, 24], down: 4200, up: 10_750 },
    { name: 'box', box: [796, 253, 18, 16], down: 5500, up: 9400 },
    { name: 'plant', box: [818, 241, 16, 28], down: 6800, up: 8050 },
  ];
  // The mover walks behind each piece: [time, position, time, position]. He starts and ends behind the van.
  const behindVan = 908;
  const out = [];
  const back = [];
  for (const { name, box, down, up } of things) {
    const element = draw(stage, name, box);
    element.style.transformOrigin = '50% 100%';
    const beside = box[0] + box[2] + 2;
    move(element, 'opacity', [
      [down - 700, 0],
      [down - 600, 1],
      [up + 700, 1],
      [up + 850, 0],
    ]);
    move(element, 'transform', [
      [down - 700, x(behindVan - beside), 'linear'],
      [down, x(0)],
      [up + 50, x(0), 'linear'],
      [up + 850, `${x(855 - box[0] - box[2] / 2)} scale(0.8)`],
    ]);
    out.push([down - 700, behindVan, down, beside], [down + 60, beside, down + 560, behindVan]);
    back.unshift([up - 500, 845, up, box[0] - 14], [up + 50, box[0] - 14, up + 850, 838]);
  }
  const steps = [...out, ...back];
  const mover = add(stage, 'thing', [0, 257, 20, 34]);
  const legs = ['leg back', 'leg'].map((classes) => add(mover, `thing ${classes}`, [8, 18]));
  const body = draw(mover, 'mover', [0, 0, 20, 34]);
  const unloaded = steps[5][2];
  move(mover, 'transform', [
    ...steps.slice(0, 6).flatMap(path),
    [unloaded + 1, x(845)],
    ...steps.slice(6).flatMap(path),
  ]);
  move(
    body,
    'transform',
    steps.map(([from, start, , end]) => [from, end < start ? 'none' : 'scaleX(-1)', 'step-end']),
  );
  move(mover, 'opacity', [
    [3000, 0],
    [3300, 1, 'step-end'],
    [unloaded, 0],
    ...back
      .filter((_, i) => i % 2 === 0)
      .flatMap(([from]) => [
        [from, 0],
        [from + 150, 1],
        [from + 1200, 1],
        [from + 1350, 0],
      ]),
  ]);
  legs.forEach((leg, side) => {
    const swing = [];
    for (const [from, , to] of steps) {
      const count = Math.max(2, Math.round((to - from) / 170));
      for (let i = 0; i <= count; i++) {
        const angle = i === 0 || i === count ? 0 : (i + side) % 2 ? 24 : -24;
        swing.push([from + ((to - from) * i) / count, `rotate(${angle}deg)`]);
      }
    }
    move(leg, 'transform', swing);
  });

  const residents = add(stage, 'thing', [790, 251]);
  draw(residents, 'resident-1', [0, 0, 20, 41]);
  draw(residents, 'arm', [13, 2, 14, 16], 'wave');
  draw(residents, 'resident-2', [26, 0, 20, 41], 'wag');
  draw(residents, 'dog', [10, 26, 22, 18], 'wag');
  show(residents, 11_750, 500);
  move(residents, 'transform', [
    [11_750, x(40), 'ease-out'],
    [12_700, x(0)],
  ]);

  // The van in front of everything; its wheels turn as far as it drives (radius 10).
  const van = add(stage, 'thing', [904, 220, 140, 80]);
  draw(van, 'van', [0, 0, 140, 80]);
  const wheels = [14, 104].map((left) => draw(van, 'wheel', [left, 57, 20, 20]));
  wheels.forEach((wheel) => (wheel.firstChild.width = 20));
  const drive = (value, turned) => [
    [0, value(-1150), 'cubic-bezier(0.2, 0.55, 0.3, 1)'],
    [2900, value(0)],
    [12_000, value(0), 'cubic-bezier(0.6, 0, 0.85, 0.65)'],
    [FILM, value(turned)],
  ];
  move(van, 'transform', drive(x, 1150));
  const angle = (distance) => `rotate(${(distance / 10) * (180 / Math.PI)}deg)`;
  wheels.forEach((wheel) => move(wheel, 'transform', drive(angle, 1150)));
}

/** "The lights go on": window after window, then the lanterns and the doors. */
function evening() {
  add(sky, 'air night');
  const above = heaven();
  const stars = add(above, 'layer');
  draw(stars, 'stars', [0, 0, 1600, 360], 'twinkle');
  move(stars, 'opacity', [
    [0, 0.35],
    [9000, 1],
  ]);
  const moon = draw(above, 'moon', [1280, 52, 76, 76]);
  move(moon, 'transform', [
    [0, 'translateY(70px)', 'ease-out'],
    [FILM, 'none'],
  ]);

  add(stage, 'street night');
  for (const side of ['left', 'right']) {
    show(add(stage, `street layer evening ${side}`), 500, 11_000);
  }
  // Always the same order, spread over the street; the distances get a little shorter towards the end.
  const order = places.windows.map((place, i) => ({
    place,
    key: (i * 37) % places.windows.length,
  }));
  order.sort((a, b) => a.key - b.key);
  order.forEach(({ place }, i) => {
    show(add(stage, 'thing light', place), 200 + 11_000 * (i / order.length) ** 0.85, 900);
  });
  places.doors.forEach((place, i) => {
    show(add(stage, 'thing light door', place), 10_200 + ((i * 7) % 10) * 220, 900);
  });
  places.lanterns.forEach((place, i) => {
    show(add(stage, 'thing glow', [place - 34, 172, 68, 68]), 4200 + ((i * 3) % 5) * 700, 1200);
  });
}

// ---- the speed ------------------------------------------------------------------------------------------------

let part = PARTS.unpack;
let speed = 1;

/** How fast the film should run now: faster when it is behind, slower towards the end of a part that is not over. */
function wantedSpeed(time) {
  if (time < part[0]) {
    return CATCH_UP;
  }
  // The last part runs to its end: then the street is finished, whether the start is or not.
  return part[1] === FILM ? LAST_PART : Math.min(1, Math.max(0, (part[1] - time) / 900));
}

function direct() {
  const time = film[0]?.currentTime ?? 0;
  // Never from one speed to another at once.
  const wanted = wantedSpeed(time);
  const next = Math.abs(wanted - speed) < 0.05 ? wanted : speed + (wanted - speed) * 0.5;
  if (next !== speed) {
    speed = next;
    film.forEach((animation) => animation.updatePlaybackRate(speed));
  }
}

function fit() {
  // The height of the street as in starting.css and login.css.
  const height = Math.min(540, Math.max(180, window.innerHeight * 0.44));
  stage.style.transform = `scale(${height / 300})`;
}

let names;
let current = 'unpack';

/** A step of the start has begun: its words and its part of the film. */
function enter(name) {
  if (PARTS[name]) {
    current = name;
    part = PARTS[name];
    if (names) {
      document.getElementById('step').textContent = names[name];
    }
  }
}

// Before anything asynchronous: the first steps come right after the page has loaded.
window.ot.onStep(enter);

void (async () => {
  const texts = await window.ot.texts();
  document.documentElement.lang = query.get('lang') ?? 'en';
  document.title = texts.appName;
  document.body.classList.add(scene);
  document.getElementById('title').textContent = texts.startingTitle;
  names = { unpack: texts.stepUnpack, database: texts.stepDatabase, backend: texts.stepBackend };
  enter(current);

  fit();
  window.addEventListener('resize', fit);
  ({ morning, day, evening })[scene](texts);
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
    film.forEach((animation) => animation.finish());
  } else {
    setInterval(direct, LOOK);
  }
})();
