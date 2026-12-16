import { Injectable, inject, resource } from '@angular/core';

import { Api } from '../../api/api';
import { getContactPortalPicture } from '../../api/fn/profile-pictures/get-contact-portal-picture';
import { getOwnPortalPicture } from '../../api/fn/profile-pictures/get-own-portal-picture';
import { getPortalPictureVersion } from '../../api/fn/profile-pictures/get-portal-picture-version';
import { getUserPicture } from '../../api/fn/profile-pictures/get-user-picture';
import { listPortalPictures } from '../../api/fn/profile-pictures/list-portal-pictures';
import { listUserPictures } from '../../api/fn/profile-pictures/list-user-pictures';
import { SessionService } from '../auth/session.service';

/** Whose picture: a staff user, the portal account of a contact, or the portal user's own. */
export type AvatarSource =
  | { readonly kind: 'user'; readonly id: number }
  | { readonly kind: 'contact'; readonly id: number }
  | { readonly kind: 'own-portal' };

/**
 * Profile pictures (requirement 112): staff load once which users and portal contacts have a picture, the portal
 * user only their own; the pictures are fetched with the login (the API needs the token) and kept as object URLs,
 * one per version, so a list with the same person many times loads the picture once. Portal users never see staff
 * pictures (decision 342).
 */
@Injectable({ providedIn: 'root' })
export class Avatars {
  private readonly api = inject(Api);
  private readonly session = inject(SessionService);
  private readonly cache = new Map<string, Promise<string | null>>();

  private readonly users = resource({
    params: () => (this.session.kind() === 'staff' ? {} : undefined),
    loader: () => this.api.invoke(listUserPictures),
  });
  private readonly contacts = resource({
    params: () => (this.session.kind() === 'staff' ? {} : undefined),
    loader: () => this.api.invoke(listPortalPictures),
  });
  private readonly own = resource({
    params: () => (this.session.kind() === 'portal' ? {} : undefined),
    loader: () => this.api.invoke(getPortalPictureVersion),
  });

  /** The version of the picture, or null without picture (or while unknown). */
  version(source: AvatarSource): number | null {
    switch (source.kind) {
      case 'user':
        return list(this.users).find((p) => p.userId === source.id)?.version ?? null;
      case 'contact':
        return list(this.contacts).find((p) => p.contactId === source.id)?.version ?? null;
      default:
        return (
          (!this.own.error() && this.own.hasValue() ? this.own.value()?.version : null) ?? null
        );
    }
  }

  /** An object URL of the picture in this version; null if it cannot be loaded. */
  url(source: AvatarSource, version: number): Promise<string | null> {
    const key = `${source.kind}:${'id' in source ? source.id : ''}:${version}`;
    let url = this.cache.get(key);
    if (!url) {
      url = this.load(source)
        .then((blob) => URL.createObjectURL(blob))
        .catch(() => null);
      this.cache.set(key, url);
    }
    return url;
  }

  /** After a picture was set or removed. */
  reload(): void {
    this.users.reload();
    this.contacts.reload();
    this.own.reload();
  }

  private load(source: AvatarSource): Promise<Blob> {
    switch (source.kind) {
      case 'user':
        return this.api.invoke(getUserPicture, { id: source.id });
      case 'contact':
        return this.api.invoke(getContactPortalPicture, { contactId: source.id });
      default:
        return this.api.invoke(getOwnPortalPicture);
    }
  }
}

/** The loaded list, or none while loading, after an error or without session. */
function list<T>(source: { error(): unknown; hasValue(): boolean; value(): T[] | undefined }): T[] {
  if (source.error() || !source.hasValue()) {
    return [];
  }
  const value = source.value();
  return Array.isArray(value) ? value : [];
}
