// The street scene behind the login (requirements 139 and 149, decision 393): a row of houses with saddle roofs of one
// pitch, chimneys, dormers and trees, and a sky with sun and clouds by day or moon and stars at night. Generated from
// this description by scripts/brand-assets.mjs (no hand-edited SVG); the same seed gives the same drawing.

const WIDTH = 1600;
const HEIGHT = 300;
const GROUND = 286;

/** The colours of the light (day) and dark (night) pictures; the night has lit windows. */
export const DAY = {
  wall: ['#dde3ff', '#cfd8fb', '#e9edff'],
  roof: ['#8ea2e6', '#6f86d9'],
  chimney: '#6f86d9',
  window: '#f9f9ff',
  lit: '#ffe08a',
  door: '#9fb0e8',
  ground: '#c4c6d0',
  tree: '#a9c9a4',
  trunk: '#8a7a6a',
  litShare: 0.18,
};
export const NIGHT = {
  wall: ['#2a3352', '#232b47', '#313b5e'],
  roof: ['#3d4a78', '#4a5a91'],
  chimney: '#4a5a91',
  window: '#1a2036',
  lit: '#ffd36b',
  door: '#1d2440',
  ground: '#2a2e3a',
  tree: '#24352f',
  trunk: '#3a3330',
  litShare: 0.4,
};

// x, width, wall height, storeys of each house; the tile repeats seamlessly (the last house ends before 1600).
const HOUSES = [
  [10, 150, 150, 3],
  [175, 112, 230, 5],
  [300, 190, 120, 2],
  [505, 112, 196, 4],
  [630, 132, 128, 3],
  [780, 150, 214, 4],
  [945, 112, 150, 3],
  [1070, 180, 176, 4],
  [1265, 120, 228, 5],
  [1400, 160, 136, 3],
];

/** Deterministic pseudo-random numbers (Park–Miller), so every run draws the same windows. */
function random(seed) {
  let state = seed;
  return () => (state = (state * 16807) % 2147483647) / 2147483647;
}

const round = (value) => Math.round(value * 10) / 10;

function windows(x, width, top, storeys, colors, next) {
  let svg = '';
  const columns = Math.max(2, Math.round(width / 44));
  const gap = width / columns;
  const rowHeight = (GROUND - top - 46) / storeys;
  for (let row = 0; row < storeys; row++) {
    for (let column = 0; column < columns; column++) {
      const wx = round(x + gap * column + gap / 2 - 10);
      const wy = round(top + 18 + row * rowHeight);
      if (wy + 26 > GROUND - 50) continue;
      const fill = next() < colors.litShare ? colors.lit : colors.window;
      svg += `<rect x="${wx}" y="${wy}" width="20" height="26" rx="2" fill="${fill}"/>`;
    }
  }
  return svg;
}

function tree(x, colors) {
  return (
    `<rect x="${x - 3}" y="${GROUND - 34}" width="6" height="34" fill="${colors.trunk}"/>` +
    `<circle cx="${x}" cy="${GROUND - 46}" r="20" fill="${colors.tree}"/>` +
    `<circle cx="${x - 10}" cy="${GROUND - 36}" r="13" fill="${colors.tree}"/>` +
    `<circle cx="${x + 11}" cy="${GROUND - 38}" r="14" fill="${colors.tree}"/>`
  );
}

/** The row of houses along the bottom of the page (repeated horizontally by the theme's CSS). */
export function street(colors) {
  const next = random(7);
  let svg = `<rect y="${GROUND}" width="${WIDTH}" height="${HEIGHT - GROUND}" fill="${colors.ground}"/>`;
  HOUSES.forEach(([x, width, height, storeys], index) => {
    const top = GROUND - height;
    // One pitch for all roofs; narrow houses get a lower ridge, so no roof looks flattened or pointed.
    const rise = round((width / 2 + 8) * Math.min(0.62, 70 / (width / 2)));
    if (index % 3 === 1) {
      svg += `<rect x="${round(x + width * 0.68)}" y="${round(top - rise * 0.75)}" width="14" height="${round(rise * 0.6)}" fill="${colors.chimney}"/>`;
    }
    svg += `<rect x="${x}" y="${top}" width="${width}" height="${height}" fill="${colors.wall[index % 3]}"/>`;
    svg += `<path d="M${x - 8} ${top}L${round(x + width / 2)} ${round(top - rise)}L${x + width + 8} ${top}Z" fill="${colors.roof[index % 2]}"/>`;
    if (index % 4 === 0) {
      svg += `<rect x="${round(x + width / 2 - 9)}" y="${round(top - rise * 0.55)}" width="18" height="20" rx="2" fill="${colors.lit}"/>`;
    }
    svg += windows(x, width, top, storeys, colors, next);
    svg += `<rect x="${round(x + width / 2 - 14)}" y="${GROUND - 40}" width="28" height="40" rx="3" fill="${colors.door}"/>`;
    if (index % 2 === 0) svg += tree(x + width + 6, colors);
  });
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${WIDTH} ${HEIGHT}" width="${WIDTH}" height="${HEIGHT}">${svg}</svg>`;
}

/** The sky above the card: sun and two clouds by day, a crescent moon and stars at night (not repeated). */
export function sky(night) {
  const width = 1600;
  const height = 360;
  let svg = '';
  if (night) {
    const next = random(41);
    for (let i = 0; i < 70; i++) {
      const x = round(next() * width);
      const y = round(next() * height * 0.8);
      svg += `<circle cx="${x}" cy="${y}" r="${round(1.2 + next() * 1.6)}" fill="#e8ecff" opacity="${round(0.45 + next() * 0.5)}"/>`;
    }
    svg += '<circle cx="1320" cy="90" r="34" fill="#f3f0dc"/><circle cx="1335" cy="80" r="30" fill="#1b2340"/>';
  } else {
    svg += '<circle cx="1320" cy="96" r="40" fill="#ffd66b" opacity="0.9"/>';
    svg +=
      '<g fill="#ffffff" opacity="0.85">' +
      '<ellipse cx="300" cy="110" rx="70" ry="20"/><ellipse cx="342" cy="96" rx="42" ry="19"/>' +
      '<ellipse cx="960" cy="170" rx="58" ry="16"/><ellipse cx="990" cy="158" rx="33" ry="15"/>' +
      '</g>';
  }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="${width}" height="${height}">${svg}</svg>`;
}
