import { VIEWPORT, clampOffset, cropOf } from './profile-picture-dialog';

describe('ProfilePictureDialog crop (requirement 112)', () => {
  it('maps the visible square back to pixels of the image', () => {
    // 800 × 400 at zoom 1: the height fills the 240 px area (scale 0.6), the middle is shown.
    const scale = VIEWPORT / 400;
    const centered = -((800 * scale - VIEWPORT) / 2);
    expect(cropOf(800, 400, 1, centered, 0)).toEqual({ x: 200, y: 0, side: 400 });

    // Zoom 2 at the top left: a square of 200 pixels.
    expect(cropOf(800, 400, 2, 0, 0)).toEqual({ x: 0, y: 0, side: 200 });
  });

  it('never leaves the image', () => {
    expect(cropOf(800, 400, 1, -5000, 50)).toEqual({ x: 400, y: 0, side: 400 });
    expect(clampOffset(30, 800, 800, 400, 1)).toBe(0);
    expect(clampOffset(-5000, 800, 800, 400, 1)).toBe(VIEWPORT - 800 * (VIEWPORT / 400));
  });
});
