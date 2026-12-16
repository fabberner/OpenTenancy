import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  output,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatChipListboxChange, MatChipsModule } from '@angular/material/chips';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { NgTemplateOutlet } from '@angular/common';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { EmptyState } from '../../core/layout/empty-state';
import { firstValueFrom } from 'rxjs';

import { Api, Picture, listPictures } from '../../api';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { HelpLink } from '../../help/help-link';
import {
  MAX_PICTURES_PER_UPLOAD,
  PICTURE_ACCEPT,
  PictureView,
  groupByType,
  pictureTypeLabel,
  storePictureView,
  storedPictureView,
} from './picture-types';
import { PictureGroups } from './picture-groups';
import { PictureUploadData, PictureUploadDialog } from './picture-upload-dialog';
import { PictureViewer, PictureViewerData } from './picture-viewer';
import { Thumbnail } from './thumbnail';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

/**
 * The pictures of a property and its units (requirement 049): thumbnails with type, filter by unit and type, as one
 * grid or grouped by type, upload of several files or a photo with the camera, viewer, cover. Handover and ticket photos are shown read-only.
 */
@Component({
  selector: 'ot-picture-gallery',
  imports: [
    Notice,
    SectionHeader,
    EmptyState,
    HelpLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatChipsModule,
    MatFormFieldModule,
    MatIconModule,
    MatProgressBarModule,
    MatSelectModule,
    MatTooltipModule,
    NgTemplateOutlet,
    PictureGroups,
    Thumbnail,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card" data-testid="picture-gallery" *transloco="let t">
      <ot-section-header>
        <div class="ot-title">
          <h2>{{ t('pictures.title') }}</h2>
          <ot-help-link chapter="properties" anchor="pictures" />
        </div>
        @if (canEdit()) {
          <div class="add">
            <button matButton type="button" data-testid="picture-add" (click)="files.click()">
              <mat-icon>add_photo_alternate</mat-icon>
              {{ t('pictures.add') }}
            </button>
            <button matButton type="button" data-testid="picture-camera" (click)="camera.click()">
              <mat-icon>photo_camera</mat-icon>
              {{ t('pictures.camera') }}
            </button>
          </div>
        }
        <input
          #files
          type="file"
          multiple
          hidden
          [accept]="accept"
          data-testid="picture-file-input"
          (change)="selected(files)"
        />
        <input
          #camera
          type="file"
          hidden
          capture="environment"
          accept="image/*"
          data-testid="picture-camera-input"
          (change)="selected(camera)"
        />
      </ot-section-header>

      <div class="filters">
        @if (units().length > 0 && fixedUnitId() === null) {
          <mat-form-field subscriptSizing="dynamic" class="unit-filter">
            <mat-label>{{ t('pictures.fields.unit') }}</mat-label>
            <mat-select
              [value]="unitId() ?? ALL_UNITS"
              (selectionChange)="unitId.set($event.value === ALL_UNITS ? null : $event.value)"
              data-testid="picture-unit-filter"
            >
              <mat-option [value]="ALL_UNITS">{{ t('pictures.allUnits') }}</mat-option>
              @for (u of units(); track u.id) {
                <mat-option [value]="u.id">{{ u.name }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
        }
        @if (groups().length > 0) {
          <mat-chip-listbox
            [attr.aria-label]="t('pictures.fields.type')"
            [value]="activeType() ?? ALL_TYPES"
            (change)="selectType($event)"
            data-testid="picture-type-filter"
          >
            <mat-chip-option [value]="ALL_TYPES" data-testid="picture-type-filter-all">
              {{ t('pictures.allTypes') }} ({{ all().length }})
            </mat-chip-option>
            @for (g of groups(); track g.type) {
              <mat-chip-option
                [value]="g.type"
                [attr.data-testid]="'picture-type-filter-' + g.type"
              >
                {{ label(g.type) }} ({{ g.pictures.length }})
              </mat-chip-option>
            }
          </mat-chip-listbox>
        }
        @if (all().length > 0 || canEdit()) {
          <mat-button-toggle-group
            class="view"
            hideSingleSelectionIndicator
            [value]="view()"
            (change)="setView($event.value)"
            [attr.aria-label]="t('pictures.views.label')"
            data-testid="picture-view"
          >
            <mat-button-toggle
              value="GRID"
              [matTooltip]="t('pictures.views.GRID')"
              [attr.aria-label]="t('pictures.views.GRID')"
              data-testid="picture-view-GRID"
              ><mat-icon>grid_view</mat-icon></mat-button-toggle
            >
            <mat-button-toggle
              value="BY_TYPE"
              [matTooltip]="t('pictures.views.BY_TYPE')"
              [attr.aria-label]="t('pictures.views.BY_TYPE')"
              data-testid="picture-view-BY_TYPE"
              ><mat-icon>view_agenda</mat-icon></mat-button-toggle
            >
            <mat-button-toggle
              value="BY_GROUP"
              [matTooltip]="t('pictures.views.BY_GROUP')"
              [attr.aria-label]="t('pictures.views.BY_GROUP')"
              data-testid="picture-view-BY_GROUP"
              ><mat-icon>photo_library</mat-icon></mat-button-toggle
            >
          </mat-button-toggle-group>
        }
      </div>

      @if (pictures.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (pictures.error()) {
        <ot-notice tone="error" role="alert">{{ t('common.errors.loadFailed') }}</ot-notice>
      } @else if (view() === 'BY_GROUP') {
        <ot-picture-groups
          [propertyId]="propertyId()"
          [unitId]="fixedUnitId() ?? unitId()"
          [units]="units()"
          [canEdit]="canEdit()"
          [pictures]="all()"
          (openPicture)="openById($event)"
          (changed)="pictures.reload()"
        />
      } @else if (shown().length === 0 && !pictures.isLoading()) {
        <ot-empty-state
          icon="photo_library"
          [text]="t('pictures.empty')"
          data-testid="picture-empty"
        />
      } @else {
        @if (view() === 'BY_TYPE') {
          @for (g of shownGroups(); track g.type) {
            <section class="group" [attr.data-testid]="'picture-group-' + g.type">
              <h3>{{ label(g.type) }} ({{ g.pictures.length }})</h3>
              <ng-container
                *ngTemplateOutlet="grid; context: { $implicit: g.pictures, offset: g.offset }"
              />
            </section>
          }
        } @else {
          <ng-container *ngTemplateOutlet="grid; context: { $implicit: shown(), offset: 0 }" />
        }
      }
      <ng-template #grid let-list let-offset="offset">
        <ul class="grid" data-testid="picture-grid">
          @for (p of asPictures(list); track p.id; let i = $index) {
            <li>
              <button
                type="button"
                class="tile"
                [attr.data-testid]="'picture-' + p.id"
                [attr.aria-label]="p.caption || p.fileName"
                (click)="open(offset + i)"
              >
                <ot-thumbnail class="thumb" [documentId]="p.id" [alt]="p.caption || p.fileName" />
                @if (p.cover) {
                  <mat-icon
                    class="cover"
                    [matTooltip]="t('pictures.cover')"
                    [attr.aria-label]="t('pictures.cover')"
                    >star</mat-icon
                  >
                }
                <span class="type">{{ label(p.pictureType) }}</span>
                <span class="meta">
                  {{ p.caption || (p.unitName ?? t('pictures.wholeProperty')) }}
                </span>
              </button>
            </li>
          }
        </ul>
      </ng-template>
    </section>
  `,
  styles: `
    :host {
      display: block;
    }
    .add {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1);
    }
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: center;
      margin-bottom: var(--ot-space-3);
    }
    .view {
      margin-inline-start: auto;
    }
    .group + .group {
      margin-top: var(--ot-space-4);
    }
    .group h3 {
      margin: 0 0 var(--ot-space-2);
      font: var(--mat-sys-title-small);
    }
    .unit-filter {
      width: 14rem;
    }
    .grid {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(10rem, 1fr));
      gap: var(--ot-space-3);
    }
    .tile {
      position: relative;
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      width: 100%;
      padding: 0;
      border: none;
      background: none;
      color: inherit;
      text-align: start;
      cursor: pointer;
      font: inherit;
    }
    .tile:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
      outline-offset: 2px;
    }
    .thumb {
      width: 100%;
      aspect-ratio: 4 / 3;
    }
    .cover {
      position: absolute;
      top: 0.25rem;
      right: 0.25rem;
      color: var(--mat-sys-on-primary);
      background: var(--mat-sys-primary);
      border-radius: 50%;
      padding: 0.125rem;
      font-size: 1.125rem;
      width: 1.125rem;
      height: 1.125rem;
    }
    .type {
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-primary);
    }
    .meta {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .empty {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
  styleUrl: '../properties/property-detail-page.scss',
})
export class PictureGallery {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  private readonly selectionLists = inject(SelectionLists);

  readonly propertyId = input.required<number>();
  readonly units = input<readonly { readonly id: number; readonly name: string }[]>([]);
  readonly canEdit = input(false);
  /** Only the pictures of this unit, without the unit filter (unit page, requirement 058). */
  readonly fixedUnitId = input<number | null>(null);
  /** A picture was added, changed, deleted or became a cover: the page reloads its covers. */
  readonly changed = output<void>();

  protected readonly accept = PICTURE_ACCEPT;
  /** mat-select shows no text for null, so "all units" has a value of its own. */
  protected readonly ALL_UNITS = 0;
  protected readonly unitId = signal<number | null>(null);
  /** mat-chip-listbox shows nothing selected for null, so "all types" has a value of its own. */
  protected readonly ALL_TYPES = '*';
  protected readonly type = signal<string | null>(null);
  protected readonly view = signal<PictureView>(storedPictureView());
  protected readonly pictures = resource({
    params: () => ({ propertyId: this.propertyId(), unitId: this.fixedUnitId() ?? this.unitId() }),
    loader: ({ params }) =>
      this.api.invoke(listPictures, {
        propertyId: params.propertyId,
        ...(params.unitId === null ? {} : { unitId: params.unitId }),
      }),
  });
  private readonly all = computed<readonly Picture[]>(() =>
    this.pictures.hasValue() ? this.pictures.value() : [],
  );
  /** The loaded pictures by type, in the order of the selection list (requirement 049). */
  protected readonly groups = computed(() =>
    groupByType(this.all(), this.selectionLists.entries('PICTURE_TYPE')),
  );
  /** The chosen type while pictures of it are loaded; otherwise all types. */
  protected readonly activeType = computed(() => {
    const type = this.type();
    return this.groups().some((g) => g.type === type) ? type : null;
  });
  /** The groups shown, each with the index of its first picture in {@link shown} (for the viewer). */
  protected readonly shownGroups = computed(() => {
    const type = this.activeType();
    let offset = 0;
    return this.groups()
      .filter((g) => type === null || g.type === type)
      .map((g) => {
        const group = { ...g, offset };
        offset += g.pictures.length;
        return group;
      });
  });
  /** The pictures in the order shown: newest first, or type by type; the viewer follows this order. */
  protected readonly shown = computed<readonly Picture[]>(() => {
    if (this.view() === 'BY_TYPE') {
      return this.shownGroups().flatMap((g) => g.pictures);
    }
    const type = this.activeType();
    return type === null ? this.all() : this.all().filter((p) => p.pictureType === type);
  });

  protected selectType(event: MatChipListboxChange): void {
    // A click on the selected chip deselects it: that means all types.
    const value = (event.value as string | undefined) ?? this.ALL_TYPES;
    this.type.set(value === this.ALL_TYPES ? null : value);
    event.source.value = value;
  }

  protected setView(view: PictureView): void {
    this.view.set(view);
    storePictureView(view);
  }

  /** Typed access to the pictures of the grid template. */
  protected asPictures(list: unknown): readonly Picture[] {
    return list as readonly Picture[];
  }

  protected label(type: string): string {
    return pictureTypeLabel(type, (key) => this.transloco.translate(key));
  }

  protected async selected(input: HTMLInputElement): Promise<void> {
    const files = Array.from(input.files ?? []).slice(0, MAX_PICTURES_PER_UPLOAD);
    input.value = '';
    if (files.length === 0) {
      return;
    }
    const stored = await firstValueFrom(
      this.dialog
        .open<PictureUploadDialog, PictureUploadData, boolean>(PictureUploadDialog, {
          data: {
            propertyId: this.propertyId(),
            files,
            units: this.units(),
            unitId: this.fixedUnitId() ?? this.unitId(),
          },
        })
        .afterClosed(),
    );
    if (stored) {
      this.reload();
    }
  }

  /** Opens a picture of the group view in the viewer, with all pictures for previous and next. */
  protected async openById(id: number): Promise<void> {
    const index = this.all().findIndex((p) => p.id === id);
    if (index >= 0) {
      await this.openList(this.all(), index);
    }
  }

  protected async open(index: number): Promise<void> {
    await this.openList(this.shown(), index);
  }

  private async openList(pictures: readonly Picture[], index: number): Promise<void> {
    const changed = await firstValueFrom(
      this.dialog
        .open<PictureViewer, PictureViewerData, boolean>(PictureViewer, {
          data: {
            propertyId: this.propertyId(),
            pictures,
            index,
            canEdit: this.canEdit(),
          },
          disableClose: true,
          width: '56rem',
          maxWidth: '96vw',
          autoFocus: 'dialog',
        })
        .afterClosed(),
    );
    if (changed) {
      this.reload();
    }
  }

  private reload(): void {
    this.pictures.reload();
    this.changed.emit();
  }
}
