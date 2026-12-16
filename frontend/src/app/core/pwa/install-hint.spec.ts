import { TestBed } from '@angular/core/testing';

import { InstallHint, installHintApplies, isAppleMobile } from './install-hint';

const IPHONE =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.0 Mobile/15E148 Safari/604.1';
const IPAD_AS_MAC =
  'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.0 Safari/605.1.15';
const ANDROID =
  'Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Mobile Safari/537.36';

describe('install hint (requirement 117, decision 346)', () => {
  it('recognizes iPhone and iPad, also an iPad that reports itself as a Mac', () => {
    expect(isAppleMobile({ userAgent: IPHONE, maxTouchPoints: 5 })).toBe(true);
    expect(isAppleMobile({ userAgent: IPAD_AS_MAC, maxTouchPoints: 5 })).toBe(true);
    expect(isAppleMobile({ userAgent: IPAD_AS_MAC, maxTouchPoints: 0 })).toBe(false);
    expect(isAppleMobile({ userAgent: ANDROID, maxTouchPoints: 5 })).toBe(false);
  });

  it('applies only in the browser, not in the app opened from the home screen', () => {
    expect(installHintApplies({ userAgent: IPHONE, maxTouchPoints: 5, standalone: false })).toBe(
      true,
    );
    expect(installHintApplies({ userAgent: IPHONE, maxTouchPoints: 5, standalone: true })).toBe(
      false,
    );
    expect(installHintApplies({ userAgent: ANDROID, maxTouchPoints: 5, standalone: false })).toBe(
      false,
    );
  });

  it('is never shown on other devices and remembers the dismissal', () => {
    localStorage.removeItem('ot.installHint');
    const hint = TestBed.inject(InstallHint);
    // The test browser is no iPhone.
    expect(hint.visible()).toBe(false);

    hint.dismiss();

    expect(localStorage.getItem('ot.installHint')).toBe('dismissed');
    localStorage.removeItem('ot.installHint');
  });
});
