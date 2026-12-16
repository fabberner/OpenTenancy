import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';

import { AvatarSource, Avatars } from './avatars';

/** Background colors of the initials; white text on each has a contrast of at least 4.5:1. */
export const AVATAR_COLORS: readonly string[] = [
  '#2f4db3',
  '#6b3fa0',
  '#00696b',
  '#8b4a00',
  '#a3412a',
  '#7a2e6b',
  '#3a5a40',
  '#4a5568',
];

/** Up to two initials; "Schulz, Jonas" (last name first) gives "JS". */
export function initials(name: string | null | undefined): string {
  const text = (name ?? '').trim();
  if (!text) {
    return '?';
  }
  const parts = text.includes(',')
    ? text
        .split(',')
        .map((p) => p.trim())
        .reverse()
    : text.split(/\s+/);
  const letters = parts.filter(Boolean).map((p) => p[0].toUpperCase());
  return (letters.length > 1 ? letters[0] + letters.at(-1) : letters[0]) ?? '?';
}

/** The same name always gets the same color. */
export function avatarColor(name: string | null | undefined): string {
  let hash = 0;
  for (const char of name ?? '') {
    hash = (hash * 31 + char.charCodeAt(0)) | 0;
  }
  return AVATAR_COLORS[Math.abs(hash) % AVATAR_COLORS.length];
}

/**
 * The profile picture of a person, or their initials (requirement 112). Shown next to the name, so it is decoration
 * for screen readers.
 */
@Component({
  selector: 'ot-avatar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    'aria-hidden': 'true',
    '[style.width.px]': 'size()',
    '[style.height.px]': 'size()',
    '[style.font-size.px]': 'size() * 0.4',
  },
  styles: `
    :host {
      display: inline-grid;
      flex: none;
      place-items: center;
      border-radius: 50%;
      overflow: hidden;
      vertical-align: middle;
      font-weight: 500;
      line-height: 1;
      color: #fff;
      user-select: none;
    }
    img {
      width: 100%;
      height: 100%;
      object-fit: cover;
      display: block;
    }
    span {
      width: 100%;
      height: 100%;
      display: grid;
      place-items: center;
    }
    span::before {
      content: attr(data-initials);
    }
  `,
  template: `
    @if (picture.value(); as src) {
      <img [src]="src" alt="" data-testid="avatar-picture" />
    } @else {
      <!-- The initials are drawn by CSS, so they are no text of the button around them (WCAG 2.5.3). -->
      <span
        [style.background]="color()"
        [attr.data-initials]="letters()"
        data-testid="avatar-initials"
      ></span>
    }
  `,
})
export class Avatar {
  private readonly avatars = inject(Avatars);

  /** A staff user. */
  readonly userId = input<number | null | undefined>(undefined);
  /** The portal account of a contact (staff only). */
  readonly contactId = input<number | null | undefined>(undefined);
  /** The portal user's own picture. */
  readonly ownPortal = input(false);
  readonly name = input<string | null | undefined>(undefined);
  readonly size = input(32);

  protected readonly letters = computed(() => initials(this.name()));
  protected readonly color = computed(() => avatarColor(this.name()));

  private readonly source = computed<AvatarSource | null>(() => {
    if (this.ownPortal()) {
      return { kind: 'own-portal' };
    }
    const user = this.userId();
    if (user != null) {
      return { kind: 'user', id: user };
    }
    const contact = this.contactId();
    return contact != null ? { kind: 'contact', id: contact } : null;
  });

  protected readonly picture = resource({
    params: () => {
      const source = this.source();
      const version = source ? this.avatars.version(source) : null;
      return source && version !== null ? { source, version } : undefined;
    },
    loader: ({ params }) => this.avatars.url(params.source, params.version),
  });
}
