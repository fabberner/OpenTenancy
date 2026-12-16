import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { openFile } from '../../core/files/save-file';
import {
  Api,
  PortalPictureGroupResponse,
  downloadPortalGroupPicture,
  getPortalGroupThumbnail,
  listPortalPictureGroups,
} from '../../api';
import { groupPeriod } from '../documents/picture-groups';

/**
 * Picture groups shown to owners (requirement 095): title, date or period, description and the pictures by phase. A
 * click opens the picture in full size.
 */
@Component({
  selector: 'ot-portal-picture-groups',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'; currentLang as lang">
      @if (groups().length > 0) {
        <section class="groups" data-testid="portal-picture-groups">
          <h2>{{ t('pictureGroups.title') }}</h2>
          @for (g of groups(); track g.id) {
            <article class="group" [attr.data-testid]="'portal-picture-group-' + g.id">
              <h3>{{ g.title }}</h3>
              <p class="meta">{{ period(g, lang) }} · {{ g.unitName ?? g.propertyName }}</p>
              @if (g.description) {
                <p class="description">{{ g.description }}</p>
              }
              <ul class="grid">
                @for (p of g.pictures; track p.documentId) {
                  <li>
                    <button
                      type="button"
                      class="tile"
                      [attr.aria-label]="p.caption || t('pictureGroups.picture')"
                      (click)="open(g, p.documentId)"
                    >
                      @if (thumbnails()[key(g.id, p.documentId)]; as src) {
                        <img [src]="src" [alt]="p.caption || ''" loading="lazy" />
                      } @else {
                        <span class="placeholder"></span>
                      }
                      @if (p.phase) {
                        <span class="phase">{{ t('pictureGroups.phases.' + p.phase) }}</span>
                      }
                    </button>
                  </li>
                }
              </ul>
            </article>
          }
        </section>
      }
    </ng-container>
  `,
  styles: `
    .groups {
      margin-top: var(--ot-space-5);
    }
    h2 {
      font: var(--mat-sys-title-medium);
    }
    .group + .group {
      margin-top: var(--ot-space-4);
    }
    h3 {
      margin: 0;
      font: var(--mat-sys-title-small);
    }
    .meta {
      margin: 0.125rem 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .description {
      margin: var(--ot-space-1) 0;
      white-space: pre-line;
    }
    .grid {
      list-style: none;
      margin: var(--ot-space-2) 0 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(8rem, 1fr));
      gap: var(--ot-space-2);
    }
    .tile {
      position: relative;
      display: block;
      width: 100%;
      padding: 0;
      border: none;
      background: var(--mat-sys-surface-container-high);
      border-radius: var(--mat-sys-corner-small);
      overflow: hidden;
      cursor: pointer;
      aspect-ratio: 4 / 3;
    }
    img,
    .placeholder {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
    .phase {
      position: absolute;
      left: 0.25rem;
      bottom: 0.25rem;
      padding: 0 0.4rem;
      border-radius: 0.5rem;
      background: var(--mat-sys-inverse-surface);
      color: var(--mat-sys-inverse-on-surface);
      font: var(--mat-sys-label-small);
    }
  `,
})
export class PortalPictureGroups {
  private readonly api = inject(Api);

  protected readonly period = groupPeriod;
  private readonly list = resource({ loader: () => this.api.invoke(listPortalPictureGroups) });
  protected readonly groups = computed<readonly PortalPictureGroupResponse[]>(() =>
    this.list.hasValue() ? this.list.value() : [],
  );
  /** Object URLs of the loaded thumbnails by "group/document". */
  protected readonly thumbnails = signal<Readonly<Record<string, string>>>({});
  private readonly urls: string[] = [];

  constructor() {
    effect(() => {
      for (const group of this.groups()) {
        for (const picture of group.pictures) {
          void this.loadThumbnail(group.id, picture.documentId);
        }
      }
    });
    inject(DestroyRef).onDestroy(() => this.urls.forEach((url) => URL.revokeObjectURL(url)));
  }

  protected key(groupId: number, documentId: number): string {
    return `${groupId}/${documentId}`;
  }

  protected async open(group: PortalPictureGroupResponse, documentId: number): Promise<void> {
    const blob = await this.api.invoke(downloadPortalGroupPicture, { id: group.id, documentId });
    openFile(blob, `${group.title}-${documentId}`);
  }

  private async loadThumbnail(groupId: number, documentId: number): Promise<void> {
    const key = this.key(groupId, documentId);
    if (this.thumbnails()[key]) {
      return;
    }
    try {
      const blob = await this.api.invoke(getPortalGroupThumbnail, { id: groupId, documentId });
      const url = URL.createObjectURL(blob);
      this.urls.push(url);
      this.thumbnails.update((all) => ({ ...all, [key]: url }));
    } catch {
      // The tile stays a placeholder.
    }
  }
}
