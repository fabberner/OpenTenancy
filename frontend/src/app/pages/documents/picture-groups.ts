import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  resource,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  Picture,
  PictureGroupResponse,
  assignGroupPictures,
  deletePictureGroup,
  listPictureGroups,
  releaseGroupPicture,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { PictureCompareDialog, PictureCompareData, comparable } from './picture-compare-dialog';
import { PictureGroupDialog, PictureGroupDialogData } from './picture-group-dialog';
import {
  PICTURE_PHASES,
  PictureGroupPickData,
  PictureGroupPickDialog,
  PicturePhase,
} from './picture-group-pick-dialog';
import { Thumbnail } from './thumbnail';
import { SectionHeader } from '../../core/layout/section-header';

/** Date or period of a group, e.g. "01.10.2026 – 20.10.2026". */
export function groupPeriod(
  group: { dateFrom: string; dateTo?: string },
  language: string,
): string {
  return group.dateTo && group.dateTo !== group.dateFrom
    ? `${formatDate(group.dateFrom, language)} – ${formatDate(group.dateTo, language)}`
    : formatDate(group.dateFrom, language);
}

/**
 * The view "By group" of the gallery (requirement 095): one section per group with period, description, links and
 * its pictures by phase; the own pictures without group follow. Editors create groups, add pictures, set phases and
 * compare before and after.
 */
@Component({
  selector: 'ot-picture-groups',
  imports: [
    SectionHeader,
    MatButtonModule,
    MatChipsModule,
    MatIconModule,
    MatMenuModule,
    MatTooltipModule,
    RouterLink,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (canEdit()) {
        <div class="actions">
          <button matButton type="button" data-testid="picture-group-add" (click)="edit()">
            <mat-icon>create_new_folder</mat-icon>
            {{ t('pictureGroups.add') }}
          </button>
        </div>
      }
      @for (g of groups(); track g.id) {
        <section class="group" [attr.data-testid]="'picture-group-section-' + g.id">
          <ot-section-header>
            <div class="title">
              <h3>{{ g.title }}</h3>
              <span class="period">{{ period(g, lang) }}</span>
              @if (g.unitName) {
                <span class="period">· {{ g.unitName }}</span>
              }
              @if (g.portalVisible) {
                <mat-chip-set class="badge-set">
                  <mat-chip class="badge" [attr.data-testid]="'picture-group-portal-' + g.id">
                    <mat-icon matChipAvatar>visibility</mat-icon>
                    {{ t('pictureGroups.ownerPortal') }}
                  </mat-chip>
                </mat-chip-set>
              }
            </div>
            <span class="spacer"></span>
            @if (isComparable(g)) {
              <button
                matButton
                type="button"
                [attr.data-testid]="'picture-group-compare-' + g.id"
                (click)="compare(g)"
              >
                <mat-icon>compare</mat-icon>
                {{ t('pictureGroups.compare.action') }}
              </button>
            }
            @if (canEdit()) {
              <button
                matButton
                type="button"
                [attr.data-testid]="'picture-group-pick-' + g.id"
                (click)="pick(g)"
              >
                <mat-icon>add_photo_alternate</mat-icon>
                {{ t('pictureGroups.addPictures') }}
              </button>
              <button
                matIconButton
                type="button"
                [attr.aria-label]="t('common.edit')"
                [matTooltip]="t('common.edit')"
                [attr.data-testid]="'picture-group-edit-' + g.id"
                (click)="edit(g)"
              >
                <mat-icon>edit</mat-icon>
              </button>
              <button
                matIconButton
                type="button"
                [attr.aria-label]="t('common.delete')"
                [matTooltip]="t('common.delete')"
                [attr.data-testid]="'picture-group-delete-' + g.id"
                (click)="remove(g)"
              >
                <mat-icon>delete</mat-icon>
              </button>
            }
          </ot-section-header>
          @if (g.description) {
            <p class="description">{{ g.description }}</p>
          }
          @if (g.ticketId || g.bills.length > 0) {
            <p class="links">
              @if (g.ticketId) {
                <a [routerLink]="['/tickets', g.ticketId]"
                  >{{ g.ticketReference }} · {{ g.ticketTitle }}</a
                >
              }
              @for (b of g.bills; track b.id) {
                <span>{{
                  t('pictureGroups.bill', {
                    vendor: b.vendorName ?? '–',
                    number: b.invoiceNumber ?? '',
                  })
                }}</span>
              }
            </p>
          }
          <ul class="grid">
            @for (p of g.pictures ?? []; track p.documentId) {
              <li>
                <button
                  type="button"
                  class="tile"
                  [attr.data-testid]="'group-picture-' + p.documentId"
                  (click)="openPicture.emit(p.documentId)"
                >
                  <ot-thumbnail
                    class="thumb"
                    [documentId]="p.documentId"
                    [alt]="p.caption || p.fileName"
                  />
                  @if (p.phase) {
                    <span class="phase">{{ t('pictureGroups.phases.' + p.phase) }}</span>
                  }
                </button>
                @if (canEdit()) {
                  <button
                    matIconButton
                    type="button"
                    class="more"
                    [matMenuTriggerFor]="pictureMenu"
                    [attr.aria-label]="t('pictureGroups.pictureMenu')"
                    [matTooltip]="t('pictureGroups.pictureMenu')"
                    [attr.data-testid]="'group-picture-menu-' + p.documentId"
                  >
                    <mat-icon>more_vert</mat-icon>
                  </button>
                  <mat-menu #pictureMenu="matMenu">
                    @for (phase of phases; track phase) {
                      <button
                        mat-menu-item
                        type="button"
                        (click)="setPhase(g, p.documentId, phase)"
                      >
                        {{
                          t('pictureGroups.markAs', { phase: t('pictureGroups.phases.' + phase) })
                        }}
                      </button>
                    }
                    <button mat-menu-item type="button" (click)="setPhase(g, p.documentId, null)">
                      {{ t('pictureGroups.noPhase') }}
                    </button>
                    <button
                      mat-menu-item
                      type="button"
                      [attr.data-testid]="'group-picture-release-' + p.documentId"
                      (click)="release(p.documentId)"
                    >
                      {{ t('pictureGroups.release') }}
                    </button>
                  </mat-menu>
                }
              </li>
            } @empty {
              <li class="hint">{{ t('pictureGroups.emptyGroup') }}</li>
            }
          </ul>
          @if (g.ticketPictures?.length) {
            <h4 class="from-ticket">{{ t('pictureGroups.fromTicket') }}</h4>
            <ul class="grid" [attr.data-testid]="'picture-group-ticket-pictures-' + g.id">
              @for (p of g.ticketPictures; track p.documentId) {
                <li>
                  @if (inGallery(p.documentId)) {
                    <button
                      type="button"
                      class="tile"
                      [attr.data-testid]="'group-ticket-picture-' + p.documentId"
                      (click)="openPicture.emit(p.documentId)"
                    >
                      <ot-thumbnail
                        class="thumb"
                        [documentId]="p.documentId"
                        [alt]="p.caption || p.fileName"
                      />
                    </button>
                  } @else {
                    <a
                      class="tile"
                      [routerLink]="['/tickets', g.ticketId]"
                      [attr.data-testid]="'group-ticket-picture-' + p.documentId"
                    >
                      <ot-thumbnail
                        class="thumb"
                        [documentId]="p.documentId"
                        [alt]="p.caption || p.fileName"
                      />
                    </a>
                  }
                </li>
              }
            </ul>
          }
        </section>
      }
      <section class="group" data-testid="picture-group-section-none">
        <ot-section-header>
          <h3>{{ t('pictureGroups.withoutGroup') }} ({{ ungrouped().length }})</h3>
        </ot-section-header>
        <ul class="grid">
          @for (p of ungrouped(); track p.id) {
            <li>
              <button type="button" class="tile" (click)="openPicture.emit(p.id)">
                <ot-thumbnail class="thumb" [documentId]="p.id" [alt]="p.caption || p.fileName" />
              </button>
            </li>
          }
        </ul>
      </section>
    </ng-container>
  `,
  styles: `
    .actions {
      display: flex;
      justify-content: flex-end;
      margin-bottom: var(--ot-space-2);
    }
    .group + .group {
      margin-top: 1.25rem;
    }
    .title {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: var(--ot-space-1) var(--ot-space-2);
    }
    h3 {
      margin: 0;
      font: var(--mat-sys-title-small);
    }
    .spacer {
      flex: 1;
    }
    .period,
    .hint,
    .links {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .links {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1) var(--ot-space-4);
    }
    .from-ticket {
      margin: var(--ot-space-3) 0 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-large);
    }
    .description {
      margin: var(--ot-space-1) 0;
      white-space: pre-line;
    }
    .badge {
      --mat-chip-container-height: 1.5rem;
    }
    .grid {
      list-style: none;
      margin: var(--ot-space-2) 0 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(10rem, 1fr));
      gap: var(--ot-space-3);
    }
    .grid li {
      position: relative;
    }
    .tile {
      position: relative;
      display: block;
      width: 100%;
      padding: 0;
      border: none;
      background: none;
      cursor: pointer;
    }
    .tile:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .thumb {
      display: block;
      width: 100%;
      aspect-ratio: 4 / 3;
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
    .more {
      position: absolute;
      top: 0;
      right: 0;
      background: var(--mat-sys-surface);
    }
  `,
})
export class PictureGroups {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  readonly propertyId = input.required<number>();
  readonly unitId = input<number | null>(null);
  readonly units = input<readonly { readonly id: number; readonly name: string }[]>([]);
  readonly canEdit = input(false);
  /** All pictures of the gallery, for the pictures without group and the choice of pictures. */
  readonly pictures = input.required<readonly Picture[]>();
  /** A picture was clicked: the gallery opens its viewer. */
  readonly openPicture = output<number>();
  /** Groups or pictures changed: the gallery reloads. */
  readonly changed = output<void>();

  protected readonly phases = PICTURE_PHASES;
  private readonly list = resource({
    params: () => ({ propertyId: this.propertyId(), unitId: this.unitId() }),
    loader: ({ params }) =>
      this.api.invoke(listPictureGroups, {
        propertyId: params.propertyId,
        ...(params.unitId === null ? {} : { unitId: params.unitId }),
      }),
  });
  protected readonly groups = computed<readonly PictureGroupResponse[]>(() =>
    this.list.hasValue() ? this.list.value() : [],
  );
  /** Own pictures (not handover or ticket photos) without group. */
  protected readonly ungrouped = computed(() =>
    this.pictures().filter((p) => p.source === 'PROPERTY' && !p.groupId),
  );

  protected period = groupPeriod;

  /**
   * Photos "From the ticket" open in the viewer of the gallery when it shows them; otherwise (a ticket of another
   * unit or of the whole property on a unit page) the tile leads to the ticket (requirement 095).
   */
  protected inGallery(documentId: number): boolean {
    return this.pictures().some((p) => p.id === documentId);
  }

  protected isComparable(group: PictureGroupResponse): boolean {
    return comparable(group.pictures ?? []);
  }

  protected async edit(group?: PictureGroupResponse): Promise<void> {
    const saved = await firstValueFrom(
      this.dialog
        .open<PictureGroupDialog, PictureGroupDialogData, PictureGroupResponse>(
          PictureGroupDialog,
          {
            data: {
              propertyId: this.propertyId(),
              units: this.units(),
              unitId: this.unitId(),
              group,
            },
            width: '40rem',
          },
        )
        .afterClosed(),
    );
    if (saved) {
      this.reload();
    }
  }

  protected async pick(group: PictureGroupResponse): Promise<void> {
    const candidates = this.pictures().filter(
      (p) =>
        p.source === 'PROPERTY' &&
        p.groupId !== group.id &&
        (group.unitId === undefined || group.unitId === null || p.unitId === group.unitId),
    );
    const added = await firstValueFrom(
      this.dialog
        .open<PictureGroupPickDialog, PictureGroupPickData, boolean>(PictureGroupPickDialog, {
          data: { group, pictures: candidates },
          width: '48rem',
        })
        .afterClosed(),
    );
    if (added) {
      this.reload();
    }
  }

  protected async setPhase(
    group: PictureGroupResponse,
    documentId: number,
    phase: PicturePhase | null,
  ): Promise<void> {
    await this.run(() =>
      this.api.invoke(assignGroupPictures, {
        id: group.id,
        body: { pictures: [{ documentId, ...(phase ? { phase } : {}) }] },
      }),
    );
  }

  protected async release(documentId: number): Promise<void> {
    await this.run(() => this.api.invoke(releaseGroupPicture, { documentId }));
  }

  protected compare(group: PictureGroupResponse): void {
    this.dialog.open<PictureCompareDialog, PictureCompareData>(PictureCompareDialog, {
      data: { title: group.title, pictures: group.pictures ?? [] },
      width: '56rem',
      maxWidth: '96vw',
    });
  }

  protected async remove(group: PictureGroupResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'pictureGroups.delete.title',
      messageKey: 'pictureGroups.delete.message',
      messageParams: { title: group.title },
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(deletePictureGroup, { id: group.id, version: group.version }),
      );
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.reload();
    }
  }

  private reload(): void {
    this.list.reload();
    this.changed.emit();
  }
}
