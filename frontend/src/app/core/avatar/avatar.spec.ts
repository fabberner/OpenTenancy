import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Api, getUserPicture, listUserPictures } from '../../api';
import { SessionService } from '../auth/session.service';
import { AVATAR_COLORS, Avatar, avatarColor, initials } from './avatar';

/** WCAG 2.1 contrast of a color against white. */
function contrastWithWhite(hex: string): number {
  const channel = (value: number) => {
    const c = value / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  };
  const [r, g, b] = [1, 3, 5].map((i) => channel(parseInt(hex.slice(i, i + 2), 16)));
  return 1.05 / (0.2126 * r + 0.7152 * g + 0.0722 * b + 0.05);
}

describe('Avatar (requirement 112)', () => {
  it('takes the initials of first and last name, also written "Last, First"', () => {
    expect(initials('Alice Admin')).toBe('AA');
    expect(initials('Schulz, Jonas')).toBe('JS');
    expect(initials('Maria von der Heide')).toBe('MH');
    expect(initials('mia')).toBe('M');
    expect(initials(null)).toBe('?');
  });

  it('gives the same name the same color, each with white text of at least 4.5:1', () => {
    expect(avatarColor('Alice Admin')).toBe(avatarColor('Alice Admin'));
    for (const color of AVATAR_COLORS) {
      expect(contrastWithWhite(color), color).toBeGreaterThanOrEqual(4.5);
    }
  });

  it('shows the picture of a user who has one and the initials otherwise', async () => {
    URL.createObjectURL = vi.fn(() => 'blob:picture');
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listUserPictures
          ? Promise.resolve([{ userId: 7, version: 2 }])
          : fn === getUserPicture
            ? Promise.resolve(new Blob(['jpeg']))
            : Promise.resolve([]),
      ),
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: Api, useValue: api },
        { provide: SessionService, useValue: { kind: signal('staff') } },
      ],
    });

    const withPicture = TestBed.createComponent(Avatar);
    withPicture.componentRef.setInput('userId', 7);
    withPicture.componentRef.setInput('name', 'Mia Manager');
    await withPicture.whenStable();
    await withPicture.whenStable();
    expect(
      (withPicture.nativeElement as HTMLElement).querySelector('img')?.getAttribute('src'),
    ).toBe('blob:picture');
    expect(api.invoke).toHaveBeenCalledWith(getUserPicture, { id: 7 });

    const without = TestBed.createComponent(Avatar);
    without.componentRef.setInput('userId', 8);
    without.componentRef.setInput('name', 'Clara Clerk');
    await without.whenStable();
    expect(
      (without.nativeElement as HTMLElement)
        .querySelector('[data-initials]')
        ?.getAttribute('data-initials'),
    ).toBe('CC');
    expect((without.nativeElement as HTMLElement).getAttribute('aria-hidden')).toBe('true');
  });
});
