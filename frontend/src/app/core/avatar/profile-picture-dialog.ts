import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatSliderModule } from '@angular/material/slider';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { deleteMyPicture } from '../../api/fn/profile-pictures/delete-my-picture';
import { deletePortalPicture } from '../../api/fn/profile-pictures/delete-portal-picture';
import { setMyPicture } from '../../api/fn/profile-pictures/set-my-picture';
import { setPortalPicture } from '../../api/fn/profile-pictures/set-portal-picture';
import { problemOf } from '../forms/problem';
import { SaveFeedback } from '../forms/save-feedback.service';
import { Avatar } from './avatar';
import { Avatars } from './avatars';
import { Notice } from '../layout/notice';

export interface ProfilePictureData {
  /** The portal user's own picture instead of the staff user's. */
  readonly portal: boolean;
  readonly userId: number | null;
  readonly name: string | null;
}

/** Size of the square crop area in CSS pixels. */
export const VIEWPORT = 240;
const MAX_ZOOM = 4;
const MAX_BYTES = 5 * 1024 * 1024;

/** The square of the natural image shown in the crop area. */
export interface Crop {
  readonly x: number;
  readonly y: number;
  readonly side: number;
}

/**
 * The square of the image (in its own pixels) visible in a crop area of {@link VIEWPORT} pixels, for an image of
 * `width` × `height` at `zoom` (1: the shorter side fills the area) moved by `offsetX`/`offsetY` (≤ 0).
 */
export function cropOf(
  width: number,
  height: number,
  zoom: number,
  offsetX: number,
  offsetY: number,
): Crop {
  const scale = (VIEWPORT / Math.min(width, height)) * zoom;
  const side = Math.min(Math.round(VIEWPORT / scale), width, height);
  return {
    x: Math.min(Math.max(0, Math.round(-offsetX / scale)), width - side),
    y: Math.min(Math.max(0, Math.round(-offsetY / scale)), height - side),
    side,
  };
}

/** Keeps the image covering the crop area. */
export function clampOffset(
  offset: number,
  length: number,
  width: number,
  height: number,
  zoom: number,
): number {
  const scale = (VIEWPORT / Math.min(width, height)) * zoom;
  return Math.min(0, Math.max(VIEWPORT - length * scale, offset));
}

/**
 * Set, change or remove the own profile picture (requirement 112): choose an image, move and zoom it in a square
 * (by mouse, touch or the arrow keys), save. The backend cuts the square, scales it to 256 pixels and drops all
 * metadata.
 */
@Component({
  selector: 'ot-profile-picture-dialog',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    Notice,
    Avatar,
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatSliderModule,
    TranslocoDirective,
  ],
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: var(--ot-space-3);
    }
    .crop {
      position: relative;
      width: 240px;
      height: 240px;
      border-radius: 50%;
      overflow: hidden;
      touch-action: none;
      cursor: grab;
      background: var(--mat-sys-surface-container-high);
      outline-offset: 3px;
    }
    .crop:focus-visible {
      outline: 2px solid var(--mat-sys-primary);
    }
    .crop img {
      position: absolute;
      left: 0;
      top: 0;
      transform-origin: 0 0;
      max-width: none;
      user-select: none;
      pointer-events: none;
    }
    mat-slider {
      width: 240px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      text-align: center;
      max-width: 300px;
      margin: 0;
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('profilePicture.title') }}</h2>
      <mat-dialog-content class="content">
        @if (image(); as img) {
          <div
            class="crop"
            tabindex="0"
            role="img"
            [attr.aria-label]="t('profilePicture.cropLabel')"
            data-testid="profile-picture-crop"
            (pointerdown)="startDrag($event)"
            (pointermove)="drag($event)"
            (pointerup)="endDrag()"
            (pointercancel)="endDrag()"
            (keydown)="key($event)"
          >
            <img
              [src]="img.url"
              alt=""
              [style.width.px]="img.width"
              [style.height.px]="img.height"
              [style.transform]="transform()"
            />
          </div>
          <mat-slider
            [min]="1"
            [max]="maxZoom"
            [step]="0.05"
            [attr.aria-label]="t('profilePicture.zoom')"
          >
            <input
              matSliderThumb
              [value]="zoom()"
              (valueChange)="setZoom($event)"
              data-testid="profile-picture-zoom"
            />
          </mat-slider>
          <p class="hint">{{ t('profilePicture.cropHint') }}</p>
        } @else {
          <ot-avatar
            [userId]="data.portal ? null : data.userId"
            [ownPortal]="data.portal"
            [name]="data.name"
            [size]="120"
          />
          <p class="hint">{{ t('profilePicture.hint') }}</p>
        }
        @if (error(); as code) {
          <ot-notice tone="error" role="alert" data-testid="profile-picture-error">
            {{ t('profilePicture.errors.' + code) }}
          </ot-notice>
        }
        <input
          #file
          hidden
          type="file"
          accept="image/jpeg,image/png,image/gif,image/webp"
          data-testid="profile-picture-file"
          (change)="choose(file)"
        />
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button
          matButton
          type="button"
          data-testid="profile-picture-remove"
          (click)="remove()"
          [disabled]="busy()"
        >
          {{ t('profilePicture.remove') }}
        </button>
        <span class="spacer"></span>
        <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
        @if (image()) {
          <button
            matButton="filled"
            type="button"
            data-testid="profile-picture-save"
            [disabled]="busy()"
            (click)="save()"
          >
            {{ t('common.save') }}
          </button>
        } @else {
          <button
            matButton="filled"
            type="button"
            data-testid="profile-picture-choose"
            (click)="file.click()"
          >
            <mat-icon>upload</mat-icon>
            {{ t('profilePicture.choose') }}
          </button>
        }
      </mat-dialog-actions>
    </ng-container>
  `,
})
export class ProfilePictureDialog {
  private readonly api = inject(Api);
  private readonly avatars = inject(Avatars);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<ProfilePictureDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<ProfilePictureData>(MAT_DIALOG_DATA);

  protected readonly maxZoom = MAX_ZOOM;
  protected readonly image = signal<{
    url: string;
    file: File;
    width: number;
    height: number;
  } | null>(null);
  protected readonly zoom = signal(1);
  protected readonly offsetX = signal(0);
  protected readonly offsetY = signal(0);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private dragFrom: { x: number; y: number; offsetX: number; offsetY: number } | null = null;

  protected readonly transform = computed(() => {
    const img = this.image();
    if (!img) {
      return '';
    }
    const scale = (VIEWPORT / Math.min(img.width, img.height)) * this.zoom();
    return `translate(${this.offsetX()}px, ${this.offsetY()}px) scale(${scale})`;
  });

  protected choose(input: HTMLInputElement): void {
    const file = input.files?.[0];
    input.value = '';
    this.error.set(null);
    if (!file) {
      return;
    }
    if (file.size > MAX_BYTES) {
      this.error.set('FileSize');
      return;
    }
    const url = URL.createObjectURL(file);
    const probe = new Image();
    probe.onload = () => {
      this.zoom.set(1);
      // Centered: the shorter side fills the area.
      const scale = VIEWPORT / Math.min(probe.naturalWidth, probe.naturalHeight);
      this.offsetX.set((VIEWPORT - probe.naturalWidth * scale) / 2);
      this.offsetY.set((VIEWPORT - probe.naturalHeight * scale) / 2);
      this.image.set({ url, file, width: probe.naturalWidth, height: probe.naturalHeight });
    };
    probe.onerror = () => this.error.set('FileType');
    probe.src = url;
  }

  protected setZoom(zoom: number): void {
    const img = this.image();
    if (!img) {
      return;
    }
    // Zoom around the center of the area.
    const before = (VIEWPORT / Math.min(img.width, img.height)) * this.zoom();
    const after = (VIEWPORT / Math.min(img.width, img.height)) * zoom;
    const centerX = (VIEWPORT / 2 - this.offsetX()) / before;
    const centerY = (VIEWPORT / 2 - this.offsetY()) / before;
    this.zoom.set(zoom);
    this.move(VIEWPORT / 2 - centerX * after, VIEWPORT / 2 - centerY * after);
  }

  protected startDrag(event: PointerEvent): void {
    (event.currentTarget as HTMLElement).setPointerCapture?.(event.pointerId);
    this.dragFrom = {
      x: event.clientX,
      y: event.clientY,
      offsetX: this.offsetX(),
      offsetY: this.offsetY(),
    };
  }

  protected drag(event: PointerEvent): void {
    if (this.dragFrom) {
      this.move(
        this.dragFrom.offsetX + event.clientX - this.dragFrom.x,
        this.dragFrom.offsetY + event.clientY - this.dragFrom.y,
      );
    }
  }

  protected endDrag(): void {
    this.dragFrom = null;
  }

  /** Arrow keys move the image, + and - zoom. */
  protected key(event: KeyboardEvent): void {
    const step = event.shiftKey ? 20 : 5;
    const moves: Record<string, [number, number]> = {
      ArrowLeft: [step, 0],
      ArrowRight: [-step, 0],
      ArrowUp: [0, step],
      ArrowDown: [0, -step],
    };
    if (moves[event.key]) {
      event.preventDefault();
      this.move(this.offsetX() + moves[event.key][0], this.offsetY() + moves[event.key][1]);
    } else if (event.key === '+' || event.key === '-') {
      event.preventDefault();
      this.setZoom(Math.min(MAX_ZOOM, Math.max(1, this.zoom() + (event.key === '+' ? 0.1 : -0.1))));
    }
  }

  protected async save(): Promise<void> {
    const img = this.image();
    if (!img) {
      return;
    }
    const crop = cropOf(img.width, img.height, this.zoom(), this.offsetX(), this.offsetY());
    this.busy.set(true);
    this.error.set(null);
    try {
      const params = { ...crop, body: { file: img.file } };
      if (this.data.portal) {
        await this.api.invoke(setPortalPicture, params);
      } else {
        await this.api.invoke(setMyPicture, params);
      }
      this.done();
    } catch (error) {
      this.error.set(problemOf(error)?.errors?.find((e) => e.field === 'file')?.code ?? 'failed');
    } finally {
      this.busy.set(false);
    }
  }

  protected async remove(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.invoke(this.data.portal ? deletePortalPicture : deleteMyPicture);
      this.done();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.avatars.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private move(x: number, y: number): void {
    const img = this.image();
    if (!img) {
      return;
    }
    this.offsetX.set(clampOffset(x, img.width, img.width, img.height, this.zoom()));
    this.offsetY.set(clampOffset(y, img.height, img.width, img.height, this.zoom()));
  }

  private done(): void {
    this.avatars.reload();
    this.feedback.saved();
    this.dialogRef.close(true);
  }
}
