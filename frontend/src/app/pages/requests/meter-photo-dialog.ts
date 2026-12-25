import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, downloadDocument, downloadRequestAttachment } from '../../api';
import { Notice } from '../../core/layout/notice';

export interface MeterPhotoData {
  /** The request the photo came with. */
  readonly requestId: number;
  readonly documentId: number;
  /** Still an attachment of the request; after the approval it is a picture of the unit. */
  readonly attachment: boolean;
  /** The meter, e.g. "Cold water · 12345678". */
  readonly title: string;
}

/**
 * The photo of a reported meter in full size (requirement 220, gap L28): fitted to the dialog and turned in 90° steps.
 * Turning only changes the view; the stored photo stays as it is.
 */
@Component({
  selector: 'ot-meter-photo-dialog',
  imports: [
    MatButtonModule,
    MatDialogModule,
    MatIconModule,
    MatProgressBarModule,
    Notice,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ data.title }}</h2>
      <mat-dialog-content>
        @if (loading()) {
          <mat-progress-bar mode="indeterminate" />
        }
        @if (failed()) {
          <ot-notice tone="error" role="alert">{{ t('requests.readings.photoFailed') }}</ot-notice>
        }
        <div class="stage">
          @if (url(); as u) {
            <img
              [src]="u"
              [alt]="data.title"
              [class.quarter]="quarterTurned()"
              [style.transform]="'rotate(' + rotation() + 'deg)'"
              data-testid="meter-photo"
            />
          }
        </div>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" data-testid="meter-photo-left" (click)="rotate(-90)">
          <mat-icon>rotate_left</mat-icon>
          {{ t('requests.readings.rotateLeft') }}
        </button>
        <button matButton type="button" data-testid="meter-photo-right" (click)="rotate(90)">
          <mat-icon>rotate_right</mat-icon>
          {{ t('requests.readings.rotateRight') }}
        </button>
        <button matButton="filled" type="button" mat-dialog-close data-testid="meter-photo-close">
          {{ t('common.close') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .stage {
      display: flex;
      align-items: center;
      justify-content: center;
      height: 65vh;
      container-type: size;
      overflow: hidden;
    }
    img {
      max-width: 100cqw;
      max-height: 100cqh;
      object-fit: contain;
      transition: transform 150ms ease-out;
    }
    img.quarter {
      max-width: 100cqh;
      max-height: 100cqw;
    }
  `,
})
export class MeterPhotoDialog implements OnInit {
  private readonly api = inject(Api);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly data = inject<MeterPhotoData>(MAT_DIALOG_DATA);

  protected readonly url = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  /** The view's rotation in degrees, a multiple of 90 between 0 and 270. */
  readonly rotation = signal(0);
  protected readonly quarterTurned = computed(() => this.rotation() % 180 !== 0);

  ngOnInit(): void {
    let created: string | null = null;
    this.destroyRef.onDestroy(() => {
      if (created) {
        URL.revokeObjectURL(created);
      }
    });
    const load = this.data.attachment
      ? this.api.invoke(downloadRequestAttachment, {
          id: this.data.requestId,
          documentId: this.data.documentId,
        })
      : this.api.invoke(downloadDocument, { id: this.data.documentId });
    void load
      .then((blob) => {
        created = URL.createObjectURL(blob);
        this.url.set(created);
      })
      .catch(() => this.failed.set(true))
      .finally(() => this.loading.set(false));
  }

  protected rotate(degrees: number): void {
    this.rotation.update((r) => (((r + degrees) % 360) + 360) % 360);
  }
}
