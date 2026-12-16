import {
  ChangeDetectionStrategy,
  Component,
  Injectable,
  effect,
  inject,
  input,
  signal,
} from '@angular/core';

import { Api, getThumbnail } from '../../api';

/**
 * Thumbnails of pictures (requirement 049) as object URLs: the API needs the bearer token, so an `<img>` cannot load
 * them itself. Each thumbnail is loaded once per session; a thumbnail never changes.
 */
@Injectable({ providedIn: 'root' })
export class Thumbnails {
  private readonly api = inject(Api);
  private readonly urls = new Map<number, Promise<string | null>>();

  url(documentId: number): Promise<string | null> {
    let url = this.urls.get(documentId);
    if (!url) {
      url = this.api
        .invoke(getThumbnail, { id: documentId })
        .then((blob) => URL.createObjectURL(blob))
        .catch(() => {
          this.urls.delete(documentId);
          return null;
        });
      this.urls.set(documentId, url);
    }
    return url;
  }
}

/** A thumbnail with a placeholder while it loads or when there is none. */
@Component({
  selector: 'ot-thumbnail',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (src(); as s) {
      <img [src]="s" [alt]="alt()" loading="lazy" decoding="async" />
    } @else {
      <span class="placeholder" aria-hidden="true"></span>
    }
  `,
  styles: `
    :host {
      display: inline-block;
      overflow: hidden;
      border-radius: var(--mat-sys-corner-small);
      background: var(--mat-sys-surface-container-high);
    }
    img,
    .placeholder {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
  `,
})
export class Thumbnail {
  private readonly thumbnails = inject(Thumbnails);

  readonly documentId = input.required<number>();
  readonly alt = input('');
  protected readonly src = signal<string | null>(null);

  constructor() {
    effect(() => {
      const id = this.documentId();
      this.src.set(null);
      void this.thumbnails.url(id).then((url) => {
        if (this.documentId() === id) {
          this.src.set(url);
        }
      });
    });
  }
}
